package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.fetchText
import com.innova.drive.core.network.toAppError
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * TomTom Orbis Search "fuzzy search" (docs/API_RESEARCH.md §6b): `GET /maps/orbis/places/search/{query}.json?apiVersion=1`
 * with `countrySet=TR`, `language=tr-TR`, `typeahead`, a `lat/lon` bias and `limit`. The page documents the key only as the
 * `key` query parameter, so the client used here has no HTTP disk cache and errors never include the URL.
 */
class TomTomSearchClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: TomTomConfig = TomTomConfig(),
) {
    suspend fun search(query: String, near: GeoPoint?, key: String, limit: Int = 10): List<SearchResult> {
        val b = config.baseUrl.newBuilder()
            .addPathSegments("maps/orbis/places/search")
            .addPathSegment("$query.json")
            .addQueryParameter("apiVersion", "1")
            .addQueryParameter("key", key)
            .addQueryParameter("language", "tr-TR")
            .addQueryParameter("countrySet", "TR")
            .addQueryParameter("typeahead", "true")
            .addQueryParameter("limit", limit.toString())
        near?.let {
            b.addQueryParameter("lat", String.format(Locale.US, "%.5f", it.latitude))
            b.addQueryParameter("lon", String.format(Locale.US, "%.5f", it.longitude))
        }
        val text = okHttp.fetchText(Request.Builder().url(b.build()).header("Accept", "application/json").build())
        return parse(json.parseToJsonElement(text))
    }

    companion object {
        private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
        private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull

        private val POSTAL = Regex("\\d{5}")

        /** Free-form address without the shown name, postal code and repeated parts ("Kocatepe, İstanbul"). Pure. */
        internal fun subtitle(freeform: String, name: String): String? {
            val parts = freeform.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != name && !POSTAL.matches(it) }
            return parts.filterIndexed { i, p -> i == 0 || p != parts[i - 1] }.joinToString(", ").ifEmpty { null }
        }

        fun parse(root: JsonElement): List<SearchResult> {
            val results = root.obj()?.get("results") as? JsonArray ?: return emptyList()
            return results.mapIndexedNotNull { i, e ->
                val o = e.obj() ?: return@mapIndexedNotNull null
                val pos = o["position"].obj() ?: return@mapIndexedNotNull null
                val lat = pos["lat"].num() ?: return@mapIndexedNotNull null
                val lon = pos["lon"].num() ?: return@mapIndexedNotNull null
                val point = runCatching { GeoPoint(lat, lon) }.getOrNull() ?: return@mapIndexedNotNull null
                val addr = o["address"].obj()
                val freeform = addr?.get("freeformAddress").str()
                val poi = o["poi"].obj()?.get("name").str()
                val type = o["type"].str()
                val street = addr?.get("streetName").str()
                // Real Orbis answers start the free-form address with the neighbourhood ("Kocatepe, İstiklal Caddesi,
                // 34437, İstanbul, İstanbul", verified 2026-12-16): the first part is not the street's name.
                val name = poi ?: when (type) {
                    "Street", "Cross Street" -> street
                    "Point Address", "Address Range" -> street?.let { s -> addr?.get("streetNumber").str()?.let { "$s $it" } ?: s }
                    else -> null
                } ?: freeform?.substringBefore(',')?.trim()?.ifEmpty { null } ?: return@mapIndexedNotNull null
                SearchResult(
                    id = o["id"].str() ?: "r$i",
                    name = name,
                    address = freeform?.let { subtitle(it, name) },
                    location = point,
                    distanceMeters = o["dist"].num(),
                    isPoi = o["type"].str() == "POI",
                )
            }
        }
    }
}

/** [PlaceSearchRepository] on TomTom Search with the user's key and the local monthly budget. */
@Singleton
class TomTomPlaceSearchRepository @Inject constructor(
    private val client: TomTomSearchClient,
    private val secrets: SecretStore,
    private val quota: TomTomQuota,
    private val time: TimeSource,
) : PlaceSearchRepository {
    private var last: Pair<String, List<SearchResult>>? = null

    override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> {
        val q = query.trim()
        val prov = DataProvenance(SOURCE, Instant.ofEpochMilli(time.nowMillis()))
        if (q.length < 2) return DataResult.Success(emptyList(), prov)
        val key = secrets.get(SecretKey.TOMTOM_API_KEY)?.trim()?.ifEmpty { null }
            ?: return DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))
        val cacheKey = q.lowercase(Locale.forLanguageTag("tr-TR")) + "@" + (near?.let { "%.2f,%.2f".format(Locale.US, it.latitude, it.longitude) } ?: "")
        last?.takeIf { it.first == cacheKey }?.let { return DataResult.Success(it.second, prov.copy(fromCache = true)) }
        if (!quota.tryAcquire(TomTomProduct.SEARCH)) return DataResult.Error(AppError.RateLimited(null))
        return try {
            val r = client.search(q, near, key)
            last = cacheKey to r
            DataResult.Success(r, prov)
        } catch (c: CancellationException) {
            throw c
        } catch (e: HttpStatusException) {
            DataResult.Error(if (e.code == 401 || e.code == 403) AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC) else e.toAppError())
        } catch (t: Throwable) {
            DataResult.Error(t.toAppError())
        }
    }

    companion object {
        const val SOURCE = "TomTom Search"
    }
}
