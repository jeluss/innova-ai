package com.innova.drive.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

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

    /**
     * Cache-first stream for screens: a cached list (fresh, or recent with its real `fetchedAt` and `fromCache = true`)
     * is emitted at once, then the network result when a refresh was needed. Completes after the last emission.
     */
    fun observeNearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int = 5_000, forceRefresh: Boolean = false): Flow<DataResult<List<Place>>> =
        flow { emit(nearby(center, category, radiusMeters, forceRefresh)) }
}

/** Destination handed to an external navigation app (Google Maps). */
data class NavigationTarget(val name: String, val location: GeoPoint, val address: String? = null)

/** User-saved locations. */
enum class FavoriteKind { HOME, WORK, SCHOOL, OTHER }

data class FavoriteLocation(val id: Long, val kind: FavoriteKind, val label: String, val location: GeoPoint, val address: String?)
