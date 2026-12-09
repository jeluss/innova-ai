package com.innova.drive.data.places

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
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
import kotlinx.coroutines.flow.first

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

    /** Dense categories get an Overpass output cap so a city-centre query stays small. */
    fun outputLimit(category: PlaceCategory): Int? = when (category) {
        PlaceCategory.PARKING, PlaceCategory.RESTAURANT, PlaceCategory.CAFE -> 400
        else -> null
    }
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

@Singleton
class PlacesRepositoryImpl @Inject constructor(
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : PlacesRepository {
    /** Overridable for tests. */
    internal var zone: ZoneId = ZoneId.systemDefault()

    override suspend fun nearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Place>> {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val radius = radiusMeters.coerceIn(200, 50_000)
        // ≈ 500 m cells: moving a little inside a city reuses the cached result.
        val cell = String.format(Locale.US, "%.3f,%.3f", Math.round(center.latitude * 200) / 200.0, Math.round(center.longitude * 200) / 200.0)
        val query = OverpassQueryBuilder.around(center, radius, PlaceCategoryTags.selectors(category), limit = PlaceCategoryTags.outputLimit(category))
        return cachedFetch(
            cache = cache,
            key = "places:v1:${category.name}:$cell:$radius",
            serializer = OverpassResponse.serializer(),
            nowMillis = time.nowMillis(),
            ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            maxStaleMillis = MAX_STALE_MS,
            fetch = { overpass.query(query) },
            map = { response -> map(response, category, center) },
        )
    }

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
        const val TTL_MS = 10 * 60_000L
        const val TTL_LOW_DATA_MS = 30 * 60_000L
        const val MAX_STALE_MS = 7 * 24 * 60 * 60_000L
        const val MAX_RESULTS = 60
    }
}
