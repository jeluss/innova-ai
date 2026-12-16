package com.innova.drive.data.traffic.search

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.network.fetchText
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class YandexConfig(val baseUrl: HttpUrl = "https://geocode-maps.yandex.ru/".toHttpUrl())

/**
 * Yandex HTTP Geocoder 1.x with the user's own key (docs/API_RESEARCH.md §6e). The keyless request was verified to
 * answer 400 "Missing apikey"; the success shape (`response.GeoObjectCollection.featureMember[].GeoObject` with `name`,
 * `description`, `Point.pos` = "lon lat") follows the documentation and is NOT yet verified with a real key.
 * The key is a query parameter: the client has no HTTP disk cache and errors never carry the URL.
 */
class YandexGeocoderClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: YandexConfig = YandexConfig(),
) {
    suspend fun search(query: String, near: GeoPoint?, key: String, limit: Int = 8): List<SearchResult> {
        val b = config.baseUrl.newBuilder()
            .addPathSegments("1.x/")
            .addQueryParameter("apikey", key)
            .addQueryParameter("format", "json")
            .addQueryParameter("geocode", query)
            .addQueryParameter("lang", "tr_TR")
            .addQueryParameter("results", limit.toString())
        near?.let {
            // Bias only (rspn stays 0): ~50 km box around the user, results outside are still allowed.
            b.addQueryParameter("ll", String.format(Locale.US, "%.5f,%.5f", it.longitude, it.latitude))
            b.addQueryParameter("spn", "0.5,0.5")
        }
        val text = okHttp.fetchText(Request.Builder().url(b.build()).header("Accept", "application/json").build())
        return parse(json.parseToJsonElement(text), near)
    }

    companion object {
        private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
        private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

        /** Pure parser of the documented 1.x JSON shape; members without a valid "lon lat" or name are dropped. */
        fun parse(root: JsonElement, near: GeoPoint?): List<SearchResult> {
            val members = root.obj()?.get("response").obj()?.get("GeoObjectCollection").obj()?.get("featureMember") as? JsonArray
                ?: throw IllegalArgumentException("Yandex: no GeoObjectCollection")
            return members.mapNotNull { m ->
                val g = m.obj()?.get("GeoObject").obj() ?: return@mapNotNull null
                val pos = g["Point"].obj()?.get("pos").str()?.trim()?.split(Regex("\\s+")) ?: return@mapNotNull null
                val lon = pos.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null
                val lat = pos.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
                val point = runCatching { GeoPoint(lat, lon) }.getOrNull() ?: return@mapNotNull null
                val name = g["name"].str()?.trim()?.ifEmpty { null } ?: return@mapNotNull null
                val meta = g["metaDataProperty"].obj()?.get("GeocoderMetaData").obj()
                val description = g["description"].str()
                    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() && it != "Türkiye" && it != "Turkey" && it != name }
                    ?.joinToString(", ")?.ifEmpty { null }
                SearchResult(
                    id = "yandex:" + String.format(Locale.US, "%.6f,%.6f", lat, lon),
                    name = name,
                    address = description,
                    location = point,
                    distanceMeters = near?.distanceTo(point),
                    isPoi = meta?.get("kind").str() == "other",
                )
            }
        }
    }
}

/** Yandex fallback, active only when the user saved [SecretKey.YANDEX_API_KEY]; answers kept 10 minutes in memory. */
@Singleton
class YandexPlaceSource @Inject constructor(
    private val client: YandexGeocoderClient,
    private val secrets: SecretStore,
    private val time: TimeSource,
) : FallbackPlaceSource {
    override val sourceName: String = SOURCE
    private val lock = Any()
    private val memo = object : LinkedHashMap<String, Pair<Long, List<SearchResult>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<SearchResult>>>?) = size > 32
    }

    override suspend fun search(query: String, near: GeoPoint?): List<SearchResult>? {
        val key = secrets.get(SecretKey.YANDEX_API_KEY)?.trim()?.ifEmpty { null } ?: return null
        val q = query.trim()
        if (SearchText.fold(q).length < NominatimPlaceSource.MIN_QUERY) return emptyList()
        val memoKey = SearchText.fold(q) + "@" + (near?.let { String.format(Locale.US, "%.1f,%.1f", it.latitude, it.longitude) } ?: "")
        synchronized(lock) { memo[memoKey]?.takeIf { time.nowMillis() - it.first in 0 until TTL_MS }?.second }?.let { return it }
        val r = client.search(q, near, key)
        synchronized(lock) { memo[memoKey] = time.nowMillis() to r }
        return r
    }

    companion object {
        const val SOURCE = "Yandex Geocoder"
        const val TTL_MS = 10L * 60_000L
    }
}
