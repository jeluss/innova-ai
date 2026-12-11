package com.innova.drive.data.pharmacy

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyDuty
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheFirstRequest
import com.innova.drive.core.network.CachePolicy
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.Prefetcher
import com.innova.drive.core.network.cacheFirst
import com.innova.drive.core.network.cacheFirstFlow
import com.innova.drive.core.network.outcome
import com.innova.drive.core.network.startRefresh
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer

/**
 * Nöbetçi eczaneler from verified provincial sources (İzmir open data, Ankara Eczacı Odası), plus an OSM fallback
 * whose entries are always [PharmacyDutyStatus.UNKNOWN].
 *
 * Caching: on-duty rows per province and calendar day (Europe/Istanbul) — TTL 30 min (2 h low-data); the cache key
 * contains the date, so yesterday's roster is never served as today's; a same-day copy ≤ 2 h old is shown at once while
 * it is refreshed. OSM pharmacies per ~500 m cell, TTL 6 h, shown from cache (≤ 7 days) while refreshing.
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
) : PharmacyRepository, Prefetcher {
    private val byPlate: Map<Int, OnDutySource> = sources.associateBy { it.coverage.plateCode }

    /** Overridable for tests. */
    internal var zone: ZoneId = ZoneId.of("Europe/Istanbul")

    internal var graceMs: Long = CachePolicy.DEFAULT_GRACE_MS

    override val coverage: List<PharmacyCoverage> = sources.map { it.coverage }.sortedBy { it.provinceName }

    override suspend fun onDutyNear(near: GeoPoint, forceRefresh: Boolean): DataResult<OnDutyPharmacies> =
        when (val plate = plateOf(near)) {
            is DataResult.Success -> onDutyInProvince(plate.data, near, forceRefresh)
            is DataResult.Error -> DataResult.Error(plate.error)
        }

    /** Plate code of the province around [near]; the geocoder caches per ~1 km cell (memory + disk). */
    private suspend fun plateOf(near: GeoPoint): DataResult<Int> {
        val place = try {
            geocoder.reverse(near)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            return DataResult.Error(t.toAppError())
        } ?: return DataResult.Error(AppError.LocationUnavailable)
        if (place.countryCode != null && place.countryCode != "tr") return DataResult.Error(AppError.Unsupported("pharmacy-duty:country"))
        val plate = place.plateCode ?: return DataResult.Error(AppError.LocationUnavailable)
        return DataResult.Success(plate, DataProvenance("geocoder", Instant.ofEpochMilli(time.nowMillis())))
    }

    override suspend fun onDutyInProvince(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean): DataResult<OnDutyPharmacies> {
        val (request, today) = dutyRequest(plateCode, near, forceRefresh) ?: return DataResult.Error(AppError.Unsupported("pharmacy-duty:$plateCode"))
        return withoutOutdated(cacheFirst(request), today)
    }

    override fun observeOnDutyNear(near: GeoPoint, forceRefresh: Boolean): Flow<DataResult<OnDutyPharmacies>> = flow {
        val plate = when (val p = plateOf(near)) {
            is DataResult.Success -> p.data
            is DataResult.Error -> {
                emit(DataResult.Error(p.error))
                return@flow
            }
        }
        val (request, today) = dutyRequest(plate, near, forceRefresh) ?: run {
            emit(DataResult.Error(AppError.Unsupported("pharmacy-duty:$plate")))
            return@flow
        }
        emitAll(cacheFirstFlow(request).map { withoutOutdated(it, today) })
    }

    private suspend fun dutyRequest(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean): Pair<CacheFirstRequest<List<OnDutyRow>, OnDutyPharmacies>, LocalDate>? {
        val source = byPlate[plateCode] ?: return null
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val now = time.nowMillis()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return CacheFirstRequest(
            cache = cache,
            key = "pharmacy:duty:v1:$plateCode:$today",
            serializer = ListSerializer(OnDutyRow.serializer()),
            nowMillis = now,
            policy = CachePolicy(
                ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
                serveStaleMillis = SERVE_STALE_MS,
                maxStaleMillis = MAX_STALE_MS,
                graceMillis = graceMs,
            ),
            forceRefresh = forceRefresh,
            sourceName = source.coverage.sourceName,
            fetch = { retryTransient(maxAttempts = 2) { source.fetch(today) } },
            map = { rows -> toResult(source.coverage, rows, near) },
        ) to today
    }

    /** A roster dated before yesterday is outdated (source not updated) → not presented as on duty. */
    private fun withoutOutdated(result: DataResult<OnDutyPharmacies>, today: LocalDate): DataResult<OnDutyPharmacies> {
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

    override suspend fun nearbyDutyUnknown(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Pharmacy>> =
        cacheFirst(osmRequest(near, radiusMeters, forceRefresh))

    override fun observeNearbyDutyUnknown(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): Flow<DataResult<List<Pharmacy>>> =
        cacheFirstFlow(osmRequest(near, radiusMeters, forceRefresh))

    private fun osmRequest(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): CacheFirstRequest<OverpassResponse, List<Pharmacy>> {
        val radius = radiusMeters.coerceIn(300, 20_000)
        val cell = String.format(Locale.US, "%.3f,%.3f", Math.round(near.latitude * 200) / 200.0, Math.round(near.longitude * 200) / 200.0)
        val query = OverpassQueryBuilder.around(near, radius, listOf(TagSelector("amenity", "pharmacy")))
        return CacheFirstRequest(
            cache = cache,
            key = "pharmacy:osm:v1:$cell:$radius",
            serializer = OverpassResponse.serializer(),
            nowMillis = time.nowMillis(),
            policy = CachePolicy(OSM_TTL_MS, serveStaleMillis = OSM_SERVE_STALE_MS, maxStaleMillis = OSM_MAX_STALE_MS, graceMillis = graceMs),
            forceRefresh = forceRefresh,
            sourceName = OSM_SOURCE,
            fetch = { overpass.query(query, near = near) },
            map = { response ->
                response.elements.mapNotNull { osmPharmacy(it, near) }.distinctBy { it.id }.sortedBy { it.distanceMeters }.take(MAX_OSM_RESULTS)
            },
        )
    }

    /**
     * Warms what the pharmacy screen will ask for at [near]: the province's on-duty list where a verified source exists,
     * otherwise the OSM list (skipped in low-data mode). Both are no-ops while their cache is fresh.
     */
    override suspend fun prefetch(near: GeoPoint) {
        val plate = (plateOf(near) as? DataResult.Success)?.data
        if (plate != null && byPlate.containsKey(plate)) {
            onDutyInProvince(plate, near, forceRefresh = false)
        } else if (!runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)) {
            osmRequest(near, DEFAULT_OSM_RADIUS, forceRefresh = false).let { r ->
                if (cache.read(r.key, r.serializer)?.isFresh(r.nowMillis, r.policy.ttlMillis) != true) r.startRefresh().outcome()
            }
        }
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
        /** Same-day roster (the key contains the date) up to 2 h old is shown at once while it is refreshed. */
        const val SERVE_STALE_MS = 2 * 60 * 60_000L
        const val OSM_SERVE_STALE_MS = 7L * 24 * 60 * 60_000L
        const val DEFAULT_OSM_RADIUS = 3_000
        const val OSM_SOURCE = "OpenStreetMap (Overpass)"
        const val OSM_TTL_MS = 6 * 60 * 60_000L
        const val OSM_MAX_STALE_MS = 30L * 24 * 60 * 60_000L
        const val MAX_OSM_RESULTS = 40
    }
}
