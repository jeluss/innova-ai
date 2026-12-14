package com.innova.drive.core.model

import java.time.Duration
import java.time.Instant

data class TripStats(
    val id: Long,
    val startedAt: Instant,
    val endedAt: Instant?,
    val distanceMeters: Double,
    val movingDuration: Duration,
    val totalDuration: Duration,
    /** Average over moving time, from GPS. */
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val currentAltitudeMeters: Double?,
    val currentBearingDegrees: Float?,
    val estimatedFuelCostTry: java.math.BigDecimal?,
    /** Live GPS speed of the active trip (km/h); null for finished trips. */
    val currentSpeedKmh: Float? = null,
)

/** One recorded point of a trip (sampled every few seconds / metres). */
data class TrackPoint(val point: GeoPoint, val timeMillis: Long, val speedKmh: Float?)

data class ParkedLocation(val location: GeoPoint, val savedAt: Instant, val note: String?)

interface TripRepository {
    /** Live trip, null when no trip is active. */
    val activeTrip: kotlinx.coroutines.flow.Flow<TripStats?>
    val history: kotlinx.coroutines.flow.Flow<List<TripStats>>
    val lastParkedLocation: kotlinx.coroutines.flow.Flow<ParkedLocation?>
    suspend fun startTrip()
    suspend fun stopTrip()
    suspend fun saveParkedLocation(location: GeoPoint, note: String? = null)
    suspend fun deleteHistory()

    /** Recorded path of a trip, oldest first; empty when nothing was recorded. */
    suspend fun track(tripId: Long): List<TrackPoint> = emptyList()
}
