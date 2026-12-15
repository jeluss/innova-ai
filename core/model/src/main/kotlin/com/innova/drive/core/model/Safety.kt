package com.innova.drive.core.model

import kotlinx.coroutines.flow.StateFlow

/** Where the user is looking at INNOVA. */
enum class DisplayTarget { PHONE, CAR_SCREEN }

/**
 * Motion state used to gate distracting content (video, TV, browser).
 *
 * Android Auto does not expose parking brake / gear to third-party apps. Therefore
 * [PARKED] is only produced automatically when the car-reported speed is 0 for a sustained period
 * AND phone GPS (if a fresh fix exists) agrees. [STOPPED] means the car reports 0 and that hold
 * period is still running. Anything less is [UNKNOWN] or [MOVING] → blocked on the car screen.
 */
enum class MotionState { PARKED, STOPPED, MOVING, UNKNOWN }

data class SafetyState(
    val motion: MotionState,
    val carConnected: Boolean,
    /** True if the car host provides a speed signal. */
    val carSpeedAvailable: Boolean,
    val lastCarSpeedKmh: Float?,
    val lastGpsSpeedKmh: Float?,
    /** Why the state is what it is (Ayarlar › Tanılama, "video neden kilitli?"). */
    val diagnostics: SafetyDiagnostics = SafetyDiagnostics(),
) {
    /** Whether video/TV/browser may be shown on the given display. */
    fun videoAllowedOn(target: DisplayTarget): Boolean = when (target) {
        // Phone (not projected): always allowed when no car is connected. While connected, blocked when
        // moving, and also when there is no motion signal at all (no car speed, no fresh GPS), because then
        // driving could never be detected.
        DisplayTarget.PHONE -> !carConnected ||
            (motion != MotionState.MOVING && (carSpeedAvailable || lastGpsSpeedKmh != null))
        DisplayTarget.CAR_SCREEN -> carConnected && motion == MotionState.PARKED
    }
}

/** Inputs behind the current [SafetyState], for diagnostics only (never used to unlock anything). */
data class SafetyDiagnostics(
    /** Age of the last trusted car-speed sample; null when none. */
    val carSpeedSampleAgeMs: Long? = null,
    /** Age of the last fresh phone GPS fix; null when none. */
    val gpsFixAgeMs: Long? = null,
    /** Time left until PARKED while STOPPED; null otherwise. */
    val holdRemainingMs: Long? = null,
    /** Number of car speed listeners currently registered (one per car session). */
    val activeSpeedListeners: Int = 0,
    /** Short machine-readable reason when not PARKED ("car_speed_stale", "gps_disagrees", …); null when PARKED. */
    val reason: String? = null,
)

interface SafetyController {
    val state: StateFlow<SafetyState>
    fun onCarConnectionChanged(connected: Boolean)
    /** Speed from Android Auto CarHardwareManager (m/s). null = signal lost. */
    fun onCarSpeed(metersPerSecond: Float?)
    fun onCarSpeedUnavailable()

    /** A car session registered (+1) or removed (-1) its speed listener; only the last removal makes speed unavailable. */
    fun onSpeedListenerCountChanged(delta: Int) {}
}
