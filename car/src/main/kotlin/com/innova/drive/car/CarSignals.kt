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
    private val listener = OnCarDataAvailableListener<Speed> { speed -> safety.onCarSpeed(speedMetersPerSecond(speed)) }

    fun start() {
        if (carContext.safeApiLevel() < MIN_HARDWARE_API) {
            safety.onCarSpeedUnavailable()
            return
        }
        if (ContextCompat.checkSelfPermission(carContext, CAR_SPEED_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            // CAR_SPEED may be a runtime permission; without it PARKED (and car-screen video) is unreachable.
            // The host shows the request on the phone. Until granted, speed stays "unavailable".
            safety.onCarSpeedUnavailable()
            try {
                carContext.requestPermissions(listOf(CAR_SPEED_PERMISSION)) { granted, _ ->
                    if (CAR_SPEED_PERMISSION in granted) registerListener()
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "could not request CAR_SPEED", e)
            }
            return
        }
        registerListener()
    }

    private fun registerListener() {
        if (carInfoListenerRegistered) return
        try {
            val hardware = carContext.getCarService(CarHardwareManager::class.java)
            hardware.carInfo.addSpeedListener(ContextCompat.getMainExecutor(carContext), listener)
            carInfoListenerRegistered = true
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

    fun stop() {
        if (carInfoListenerRegistered) {
            try {
                carContext.getCarService(CarHardwareManager::class.java).carInfo.removeSpeedListener(listener)
            } catch (e: RuntimeException) {
                Log.w(TAG, "removeSpeedListener failed", e)
            }
            carInfoListenerRegistered = false
        }
        // Without an active listener we no longer know the speed.
        safety.onCarSpeedUnavailable()
    }

    private fun unavailable(reason: String, e: Exception) {
        Log.w(TAG, "car speed unavailable: $reason", e)
        safety.onCarSpeedUnavailable()
    }

    companion object {
        private const val TAG = "CarSpeedBridge"
        const val CAR_SPEED_PERMISSION = "com.google.android.gms.permission.CAR_SPEED"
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
