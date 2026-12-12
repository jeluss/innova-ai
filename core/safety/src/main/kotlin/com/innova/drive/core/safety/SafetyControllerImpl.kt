package com.innova.drive.core.safety

import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Implements the safety policy of ARCHITECTURE.md §4. No flag, build type or setting bypasses it.
 *
 * - [MotionState.PARKED] is reached automatically (no user input) only when: car connected, car speed
 *   signal available, car speed == 0 continuously for ≥ [STATIONARY_HOLD_MS], and phone GPS (if a fix
 *   younger than [GPS_FIX_MAX_AGE_MS] exists) < [GPS_PARKED_MAX_KMH]. The long hold keeps ordinary
 *   traffic stops (red lights, queues) out of PARKED.
 * - Car speed > [CAR_MOVING_KMH] or GPS speed > [GPS_MOVING_KMH] → [MotionState.MOVING] immediately; the
 *   stationary episode restarts, so a new full hold is required. Any non-zero car speed (creeping) ends the
 *   episode as well. A fresh GPS fix ≥ [GPS_PARKED_MAX_KMH] while the car claims 0 also restarts the hold:
 *   both signals must agree for the whole period.
 * - [MotionState.STOPPED] means "car speed is a trusted 0 and the hold is running" (every condition except
 *   the elapsed hold holds). Video stays locked on the car screen.
 * - Car speed unavailable or signal lost → never PARKED; the episode is cleared.
 * - A car speed sample older than [CAR_SPEED_STALE_MS] (host stopped delivering) only keeps the car
 *   "stationary" if a fresh GPS fix agrees (< [GPS_PARKED_MAX_KMH]); otherwise state drops to UNKNOWN and
 *   the stationary episode is cleared.
 * - Disconnect resets every input; zero-speed samples received while disconnected do not start the hold.
 * - GPS alone is never sufficient. Everything else is [MotionState.UNKNOWN] (blocked on the car screen).
 *
 * GPS is only observed while the car is connected (see [GpsSpeedSource]). If the source completes
 * (e.g. location permission missing), it is re-subscribed every [GPS_RESUBSCRIBE_MS] while connected,
 * so a permission granted later takes effect without reconnecting.
 */
@Singleton
class SafetyControllerImpl @Inject constructor(
    private val time: TimeSource,
    private val gpsSource: GpsSpeedSource,
    @ApplicationScope private val scope: CoroutineScope,
) : SafetyController {

    private val lock = Any()

    // ---- inputs (guarded by lock) ----
    private var carConnected = false
    private var carSpeedAvailable = false
    private var carSpeedKmh: Float? = null
    /** Time of the last car speed sample. */
    private var carSpeedAtMs: Long? = null
    /** Start of the current uninterrupted "car speed == 0" episode. */
    private var zeroSinceMs: Long? = null
    private var gpsSpeedKmh: Float? = null
    private var gpsFixAtMs: Long? = null
    private var lastMotion = MotionState.UNKNOWN

    private var gpsJob: Job? = null
    private var timerJob: Job? = null

    private val _state = MutableStateFlow(
        SafetyState(
            motion = MotionState.UNKNOWN,
            carConnected = false,
            carSpeedAvailable = false,
            lastCarSpeedKmh = null,
            lastGpsSpeedKmh = null,
        ),
    )
    override val state: StateFlow<SafetyState> = _state.asStateFlow()

    override fun onCarConnectionChanged(connected: Boolean) {
        synchronized(lock) {
            if (connected == carConnected) return
            carConnected = connected
            if (connected) {
                gpsJob?.cancel()
                gpsJob = scope.launch {
                    while (true) {
                        try {
                            gpsSource.speedFixes().collect { onGpsFix(it) }
                        } catch (e: SecurityException) {
                            // Permission revoked while collecting: GPS simply becomes "no recent fix".
                        }
                        delay(GPS_RESUBSCRIBE_MS)
                    }
                }
            } else {
                gpsJob?.cancel()
                gpsJob = null
                carSpeedAvailable = false
                carSpeedKmh = null
                carSpeedAtMs = null
                zeroSinceMs = null
                gpsSpeedKmh = null
                gpsFixAtMs = null
            }
            recomputeLocked()
        }
    }

    override fun onCarSpeed(metersPerSecond: Float?) {
        if (metersPerSecond == null || metersPerSecond.isNaN() || metersPerSecond.isInfinite()) {
            onCarSpeedUnavailable()
            return
        }
        synchronized(lock) {
            val now = time.nowMillis()
            // Raw speed may be negative while reversing; magnitude is what matters.
            val kmh = abs(metersPerSecond) * MPS_TO_KMH
            carSpeedAvailable = true
            carSpeedKmh = kmh
            carSpeedAtMs = now
            if (kmh <= ZERO_EPSILON_KMH) {
                // The stationary episode only counts from samples received while connected.
                if (zeroSinceMs == null && carConnected) zeroSinceMs = now
            } else {
                zeroSinceMs = null
            }
            recomputeLocked()
        }
    }

    override fun onCarSpeedUnavailable() {
        synchronized(lock) {
            carSpeedAvailable = false
            carSpeedKmh = null
            carSpeedAtMs = null
            zeroSinceMs = null
            recomputeLocked()
        }
    }

    private fun onGpsFix(fix: GpsSpeedFix) {
        if (fix.speedKmh.isNaN() || fix.ageMillis >= GPS_FIX_MAX_AGE_MS) return
        synchronized(lock) {
            if (!carConnected) return
            gpsSpeedKmh = abs(fix.speedKmh)
            gpsFixAtMs = time.nowMillis() - fix.ageMillis.coerceAtLeast(0L)
            recomputeLocked()
        }
    }

    /** Re-evaluates the policy; must hold [lock]. */
    private fun recomputeLocked() {
        val now = time.nowMillis()
        val gpsFresh = gpsFixAtMs?.let { now - it < GPS_FIX_MAX_AGE_MS } == true
        val freshGpsKmh = if (gpsFresh) gpsSpeedKmh else null
        val carStale = carSpeedAtMs?.let { now - it > CAR_SPEED_STALE_MS } == true
        val gpsConfirmsStill = freshGpsKmh != null && freshGpsKmh < GPS_PARKED_MAX_KMH
        // Stale "0 km/h" is only trusted while fresh GPS agrees; a stale non-zero speed still counts as moving.
        val staleZeroUntrusted = carStale && (carSpeedKmh ?: 0f) <= ZERO_EPSILON_KMH && !gpsConfirmsStill
        if (staleZeroUntrusted) zeroSinceMs = null
        val carKmh = if (carSpeedAvailable && !staleZeroUntrusted) carSpeedKmh else null

        val carMoving = carKmh != null && carKmh > CAR_MOVING_KMH
        val gpsMoving = freshGpsKmh != null && freshGpsKmh > GPS_MOVING_KMH
        // Car claims 0 but a fresh GPS fix says slow movement (between the parked and moving thresholds).
        val gpsDisagrees = freshGpsKmh != null && freshGpsKmh >= GPS_PARKED_MAX_KMH

        if (carMoving || gpsMoving || gpsDisagrees) {
            // The car may still claim 0 while GPS says we move: restart the stationary timer so the
            // two signals must agree for a full hold period again.
            if (zeroSinceMs != null) zeroSinceMs = now
        }

        val carStill = carConnected && carKmh != null && carKmh <= ZERO_EPSILON_KMH
        val zeroSince = zeroSinceMs
        val motion = when {
            !carConnected -> MotionState.UNKNOWN
            carMoving || gpsMoving -> MotionState.MOVING
            carKmh == null -> MotionState.UNKNOWN
            carKmh > ZERO_EPSILON_KMH ->
                // Creeping (0 < v ≤ 2 km/h): keep MOVING while decelerating, otherwise unknown.
                if (lastMotion == MotionState.MOVING) MotionState.MOVING else MotionState.UNKNOWN
            gpsDisagrees -> MotionState.UNKNOWN
            carStill && zeroSince != null ->
                if (now - zeroSince >= STATIONARY_HOLD_MS) MotionState.PARKED else MotionState.STOPPED
            else -> MotionState.UNKNOWN
        }
        lastMotion = motion

        _state.value = SafetyState(
            motion = motion,
            carConnected = carConnected,
            carSpeedAvailable = carSpeedAvailable,
            lastCarSpeedKmh = carKmh,
            lastGpsSpeedKmh = freshGpsKmh,
        )
        scheduleNextEvaluationLocked(now, gpsFresh)
    }

    /** Time-based transitions (hold period elapsed, GPS fix expired) need a wake-up without new input. */
    private fun scheduleNextEvaluationLocked(now: Long, gpsFresh: Boolean) {
        timerJob?.cancel()
        timerJob = null
        if (!carConnected) return
        val deadlines = buildList {
            zeroSinceMs?.let { start -> (start + STATIONARY_HOLD_MS).takeIf { it > now }?.let(::add) }
            if (gpsFresh) gpsFixAtMs?.let { add(it + GPS_FIX_MAX_AGE_MS) }
            carSpeedAtMs?.let { at -> (at + CAR_SPEED_STALE_MS + 1).takeIf { it > now }?.let(::add) }
        }
        val next = deadlines.minOrNull() ?: return
        timerJob = scope.launch {
            delay((next - now).coerceAtLeast(1L))
            synchronized(lock) { recomputeLocked() }
        }
    }

    companion object {
        /** Car speed 0 for this long (with GPS agreeing) → PARKED. Long enough to keep traffic stops out. */
        const val STATIONARY_HOLD_MS = 30_000L
        const val GPS_FIX_MAX_AGE_MS = 10_000L
        /** No car speed sample for this long → the last value is no longer trusted on its own. */
        const val CAR_SPEED_STALE_MS = 15_000L
        const val GPS_RESUBSCRIBE_MS = 15_000L
        const val GPS_PARKED_MAX_KMH = 3f
        const val CAR_MOVING_KMH = 2f
        const val GPS_MOVING_KMH = 8f
        /** Car speed at or below this is treated as exactly 0 (float noise from the host). */
        const val ZERO_EPSILON_KMH = 0.1f
        private const val MPS_TO_KMH = 3.6f
    }
}
