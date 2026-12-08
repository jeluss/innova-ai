package com.innova.drive.core.model

enum class PlaceCategory {
    FUEL, RESTAURANT, REST_AREA, PARKING, SUPERMARKET, PHARMACY, HOSPITAL, TIRE_SHOP, CAR_REPAIR, EV_CHARGING, CAFE
}

data class Place(
    val id: String,
    val name: String,
    val category: PlaceCategory,
    val location: GeoPoint,
    val distanceMeters: Double,
    val address: String?,
    val phone: String?,
    /** Raw opening_hours; show open/closed only if parseable and reliable. */
    val openingHours: String?,
    /** Null = unknown. Only set when computed from reliable opening hours. */
    val isOpenNow: Boolean?,
)

interface PlacesRepository {
    suspend fun nearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int = 5_000, forceRefresh: Boolean = false): DataResult<List<Place>>
}

/** Destination handed to an external navigation app (Google Maps). */
data class NavigationTarget(val name: String, val location: GeoPoint, val address: String? = null)

/** User-saved locations. */
enum class FavoriteKind { HOME, WORK, SCHOOL, OTHER }

data class FavoriteLocation(val id: Long, val kind: FavoriteKind, val label: String, val location: GeoPoint, val address: String?)
