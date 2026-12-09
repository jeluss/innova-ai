package com.innova.drive.data.pharmacy

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyDuty
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassElement
import com.innova.drive.core.network.overpass.OverpassQueryBuilder
import com.innova.drive.core.network.overpass.OverpassResponse
import com.innova.drive.core.network.overpass.TagSelector
import com.innova.drive.core.network.retryTransient
import com.innova.drive.core.network.toAppError
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer

/**
 * Nöbetçi eczaneler from verified provincial sources (İzmir open data, Ankara Eczacı Odası), plus an OSM fallback
 * whose entries are always [PharmacyDutyStatus.UNKNOWN].
 *
 * Caching: on-duty rows per province and calendar day (Europe/Istanbul) — TTL 30 min (2 h low-data); the cache key
 * contains the date, so yesterday's roster is never served as today's. OSM pharmacies per ~500 m cell, TTL 6 h.
 * The user's position is never sent to the duty sources (they are fetched per province); it is only used for
 * reverse geocoding (Nominatim, rate-limited client) and on-device distance sorting.
 */
@Singleton
class PharmacyRepositoryImpl @Inject constructor(
    sources: Set<@JvmSuppressWildcards OnDutySource>,
    private val geocoder: ReverseGeocoder,
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : PharmacyRepository {
    private val byPlate: Map<Int, OnDutySource> = sources.associateBy { it.coverage.plateCode }

    /** Overridable for tests. */
    internal var zone: ZoneId = ZoneId.of("Europe/Istanbul")

    override val coverage: List<PharmacyCoverage> = sources.map { it.coverage }.sortedBy { it.provinceName }

    override suspend fun onDutyNear(near: GeoPoint, forceRefresh: Boolean): DataResult<OnDutyPharmacies> {
        val place = try {
            geocoder.reverse(near)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            return DataResult.Error(t.toAppError())
        } ?: return DataResult.Error(AppError.LocationUnavailable)
        if (place.countryCode != null && place.countryCode != "tr") return DataResult.Error(AppError.Unsupported("pharmacy-duty:country"))
        val plate = place.plateCode ?: return DataResult.Error(AppError.LocationUnavailable)
        return onDutyInProvince(plate, near, forceRefresh)
    }

    override suspend fun onDutyInProvince(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean): DataResult<OnDutyPharmacies> {
        val source = byPlate[plateCode] ?: return DataResult.Error(AppError.Unsupported("pharmacy-duty:$plateCode"))
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val now = time.nowMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val result = cachedFetch(
            cache = cache,
            key = "pharmacy:duty:v1:$plateCode:$today",
            serializer = ListSerializer(OnDutyRow.serializer()),
            nowMillis = now,
            ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = source.coverage.sourceName,
            maxStaleMillis = MAX_STALE_MS,
            fetch = { retryTransient(maxAttempts = 2) { source.fetch(today) } },
            map = { rows -> toResult(source.coverage, rows, near) },
        )
        // A roster dated before yesterday is outdated (source not updated) → not presented as on duty.
        fun outdated(r: OnDutyPharmacies) = r.dutyDate?.isBefore(today.minusDays(1)) == true
        return when (result) {
            is DataResult.Success -> if (outdated(result.data)) DataResult.Error(AppError.NoData) else result
            is DataResult.Error -> if (result.cached?.let(::outdated) == true) DataResult.Error(result.error) else result
        }
    }

    private fun toResult(coverage: PharmacyCoverage, rows: List<OnDutyRow>, near: GeoPoint?): OnDutyPharmacies {
        val pharmacies = rows.map { row ->
            val location = if (row.latitude != null && row.longitude != null) {
                runCatching { GeoPoint(row.latitude, row.longitude) }.getOrNull()
            } else {
                null
            }
            Pharmacy(
                id = "duty:${coverage.plateCode}:${row.dutyDate}:" +
                    "${row.name.lowercase(Locale.ROOT)}|${row.address.orEmpty()}".hashCode().toUInt().toString(16),
                name = row.name,
                address = row.address,
                phone = row.phone,
                location = location,
                distanceMeters = if (near != null && location != null) near.distanceTo(location) else null,
                district = row.district,
                note = row.note,
                dutyStatus = PharmacyDutyStatus.ON_DUTY,
                duty = PharmacyDuty(
                    date = LocalDate.parse(row.dutyDate),
                    startsAt = row.dutyStart?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
                    sourceText = row.sourceText,
                ),
                sourceName = coverage.sourceName,
            )
        }
        val sorted = if (near != null) {
            pharmacies.sortedWith(compareBy<Pharmacy, Double?>(nullsLast()) { it.distanceMeters }.thenBy { it.name })
        } else {
            pharmacies.sortedWith(compareBy<Pharmacy, String?>(nullsLast()) { it.district }.thenBy { it.name })
        }
        return OnDutyPharmacies(coverage, pharmacies.maxOfOrNull { it.duty!!.date }, sorted)
    }

    override suspend fun nearbyDutyUnknown(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Pharmacy>> {
        val radius = radiusMeters.coerceIn(300, 20_000)
        val cell = String.format(Locale.US, "%.3f,%.3f", Math.round(near.latitude * 200) / 200.0, Math.round(near.longitude * 200) / 200.0)
        val query = OverpassQueryBuilder.around(near, radius, listOf(TagSelector("amenity", "pharmacy")))
        return cachedFetch(
            cache = cache,
            key = "pharmacy:osm:v1:$cell:$radius",
            serializer = OverpassResponse.serializer(),
            nowMillis = time.nowMillis(),
            ttlMillis = OSM_TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = OSM_SOURCE,
            maxStaleMillis = OSM_MAX_STALE_MS,
            fetch = { overpass.query(query) },
            map = { response ->
                response.elements.mapNotNull { osmPharmacy(it, near) }.distinctBy { it.id }.sortedBy { it.distanceMeters }.take(MAX_OSM_RESULTS)
            },
        )
    }

    private fun osmPharmacy(e: OverpassElement, near: GeoPoint): Pharmacy? {
        val t = e.tags
        if (t["amenity"] != "pharmacy") return null
        val point = e.point() ?: return null
        val street = listOfNotNull(t["addr:street"], t["addr:housenumber"]).joinToString(" ").ifBlank { null }
        val area = t["addr:district"] ?: t["addr:suburb"] ?: t["addr:city"]
        return Pharmacy(
            id = "osm:${e.key}",
            name = (t["name"] ?: t["name:tr"] ?: t["brand"] ?: "").trim(),
            address = listOfNotNull(street, area).joinToString(", ").ifBlank { null },
            phone = normalizePhone((t["phone"] ?: t["contact:phone"])?.split(';')?.firstOrNull()),
            location = point,
            distanceMeters = near.distanceTo(point),
            district = t["addr:district"],
            note = null,
            dutyStatus = PharmacyDutyStatus.UNKNOWN,
            duty = null,
            sourceName = OSM_SOURCE,
        )
    }

    companion object {
        const val TTL_MS = 30 * 60_000L
        const val TTL_LOW_DATA_MS = 2 * 60 * 60_000L
        const val MAX_STALE_MS = 24 * 60 * 60_000L
        const val OSM_SOURCE = "OpenStreetMap (Overpass)"
        const val OSM_TTL_MS = 6 * 60 * 60_000L
        const val OSM_MAX_STALE_MS = 30L * 24 * 60 * 60_000L
        const val MAX_OSM_RESULTS = 40
    }
}
