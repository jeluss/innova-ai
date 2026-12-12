package com.innova.drive.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [LocationProvider] backed by the fused location provider when Google Play services is available, and by
 * the platform [LocationManager] otherwise (or when the fused provider gives nothing in time).
 */
@Singleton
class AndroidLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : LocationProvider {

    private val locationManager: LocationManager? = context.getSystemService(LocationManager::class.java)
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)
    private val _permission = MutableStateFlow(readPermission())
    override val permission: StateFlow<LocationPermission> = _permission.asStateFlow()

    private val fused: FusedLocationProviderClient? by lazy {
        val ok = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
        if (ok) runCatching { LocationServices.getFusedLocationProviderClient(context) }.getOrNull() else null
    }

    init {
        Handler(Looper.getMainLooper()).post {
            runCatching {
                ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                    override fun onStart(owner: LifecycleOwner) = refreshPermission()
                })
            }
        }
    }

    override fun refreshPermission() {
        _permission.value = readPermission()
    }

    private fun readPermission(): LocationPermission {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return when {
            fine -> LocationPermission.PRECISE
            coarse -> LocationPermission.APPROXIMATE
            else -> LocationPermission.DENIED
        }
    }

    private fun denied(): DataResult.Error<LocationFix> =
        DataResult.Error(AppError.PermissionDenied(Manifest.permission.ACCESS_FINE_LOCATION))

    @SuppressLint("MissingPermission") // checked via readPermission(); SecurityException still caught
    override suspend fun currentLocation(maxAgeMs: Long, timeoutMs: Long): DataResult<LocationFix> {
        val perm = readPermission().also { _permission.value = it }
        if (perm == LocationPermission.DENIED) return denied()
        val lm = locationManager ?: return DataResult.Error(AppError.Unsupported("no LocationManager"))
        if (!LocationManagerCompat.isLocationEnabled(lm)) return DataResult.Error(AppError.LocationUnavailable)
        return try {
            var stale: Location? = null
            fused?.let { client ->
                val last = runCatching { client.lastLocation.await() }.getOrNull()
                if (last != null && ageMillis(last) <= maxAgeMs) return success(last)
                stale = newer(stale, last)
                val priority = if (perm == LocationPermission.PRECISE) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
                val request = CurrentLocationRequest.Builder()
                    .setPriority(priority)
                    .setMaxUpdateAgeMillis(maxAgeMs)
                    .setDurationMillis(timeoutMs)
                    .build()
                val cts = CancellationTokenSource()
                val fresh = try {
                    withTimeoutOrNull(timeoutMs + 1_000) { runCatching { client.getCurrentLocation(request, cts.token).await(cts) }.getOrNull() }
                } finally {
                    cts.cancel()
                }
                if (fresh != null) return success(fresh)
            }
            val last = platformLastKnown(lm)
            if (last != null && ageMillis(last) <= maxAgeMs) return success(last)
            stale = newer(stale, last)
            val provider = bestPlatformProvider(lm, perm)
            val fresh = provider?.let { platformCurrent(lm, it, timeoutMs) }
            when {
                fresh != null -> success(fresh)
                stale != null -> DataResult.Error(AppError.LocationUnavailable, toFix(stale!!), provenance(stale!!, fromCache = true))
                else -> DataResult.Error(AppError.LocationUnavailable)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (s: SecurityException) {
            denied()
        } catch (t: Throwable) {
            DataResult.Error(AppError.LocationUnavailable)
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun lastKnownLocation(): LocationFix? {
        val perm = readPermission().also { _permission.value = it }
        if (perm == LocationPermission.DENIED) return null
        val lm = locationManager ?: return null
        return try {
            val fusedLast = fused?.let { client -> withTimeoutOrNull(LAST_LOCATION_TIMEOUT_MS) { runCatching { client.lastLocation.await() }.getOrNull() } }
            newer(fusedLast, platformLastKnown(lm))?.let { toFix(it) }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun quickLocation(
        maxAgeMs: Long,
        movingMaxAgeMs: Long,
        maxAccuracyMeters: Float,
        timeoutMs: Long,
    ): DataResult<LocationFix> {
        val perm = readPermission().also { _permission.value = it }
        if (perm == LocationPermission.DENIED) return denied()
        val lm = locationManager ?: return DataResult.Error(AppError.Unsupported("no LocationManager"))
        if (!LocationManagerCompat.isLocationEnabled(lm)) return DataResult.Error(AppError.LocationUnavailable)
        try {
            val fusedLast = fused?.let { client -> withTimeoutOrNull(LAST_LOCATION_TIMEOUT_MS) { runCatching { client.lastLocation.await() }.getOrNull() } }
            val platform = lm.allProviders.mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            val candidates = listOfNotNull(fusedLast) + platform
            val usable = candidates.filter { l ->
                val moving = l.hasSpeed() && l.speed > LocationProvider.MOVING_SPEED_MS
                val age = ageMillis(l)
                age in 0..(if (moving) movingMaxAgeMs else maxAgeMs) && (!l.hasAccuracy() || l.accuracy <= maxAccuracyMeters)
            }.maxByOrNull { it.elapsedRealtimeNanos }
            if (usable != null) return success(usable)
        } catch (c: CancellationException) {
            throw c
        } catch (s: SecurityException) {
            return denied()
        } catch (t: Throwable) {
            // fall through to a fresh fix
        }
        // Every acceptable cached fix was considered above → ask for a fresh one (older fixes come back only as stale cache).
        return currentLocation(maxAgeMs = 0, timeoutMs = timeoutMs)
    }

    @SuppressLint("MissingPermission")
    override fun locationUpdates(intervalMs: Long, highAccuracy: Boolean): Flow<DataResult<LocationFix>> = callbackFlow {
        val perm = readPermission().also { _permission.value = it }
        if (perm == LocationPermission.DENIED) {
            trySend(denied())
            close()
            awaitClose { }
            return@callbackFlow
        }
        val lm = locationManager
        val interval = intervalMs.coerceAtLeast(500)
        val client = fused
        try {
            if (client != null) {
                val priority = if (highAccuracy && perm == LocationPermission.PRECISE) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
                val request = LocationRequest.Builder(priority, interval).setMinUpdateIntervalMillis(interval / 2).build()
                val callback = object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        result.locations.forEach { trySend(success(it)) }
                    }
                }
                client.requestLocationUpdates(request, mainExecutor, callback)
                awaitClose { client.removeLocationUpdates(callback) }
            } else if (lm != null) {
                val provider = bestPlatformProvider(lm, perm, preferGps = highAccuracy)
                if (provider == null) {
                    trySend(DataResult.Error(AppError.LocationUnavailable))
                    close()
                    awaitClose { }
                } else {
                    val quality = if (highAccuracy) LocationRequestCompat.QUALITY_HIGH_ACCURACY else LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY
                    val listener = LocationListenerCompat { location -> trySend(success(location)) }
                    LocationManagerCompat.requestLocationUpdates(
                        lm, provider, LocationRequestCompat.Builder(interval).setQuality(quality).build(), mainExecutor, listener,
                    )
                    awaitClose { LocationManagerCompat.removeUpdates(lm, listener) }
                }
            } else {
                trySend(DataResult.Error(AppError.Unsupported("no LocationManager")))
                close()
                awaitClose { }
            }
        } catch (s: SecurityException) {
            trySend(denied())
            close()
            awaitClose { }
        }
    }

    @SuppressLint("MissingPermission")
    private fun platformLastKnown(lm: LocationManager): Location? = lm.allProviders.mapNotNull { p ->
        runCatching { lm.getLastKnownLocation(p) }.getOrNull()
    }.maxByOrNull { it.elapsedRealtimeNanos }

    private fun bestPlatformProvider(lm: LocationManager, perm: LocationPermission, preferGps: Boolean = true): String? {
        val enabled = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        val order = buildList {
            if (perm == LocationPermission.PRECISE && preferGps) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (perm == LocationPermission.PRECISE) add(LocationManager.GPS_PROVIDER)
        }
        return order.firstOrNull { it in enabled }
    }

    @SuppressLint("MissingPermission")
    private suspend fun platformCurrent(lm: LocationManager, provider: String, timeoutMs: Long): Location? =
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(lm, provider, signal, mainExecutor) { loc -> if (cont.isActive) cont.resume(loc) }
                } catch (s: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private fun newer(a: Location?, b: Location?): Location? = when {
        a == null -> b
        b == null -> a
        else -> if (b.elapsedRealtimeNanos > a.elapsedRealtimeNanos) b else a
    }

    private fun ageMillis(l: Location): Long = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000

    private fun success(l: Location): DataResult<LocationFix> = DataResult.Success(toFix(l), provenance(l, fromCache = false))

    private fun provenance(l: Location, fromCache: Boolean) =
        DataProvenance(sourceName = l.provider ?: "location", fetchedAt = Instant.ofEpochMilli(l.time), fromCache = fromCache)

    companion object {
        private const val LAST_LOCATION_TIMEOUT_MS = 1_000L

        /** Maps an Android [Location] to [LocationFix]; pure apart from reading the object. */
        fun toFix(l: Location): LocationFix = LocationFix(
            point = GeoPoint(l.latitude.coerceIn(-90.0, 90.0), l.longitude.coerceIn(-180.0, 180.0)),
            accuracyMeters = if (l.hasAccuracy()) l.accuracy else null,
            speedMetersPerSecond = if (l.hasSpeed()) l.speed else null,
            bearingDegrees = if (l.hasBearing()) l.bearing else null,
            altitudeMeters = if (l.hasAltitude()) l.altitude else null,
            timeMillis = l.time,
            elapsedRealtimeNanos = l.elapsedRealtimeNanos,
            provider = l.provider,
        )
    }
}
