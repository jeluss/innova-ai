package com.innova.drive.data.places

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheFirstRequest
import com.innova.drive.core.network.CachePolicy
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.Prefetcher
import com.innova.drive.core.network.cacheFirst
import com.innova.drive.core.network.cacheFirstFlow
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassElement
import com.innova.drive.core.network.overpass.OverpassQueryBuilder
import com.innova.drive.core.network.overpass.OverpassResponse
import com.innova.drive.core.network.overpass.TagSelector
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/** OSM tags per category (see docs/API_RESEARCH.md §4). */
object PlaceCategoryTags {
    fun selectors(category: PlaceCategory): List<TagSelector> = when (category) {
        PlaceCategory.FUEL -> listOf(TagSelector("amenity", "fuel"))
        PlaceCategory.RESTAURANT -> listOf(TagSelector("amenity", "restaurant"))
        PlaceCategory.CAFE -> listOf(TagSelector("amenity", "cafe"))
        PlaceCategory.REST_AREA -> listOf(TagSelector("highway", "services"), TagSelector("highway", "rest_area"))
        PlaceCategory.PARKING -> listOf(TagSelector("amenity", "parking"))
        PlaceCategory.SUPERMARKET -> listOf(TagSelector("shop", "supermarket"))
        PlaceCategory.PHARMACY -> listOf(TagSelector("amenity", "pharmacy"))
        PlaceCategory.HOSPITAL -> listOf(TagSelector("amenity", "hospital"))
        PlaceCategory.TIRE_SHOP -> listOf(TagSelector("shop", "tyres"))
        PlaceCategory.CAR_REPAIR -> listOf(TagSelector("shop", "car_repair"))
        PlaceCategory.EV_CHARGING -> listOf(TagSelector("amenity", "charging_station"))
    }

    /**
     * Safety cap for dense categories (a 5 km city-centre restaurant query measured 692 elements / 206 KB in Kadıköy on
     * 2026-12-10). High enough never to truncate a normal 5 km answer — with `qt` order a truncated answer would be an
     * arbitrary spatial subset, not the nearest places.
     */
    fun outputLimit(category: PlaceCategory): Int? = when (category) {
        PlaceCategory.PARKING, PlaceCategory.RESTAURANT, PlaceCategory.CAFE -> 1_500
        else -> null
    }

    /** True when [tags] belong to [category] (an element can belong to several). */
    fun matches(category: PlaceCategory, tags: Map<String, String>): Boolean = selectors(category).any { it.matches(tags) }

    /**
     * Categories warmed together by one combined prefetch query. The dense ones (restaurants, cafés, parking: ~500 KB
     * together in a city centre) are only fetched when the driver opens them.
     */
    val PREFETCHED: List<PlaceCategory> = listOf(
        PlaceCategory.FUEL, PlaceCategory.REST_AREA, PlaceCategory.SUPERMARKET, PlaceCategory.PHARMACY,
        PlaceCategory.HOSPITAL, PlaceCategory.TIRE_SHOP, PlaceCategory.CAR_REPAIR, PlaceCategory.EV_CHARGING,
    )
}

/** Pure mapping helpers shared with tests. */
object PlaceMapper {
    /** "Bağdat Cd. 12, Kadıköy" from addr:* tags; null if none. */
    fun address(tags: Map<String, String>): String? {
        val street = listOfNotNull(tags["addr:street"], tags["addr:housenumber"]).joinToString(" ").ifBlank { null }
        val area = tags["addr:district"] ?: tags["addr:suburb"] ?: tags["addr:city"]
        return listOfNotNull(street, area).joinToString(", ").ifBlank { null }
    }

    fun phone(tags: Map<String, String>): String? = (tags["phone"] ?: tags["contact:phone"] ?: tags["contact:mobile"])
        ?.split(';')?.firstOrNull()?.trim()?.ifBlank { null }

    /** OSM name; falls back to brand/operator. Empty when the object has none (UI shows the category label). */
    fun name(tags: Map<String, String>): String =
        (tags["name"] ?: tags["name:tr"] ?: tags["brand"] ?: tags["operator"] ?: "").trim()

    fun toPlace(e: OverpassElement, category: PlaceCategory, center: GeoPoint, now: java.time.LocalDateTime): Place? {
        val point = e.point() ?: return null
        val hours = e.tags["opening_hours"]
        return Place(
            id = "osm:${e.key}",
            name = name(e.tags),
            category = category,
            location = point,
            distanceMeters = center.distanceTo(point),
            address = address(e.tags),
            phone = phone(e.tags),
            openingHours = hours,
            isOpenNow = OpeningHours.isOpenAt(hours, now),
        )
    }
}

/**
 * Nearby places from OpenStreetMap (Overpass), cache-first: per category and ~500 m cell, fresh for 10 min (30 min in
 * low-data mode); a copy up to 24 h old is shown at once while it is refreshed in the background; on failure a copy up
 * to 7 days old comes back inside [DataResult.Error.cached]. [prefetch] warms all sparse categories with one request.
 */
@Singleton
class PlacesRepositoryImpl @Inject constructor(
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : PlacesRepository, Prefetcher {
    /** Overridable for tests. */
    internal var zone: ZoneId = ZoneId.systemDefault()
    internal var graceMs: Long = CachePolicy.DEFAULT_GRACE_MS

    override suspend fun nearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Place>> =
        cacheFirst(request(center, category, radiusMeters, forceRefresh))

    override fun observeNearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int, forceRefresh: Boolean): Flow<DataResult<List<Place>>> =
        flow { emitAll(cacheFirstFlow(request(center, category, radiusMeters, forceRefresh))) }

    private suspend fun request(center: GeoPoint, category: PlaceCategory, radiusMeters: Int, forceRefresh: Boolean): CacheFirstRequest<OverpassResponse, List<Place>> {
        val radius = radiusMeters.coerceIn(200, 50_000)
        val query = OverpassQueryBuilder.around(center, radius, PlaceCategoryTags.selectors(category), limit = PlaceCategoryTags.outputLimit(category))
        return CacheFirstRequest(
            cache = cache,
            key = key(category, center, radius),
            serializer = OverpassResponse.serializer(),
            nowMillis = time.nowMillis(),
            policy = policy(),
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            fetch = { overpass.query(query, near = center) },
            map = { response -> map(response, category, center) },
        )
    }

    /**
     * Warms the [PlaceCategoryTags.PREFETCHED] categories around [near] at the default radius with ONE combined Overpass
     * request, split per category into the same cache entries [nearby] reads. No request when they are all still
     * fresh or in low-data mode.
     */
    override suspend fun prefetch(near: GeoPoint) {
        if (lowData()) return
        val now = time.nowMillis()
        val radius = DEFAULT_RADIUS
        val policy = policy()
        val stale = PlaceCategoryTags.PREFETCHED.filter { category ->
            cache.read(key(category, near, radius), OverpassResponse.serializer())?.isFresh(now, policy.ttlMillis) != true
        }
        if (stale.isEmpty()) return
        val selectors = stale.flatMap(PlaceCategoryTags::selectors).distinct()
        val ql = OverpassQueryBuilder.around(near, radius, selectors)
        cache.refresh("places:prefetch:${cell(near)}") {
            val response = overpass.query(ql, near = near)
            stale.forEach { category ->
                val own = response.elements.filter { PlaceCategoryTags.matches(category, it.tags) }
                cache.write(key(category, near, radius), OverpassResponse(own), OverpassResponse.serializer(), now)
            }
        }.await()
    }

    private suspend fun lowData() = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)

    private suspend fun policy() = CachePolicy(
        ttlMillis = if (lowData()) TTL_LOW_DATA_MS else TTL_MS,
        serveStaleMillis = SERVE_STALE_MS,
        maxStaleMillis = MAX_STALE_MS,
        graceMillis = graceMs,
    )

    private fun cell(p: GeoPoint): String =
        // ≈ 500 m cells: moving a little inside a city reuses the cached result.
        String.format(Locale.US, "%.3f,%.3f", Math.round(p.latitude * 200) / 200.0, Math.round(p.longitude * 200) / 200.0)

    private fun key(category: PlaceCategory, center: GeoPoint, radius: Int) = "places:v1:${category.name}:${cell(center)}:$radius"

    private fun map(response: OverpassResponse, category: PlaceCategory, center: GeoPoint): List<Place> {
        val now = Instant.ofEpochMilli(time.nowMillis()).atZone(zone).toLocalDateTime()
        return response.elements.asSequence()
            .mapNotNull { PlaceMapper.toPlace(it, category, center, now) }
            .distinctBy { it.id }
            .sortedBy { it.distanceMeters }
            .take(MAX_RESULTS)
            .toList()
    }

    companion object {
        const val SOURCE = "OpenStreetMap (Overpass)"
        const val DEFAULT_RADIUS = 5_000
        const val TTL_MS = 10 * 60_000L
        const val TTL_LOW_DATA_MS = 30 * 60_000L
        /** POIs change slowly: a copy up to a day old is shown instantly while it is refreshed. */
        const val SERVE_STALE_MS = 24 * 60 * 60_000L
        const val MAX_STALE_MS = 7 * 24 * 60 * 60_000L
        const val MAX_RESULTS = 60
    }
}
