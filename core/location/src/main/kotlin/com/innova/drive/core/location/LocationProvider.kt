package com.innova.drive.core.location

import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** One position fix. Optional fields are null when the source did not provide them. */
data class LocationFix(
    val point: GeoPoint,
    /** Horizontal accuracy radius (68 %), meters. */
    val accuracyMeters: Float?,
    val speedMetersPerSecond: Float?,
    val bearingDegrees: Float?,
    val altitudeMeters: Double?,
    /** Wall-clock time of the fix (epoch millis). */
    val timeMillis: Long,
    /** Monotonic timestamp of the fix (SystemClock.elapsedRealtimeNanos base) for age checks. */
    val elapsedRealtimeNanos: Long,
    /** "fused", "gps", "network", ... */
    val provider: String?,
) {
    val speedKmh: Float? get() = speedMetersPerSecond?.let { it * 3.6f }
}

enum class LocationPermission {
    /** ACCESS_FINE_LOCATION granted. */
    PRECISE,
    /** Only ACCESS_COARSE_LOCATION granted (≈ 2 km accuracy; trip recording should not run). */
    APPROXIMATE,
    DENIED,
}

/**
 * Location access for the whole app. Never throws for missing permission or disabled location services:
 * failures come back as [DataResult.Error] with [com.innova.drive.core.model.AppError.PermissionDenied] or
 * [com.innova.drive.core.model.AppError.LocationUnavailable].
 */
interface LocationProvider {
    /** Current runtime-permission state; refreshed whenever the app returns to foreground or [refreshPermission] is called. */
    val permission: StateFlow<LocationPermission>

    /** Re-reads permission state (call after the permission dialog closes). */
    fun refreshPermission()

    /**
     * A single fix: a cached fix not older than [maxAgeMs] if available, otherwise a fresh one within
     * [timeoutMs]. When only an older fix exists it is returned as [DataResult.Error.cached].
     */
    suspend fun currentLocation(maxAgeMs: Long = 60_000, timeoutMs: Long = 10_000): DataResult<LocationFix>

    /**
     * Fast fix for "near me" screens and cache warming: a cached fix (fused or platform last-known) is returned at once
     * when it is recent enough — ≤ [maxAgeMs] if it was taken while slow/stationary, ≤ [movingMaxAgeMs] if it reported a
     * speed above ~18 km/h (the car has moved on since) — and its accuracy is ≤ [maxAccuracyMeters]. Only otherwise does
     * it wait for a fresh fix, at most [timeoutMs]. The fix keeps its own time (`LocationFix.timeMillis`).
     */
    suspend fun quickLocation(
        maxAgeMs: Long = QUICK_MAX_AGE_MS,
        movingMaxAgeMs: Long = QUICK_MOVING_MAX_AGE_MS,
        maxAccuracyMeters: Float = QUICK_MAX_ACCURACY_M,
        timeoutMs: Long = QUICK_TIMEOUT_MS,
    ): DataResult<LocationFix> = currentLocation(movingMaxAgeMs, timeoutMs)

    /**
     * Newest fix the system already has (fused or platform last-known), whatever its age. Never turns on GPS or
     * waits: for background work that only needs a coarse area. Null without permission or when none exists.
     */
    suspend fun lastKnownLocation(): LocationFix? = null

    /**
     * Continuous updates, active only while collected (unregistered on cancellation). Balanced power by
     * default; [highAccuracy] uses GPS (trip recording). Emits one [DataResult.Error] and completes when
     * permission is missing.
     */
    fun locationUpdates(intervalMs: Long = 5_000, highAccuracy: Boolean = false): Flow<DataResult<LocationFix>>

    companion object {
        const val QUICK_MAX_AGE_MS = 5 * 60_000L
        const val QUICK_MOVING_MAX_AGE_MS = 30_000L
        const val QUICK_MAX_ACCURACY_M = 500f
        const val QUICK_TIMEOUT_MS = 5_000L
        /** Above this speed a cached fix is treated as "moving" (≈ 18 km/h). */
        const val MOVING_SPEED_MS = 5f
    }
}
