package com.innova.drive.core.network.overpass

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.fetchJson
import com.innova.drive.core.network.isTransient
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class OverpassCenter(val lat: Double, val lon: Double)

/** One OSM element from `out center tags;`. Nodes carry lat/lon, ways/relations carry [center]. */
@Serializable
data class OverpassElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassCenter? = null,
    val tags: Map<String, String> = emptyMap(),
) {
    /** Stable id like "node/123". */
    val key: String get() = "$type/$id"

    fun point(): GeoPoint? {
        val la = lat ?: center?.lat ?: return null
        val lo = lon ?: center?.lon ?: return null
        return runCatching { GeoPoint(la, lo) }.getOrNull()
    }
}

@Serializable
data class OverpassResponse(val elements: List<OverpassElement> = emptyList())

/** OSM tag selector, e.g. `amenity=fuel`. */
data class TagSelector(val key: String, val value: String) {
    override fun toString(): String = "[\"${escape(key)}\"=\"${escape(value)}\"]"

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}

/** Builds Overpass QL `around:` queries. */
object OverpassQueryBuilder {
    const val DEFAULT_TIMEOUT_SECONDS = 25

    fun around(
        center: GeoPoint,
        radiusMeters: Int,
        selectors: List<TagSelector>,
        timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
        limit: Int? = null,
    ): String {
        require(selectors.isNotEmpty()) { "at least one selector" }
        val r = radiusMeters.coerceIn(100, 50_000)
        val lat = String.format(Locale.US, "%.6f", center.latitude)
        val lon = String.format(Locale.US, "%.6f", center.longitude)
        val body = selectors.joinToString("") { "nwr$it(around:$r,$lat,$lon);" }
        val out = if (limit != null) "out center tags $limit;" else "out center tags;"
        return "[out:json][timeout:$timeoutSeconds];($body);$out"
    }
}

/** Public Overpass instances, in failover order (see docs/API_RESEARCH.md §4). */
data class OverpassConfig(val endpoints: List<HttpUrl>) {
    companion object {
        val DEFAULT = OverpassConfig(
            listOf(
                "https://overpass-api.de/api/interpreter".toHttpUrl(),
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter".toHttpUrl(),
                "https://overpass.kumi.systems/api/interpreter".toHttpUrl(),
            ),
        )
    }
}

/**
 * Overpass client with the etiquette public instances ask for: one request at a time per app, failover
 * across mirrors, exponential backoff on 429/504, and rejection of HTML "error" pages served with 200.
 */
class OverpassClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: OverpassConfig = OverpassConfig.DEFAULT,
    private val backoff: Backoff = Backoff(baseDelayMs = 1_000, maxDelayMs = 10_000),
    private val maxRounds: Int = 2,
) {
    private val gate = Mutex()

    suspend fun query(ql: String): OverpassResponse = query(ql, OverpassResponse.serializer())

    /**
     * Same etiquette (single in-flight request, failover, backoff) as [query], but decodes the body with
     * [deserializer] — for outputs [OverpassElement] does not model, e.g. `out geom` way geometries.
     */
    suspend fun <T> query(ql: String, deserializer: DeserializationStrategy<T>): T = gate.withLock {
        var last: Throwable? = null
        for (round in 0 until maxRounds) {
            for (endpoint in config.endpoints) {
                try {
                    val request = Request.Builder()
                        .url(endpoint)
                        .post(FormBody.Builder().add("data", ql).build())
                        .header("Accept", "application/json")
                        .build()
                    return@withLock okHttp.fetchJson(request, json, deserializer)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    last = t
                    if (!t.isTransient() && t !is kotlinx.serialization.SerializationException) throw t
                    if (t is HttpStatusException && (t.code == 429 || t.code == 504)) {
                        val retryAfterMs = t.retryAfterSeconds?.times(1000)?.coerceAtMost(15_000)
                        delay(retryAfterMs ?: backoff.delayFor(round))
                    }
                }
            }
            if (round < maxRounds - 1) delay(backoff.delayFor(round))
        }
        throw last ?: UnexpectedResponseException("no overpass endpoint")
    }
}
