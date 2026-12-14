package com.innova.drive.core.safety

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * One phone GPS speed sample.
 *
 * @param speedKmh speed over ground reported by the location provider.
 * @param ageMillis how old the underlying fix already was when it was delivered (based on
 *   `elapsedRealtimeNanos`, so it is immune to wall-clock jumps).
 */
data class GpsSpeedFix(
    val speedKmh: Float,
    val ageMillis: Long,
    /** Provider's 68 % speed uncertainty (km/h), when it reports one. */
    val speedAccuracyKmh: Float? = null,
)

/**
 * Source of phone GPS speed for [SafetyControllerImpl]. Internal plumbing of `:core:safety`:
 * other modules should use [com.innova.drive.core.model.SafetyController] only.
 *
 * The flow is collected only while the car is connected; collection must stop all location
 * updates when cancelled. If the location permission is missing the flow simply completes
 * without emitting (never crashes) — the safety logic then treats GPS as "no recent fix".
 */
interface GpsSpeedSource {
    fun speedFixes(): Flow<GpsSpeedFix>
}

/**
 * Default [GpsSpeedSource] using the platform [LocationManager] (GPS + passive providers).
 * The passive provider also delivers fixes that other apps (e.g. Google Maps during guidance)
 * request, at no extra power cost.
 */
class LocationManagerGpsSpeedSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : GpsSpeedSource {

    private fun hasFinePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked in hasFinePermission(); SecurityException still caught
    override fun speedFixes(): Flow<GpsSpeedFix> {
        if (!hasFinePermission()) return emptyFlow()
        val lm = context.getSystemService(LocationManager::class.java) ?: return emptyFlow()
        return callbackFlow {
            val listener = LocationListener { location: Location ->
                if (location.hasSpeed()) {
                    val ageNanos = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
                    val accuracy = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond * MPS_TO_KMH else null
                    trySend(GpsSpeedFix(location.speed * MPS_TO_KMH, (ageNanos / 1_000_000L).coerceAtLeast(0L), accuracy))
                }
            }
            val providers = buildList {
                if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
                if (lm.allProviders.contains(LocationManager.PASSIVE_PROVIDER)) add(LocationManager.PASSIVE_PROVIDER)
            }
            for (provider in providers) {
                try {
                    lm.requestLocationUpdates(provider, UPDATE_INTERVAL_MS, 0f, listener, Looper.getMainLooper())
                } catch (e: SecurityException) {
                    Log.w(TAG, "location permission revoked for $provider")
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "provider unavailable: $provider")
                }
            }
            awaitClose { runCatching { lm.removeUpdates(listener) } }
        }
    }

    private companion object {
        const val TAG = "GpsSpeedSource"
        const val UPDATE_INTERVAL_MS = 1_000L
        const val MPS_TO_KMH = 3.6f
    }
}
