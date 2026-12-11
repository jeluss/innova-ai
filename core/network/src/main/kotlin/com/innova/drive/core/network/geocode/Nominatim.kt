package com.innova.drive.core.network.geocode

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.fetchJson
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class NominatimAddress(
    val suburb: String? = null,
    val neighbourhood: String? = null,
    val quarter: String? = null,
    val village: String? = null,
    val town: String? = null,
    val city: String? = null,
    @SerialName("city_district") val cityDistrict: String? = null,
    val district: String? = null,
    val county: String? = null,
    val municipality: String? = null,
    val province: String? = null,
    val state: String? = null,
    @SerialName("ISO3166-2-lvl4") val iso3166Lvl4: String? = null,
    val country: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
)

@Serializable
data class NominatimReverseResponse(
    val name: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val address: NominatimAddress? = null,
    val error: String? = null,
)

/**
 * Administrative place of a coordinate. In Turkey [province] is the il, [district] the ilçe and
 * [plateCode] the il trafik kodu parsed from ISO 3166-2 (TR-34 → 34).
 */
@Serializable
data class ReverseGeocode(
    val province: String?,
    val district: String?,
    val locality: String?,
    val countryCode: String?,
    val plateCode: Int?,
    val displayName: String?,
) {
    /** Short label for UI: "Kadıköy, İstanbul". */
    val shortLabel: String?
        get() = listOfNotNull(district ?: locality, province).distinct().joinToString(", ").ifBlank { null }

    companion object {
        fun from(r: NominatimReverseResponse): ReverseGeocode {
            val a = r.address ?: NominatimAddress()
            val province = a.province ?: a.state ?: a.city
            // Turkish ilçe: Nominatim puts it into town (most common), county, city_district or municipality.
            val district = a.town ?: a.county ?: a.cityDistrict ?: a.municipality ?: a.district
                ?: a.city?.takeIf { it != province }
            val locality = a.suburb ?: a.neighbourhood ?: a.quarter ?: a.village
            val plate = a.iso3166Lvl4?.takeIf { it.startsWith("TR-", ignoreCase = true) }?.substring(3)?.toIntOrNull()
            return ReverseGeocode(
                province = province,
                district = district,
                locality = locality,
                countryCode = a.countryCode?.lowercase(Locale.ROOT),
                plateCode = plate,
                displayName = r.displayName,
            )
        }
    }
}

/** Reverse geocoding contract so repositories can be tested with a fake. */
fun interface ReverseGeocoder {
    /** Throws on network/parse failure. Returns null when the point has no address (sea, etc.). */
    suspend fun reverse(point: GeoPoint): ReverseGeocode?
}

data class NominatimConfig(
    val baseUrl: HttpUrl = "https://nominatim.openstreetmap.org/".toHttpUrl(),
    val minIntervalMs: Long = 1_100,
    /** Administrative boundaries rarely change; a cell's answer is reused this long from disk. */
    val diskTtlMs: Long = 30L * 24 * 60 * 60_000L,
)

/** Disk form of a reverse result; [value] null = "no address here" (sea, …), which is worth remembering too. */
@Serializable
data class CachedReverseGeocode(val value: ReverseGeocode? = null)

/**
 * Nominatim reverse geocoder honouring the OSMF usage policy: identifying User-Agent (set globally in
 * NetworkModule), at most one request per second process-wide, results cached per ~1 km cell in memory and — when a
 * [cache] is given — on disk for [NominatimConfig.diskTtlMs], so the province/district of known places resolves
 * instantly after a restart (pharmacy duty list, fuel region, weather place name).
 */
class NominatimClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val time: TimeSource,
    private val config: NominatimConfig = NominatimConfig(),
    private val cache: CacheStore? = null,
) : ReverseGeocoder {
    private val gate = Mutex()
    private val memoLock = Any()
    private var lastRequestAt = 0L
    private val memo = object : LinkedHashMap<String, ReverseGeocode?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ReverseGeocode?>?) = size > 64
    }

    private fun memoLookup(cell: String): Pair<Boolean, ReverseGeocode?> = synchronized(memoLock) {
        memo.containsKey(cell) to memo[cell]
    }

    private fun remember(cell: String, value: ReverseGeocode?) = synchronized(memoLock) { memo[cell] = value }

    override suspend fun reverse(point: GeoPoint): ReverseGeocode? {
        val cell = String.format(Locale.US, "%.2f,%.2f", point.latitude, point.longitude)
        memoLookup(cell).let { (hit, value) -> if (hit) return value }
        val diskKey = "geocode:reverse:v1:$cell"
        cache?.read(diskKey, CachedReverseGeocode.serializer())?.let { entry ->
            if (entry.ageMillis(time.nowMillis()) in 0 until config.diskTtlMs) {
                remember(cell, entry.value.value)
                return entry.value.value
            }
        }
        return gate.withLock {
            // Another caller may have resolved this cell while we waited for the gate.
            memoLookup(cell).let { (hit, value) -> if (hit) return@withLock value }
            val wait = lastRequestAt + config.minIntervalMs - time.nowMillis()
            if (wait > 0) delay(wait)
            val url = config.baseUrl.newBuilder()
                .addPathSegment("reverse")
                .addQueryParameter("format", "jsonv2")
                .addQueryParameter("lat", String.format(Locale.US, "%.5f", point.latitude))
                .addQueryParameter("lon", String.format(Locale.US, "%.5f", point.longitude))
                .addQueryParameter("zoom", "14")
                .addQueryParameter("addressdetails", "1")
                .addQueryParameter("accept-language", "tr")
                .build()
            try {
                val response = okHttp.fetchJson(Request.Builder().url(url).build(), json, NominatimReverseResponse.serializer())
                val result = if (response.error != null || response.address == null) null else ReverseGeocode.from(response)
                remember(cell, result)
                cache?.write(diskKey, CachedReverseGeocode(result), CachedReverseGeocode.serializer(), time.nowMillis())
                result
            } finally {
                lastRequestAt = time.nowMillis()
            }
        }
    }
}
