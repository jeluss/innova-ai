package com.innova.drive.car

import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.HostException
import androidx.car.app.connection.CarConnection
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.Speed
import androidx.core.content.ContextCompat
import com.innova.drive.car.screens.safeApiLevel
import androidx.lifecycle.Observer
import com.innova.drive.core.model.SafetyController
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Feeds `CarConnection` (projection / native / not connected) into the [SafetyController] for the
 * whole process lifetime. Idempotent [start]; call from the main thread (car sessions do; the app
 * may also call it at startup so the media-only case is covered).
 */
@Singleton
class CarConnectionMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val safety: SafetyController,
) {
    private var started = false
    private val observer = Observer<Int> { type ->
        safety.onCarConnectionChanged(type != null && type != CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
    }

    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "CarConnectionMonitor.start() must run on the main thread" }
        if (started) return
        started = true
        try {
            CarConnection(context).type.observeForever(observer)
        } catch (e: RuntimeException) {
            // Car connection provider unavailable on this device: never claim "connected".
            Log.w(TAG, "CarConnection unavailable", e)
            safety.onCarConnectionChanged(false)
        }
    }

    private companion object { const val TAG = "CarConnectionMonitor" }
}

/**
 * Per-session car speed feed: `CarHardwareManager.carInfo.addSpeedListener` → [SafetyController].
 * Every car-hardware call is guarded; anything unavailable is reported as "speed unavailable",
 * which keeps the car screen out of PARKED (ARCHITECTURE §4).
 */
class CarSpeedBridge(
    private val carContext: CarContext,
    private val safety: SafetyController,
) {
    private var carInfoListenerRegistered = false
    private var stopped = false
    private val listener = OnCarDataAvailableListener<Speed> { speed ->
        if (!stopped) safety.onCarSpeed(speedMetersPerSecond(speed))
    }

    fun start() {
        stopped = false
        if (carContext.safeApiLevel() < MIN_HARDWARE_API) {
            safety.onCarSpeedUnavailable()
            return
        }
        val permission = speedPermission(isAutomotive(carContext))
        if (ContextCompat.checkSelfPermission(carContext, permission) != PackageManager.PERMISSION_GRANTED) {
            // CAR_SPEED is a runtime permission; without it PARKED (and car-screen video) is unreachable, which is safe.
            // The host shows the request (on the phone for Android Auto). Asked at most once per process so a user who
            // declined is not asked again on every reconnect; the phone app can ask again from its settings.
            safety.onCarSpeedUnavailable()
            if (!PermissionRequests.shouldAsk(permission)) return
            try {
                carContext.requestPermissions(listOf(permission)) { granted, _ ->
                    if (!stopped && permission in granted) registerListener()
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "could not request CAR_SPEED", e)
            }
            return
        }
        registerListener()
    }

    private fun registerListener() {
        if (carInfoListenerRegistered || stopped) return
        try {
            val hardware = carContext.getCarService(CarHardwareManager::class.java)
            hardware.carInfo.addSpeedListener(ContextCompat.getMainExecutor(carContext), listener)
            carInfoListenerRegistered = true
            ActiveBridges.added()
            safety.onSpeedListenerCountChanged(+1)
        } catch (e: SecurityException) {
            unavailable("CAR_SPEED permission denied", e)
        } catch (e: HostException) {
            unavailable("host rejected speed listener", e)
        } catch (e: IllegalStateException) {
            unavailable("car hardware not available", e)
        } catch (e: IllegalArgumentException) {
            unavailable("car hardware manager missing", e)
        }
    }

    /**
     * Re-registers the listener (e.g. after `CarConnection` reported a reconnect): hosts deliver the current speed right
     * after registration, while many only report changes afterwards — a parked car would otherwise never send a sample.
     */
    fun refresh() {
        if (stopped || !carInfoListenerRegistered) return
        removeListener()
        registerListener()
    }

    private fun removeListener() {
        if (!carInfoListenerRegistered) return
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo.removeSpeedListener(listener)
        } catch (e: RuntimeException) {
            Log.w(TAG, "removeSpeedListener failed", e)
        }
        carInfoListenerRegistered = false
        ActiveBridges.removed()
        safety.onSpeedListenerCountChanged(-1)
    }

    fun stop() {
        if (stopped) return
        stopped = true
        val hadListener = carInfoListenerRegistered
        removeListener()
        // Without any active listener we no longer know the speed. A session that is replaced (its onDestroy can run
        // after the new session already registered) must not wipe the new session's speed signal.
        if (!hadListener || ActiveBridges.count() == 0) safety.onCarSpeedUnavailable()
    }

    private fun unavailable(reason: String, e: Exception) {
        Log.w(TAG, "car speed unavailable: $reason", e)
        safety.onCarSpeedUnavailable()
    }

    companion object {
        private const val TAG = "CarSpeedBridge"
        /** Android Auto (projection) permission for `CarInfo.addSpeedListener`. */
        const val CAR_SPEED_PERMISSION = "com.google.android.gms.permission.CAR_SPEED"
        /** Android Automotive OS permission for the same API (developer.android.com/training/cars/apps/library/car-hardware-api). */
        const val AAOS_CAR_SPEED_PERMISSION = "android.car.permission.CAR_SPEED"

        fun speedPermission(automotive: Boolean): String = if (automotive) AAOS_CAR_SPEED_PERMISSION else CAR_SPEED_PERMISSION

        fun isAutomotive(context: Context): Boolean =
            runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) }.getOrDefault(false)
        /** CarHardwareManager requires Car API level 3. */
        const val MIN_HARDWARE_API = 3

        /** Raw speed preferred, display speed as fallback; null when the car does not deliver it. */
        fun speedMetersPerSecond(speed: Speed): Float? {
            speed.rawSpeedMetersPerSecond.successValue()?.let { return it }
            return speed.displaySpeedMetersPerSecond.successValue()
        }

        private fun CarValue<Float>.successValue(): Float? =
            if (status == CarValue.STATUS_SUCCESS) value?.takeIf { !it.isNaN() } else null
    }
}

/** Car speed listeners registered across all car sessions of this process. */
internal object ActiveBridges {
    private val n = java.util.concurrent.atomic.AtomicInteger(0)
    fun added() = n.incrementAndGet()
    fun removed() = n.updateAndGet { (it - 1).coerceAtLeast(0) }
    fun count() = n.get()
    fun resetForTest() = n.set(0)
}

/** Remembers which permissions the car session already asked for in this process. */
internal object PermissionRequests {
    private val asked = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** True the first time per process for [permission]. */
    fun shouldAsk(permission: String): Boolean = asked.add(permission)

    fun resetForTest() = asked.clear()
}
