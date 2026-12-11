package com.innova.drive.core.model

import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

enum class FuelType { GASOLINE, DIESEL, LPG }

/**
 * How trustworthy a price is. Never show a regional/brand price as a pump price.
 * UI must render [kind] as a visible label.
 */
enum class PriceKind {
    /** Price published for this exact station. */
    STATION,
    /** Distributor (brand) price for the station's province/district. Most stations of the brand match it, but not guaranteed. */
    BRAND_DISTRICT,
    /** Official/regional average (e.g. EPDK). */
    REGIONAL_AVERAGE,
}

data class FuelPrice(
    val fuelType: FuelType,
    /** TRY per liter. */
    val pricePerLiter: BigDecimal,
    val kind: PriceKind,
    val updatedAt: Instant,
    val sourceName: String,
)

data class FuelStation(
    val id: String,
    val name: String,
    /** Normalized brand key, e.g. "shell", "opet", "po", "bp", "totalenergies", "tp", "aytemiz". Null if unknown. */
    val brand: String?,
    val brandDisplayName: String?,
    val location: GeoPoint,
    val distanceMeters: Double,
    val address: String?,
    /** Raw OSM opening_hours string, only if present in source. */
    val openingHours: String?,
    val prices: List<FuelPrice>,
) {
    fun priceFor(type: FuelType): FuelPrice? = prices.firstOrNull { it.fuelType == type }
}

enum class FuelSort { NEAREST, CHEAPEST, PREFERRED_BRAND, BALANCED }

data class FuelQuery(
    val center: GeoPoint,
    val radiusMeters: Int = 5_000,
    val fuelType: FuelType = FuelType.GASOLINE,
    val sort: FuelSort = FuelSort.NEAREST,
    val preferredBrands: Set<String> = emptySet(),
)

interface FuelRepository {
    suspend fun nearbyStations(query: FuelQuery, forceRefresh: Boolean = false): DataResult<List<FuelStation>>

    /** Cache-first stream (see [PlacesRepository.observeNearby]); prices are attached in every emission. */
    fun observeNearbyStations(query: FuelQuery, forceRefresh: Boolean = false): Flow<DataResult<List<FuelStation>>> =
        flow { emit(nearbyStations(query, forceRefresh)) }
}

/** Pure cost calculator inputs/outputs. */
data class FuelCostEstimate(
    val liters: Double,
    val totalCost: BigDecimal,
    val tripDistanceKm: Double?,
    val tripCost: BigDecimal?,
)
