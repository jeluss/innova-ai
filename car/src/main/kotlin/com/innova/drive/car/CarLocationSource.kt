package com.innova.drive.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Minimal device-location access for the car screens. Will be swapped for `:core:location`'s
 * provider during integration; kept tiny on purpose.
 */
interface CarLocationSource {
    /** Current position, or [AppError.PermissionDenied] / [AppError.LocationUnavailable]. Never throws. */
    suspend fun current(): DataResult<GeoPoint>
}

class LocationManagerCarLocationSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val time: TimeSource,
) : CarLocationSource {

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked below; SecurityException still caught
    override suspend fun current(): DataResult<GeoPoint> {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION) && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            return DataResult.Error(AppError.PermissionDenied(Manifest.permission.ACCESS_FINE_LOCATION))
        }
        val lm = context.getSystemService(LocationManager::class.java)
            ?: return DataResult.Error(AppError.LocationUnavailable)
        return try {
            val last = bestLastKnown(lm)
            val location = if (last != null && ageMs(last) <= FRESH_ENOUGH_MS) {
                last
            } else {
                // A last-known fix older than MAX_FALLBACK_AGE_MS (e.g. yesterday's) must not be presented
                // as the current position (fuel/places/weather nearby, saved parking spot).
                currentFix(lm) ?: last?.takeIf { ageMs(it) <= MAX_FALLBACK_AGE_MS }
            }
            location?.let {
                // Provenance carries the fix's real time, not "now".
                val fixAt = time.nowMillis() - ageMs(it).coerceAtLeast(0L)
                DataResult.Success(GeoPoint(it.latitude, it.longitude), DataProvenance(SOURCE, Instant.ofEpochMilli(fixAt)))
            } ?: DataResult.Error(AppError.LocationUnavailable)
        } catch (e: SecurityException) {
            DataResult.Error(AppError.PermissionDenied(Manifest.permission.ACCESS_FINE_LOCATION))
        } catch (e: IllegalArgumentException) {
            DataResult.Error(AppError.LocationUnavailable)
        }
    }

    private fun ageMs(location: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000L

    @SuppressLint("MissingPermission")
    private fun bestLastKnown(lm: LocationManager): Location? =
        lm.getProviders(true)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .minByOrNull { ageMs(it) }

    @SuppressLint("MissingPermission")
    private suspend fun currentFix(lm: LocationManager): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val enabled = lm.getProviders(true)
        val provider = listOf(FUSED, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { it in enabled } ?: return null
        return withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                try {
                    lm.getCurrentLocation(provider, signal, executor) { location -> if (cont.isActive) cont.resume(location) }
                } catch (e: RuntimeException) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private companion object {
        const val SOURCE = "Cihaz konumu"
        const val FUSED = "fused"
        const val FRESH_ENOUGH_MS = 2 * 60_000L
        const val MAX_FALLBACK_AGE_MS = 10 * 60_000L
        const val CURRENT_FIX_TIMEOUT_MS = 10_000L
        val executor = Executors.newSingleThreadExecutor()
    }
}
