package com.innova.drive.core.model

import kotlinx.coroutines.flow.StateFlow

/** Where the user is looking at INNOVA. */
enum class DisplayTarget { PHONE, CAR_SCREEN }

/**
 * Motion state used to gate distracting content (video, TV, browser).
 *
 * Android Auto does not expose parking brake / gear to third-party apps. Therefore
 * [PARKED] is only produced when the car-reported speed is 0 for a sustained period AND
 * phone GPS agrees AND the user confirmed being parked. Anything less is [UNKNOWN] → blocked.
 */
enum class MotionState { PARKED, STOPPED_UNCONFIRMED, MOVING, UNKNOWN }

data class SafetyState(
    val motion: MotionState,
    val carConnected: Boolean,
    /** True if the car host provides a speed signal. */
    val carSpeedAvailable: Boolean,
    val lastCarSpeedKmh: Float?,
    val lastGpsSpeedKmh: Float?,
    /** User tapped "Park ettim" while stationary; cleared automatically on any movement. */
    val userConfirmedParked: Boolean,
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

interface SafetyController {
    val state: StateFlow<SafetyState>
    fun onCarConnectionChanged(connected: Boolean)
    /** Speed from Android Auto CarHardwareManager (m/s). null = signal lost. */
    fun onCarSpeed(metersPerSecond: Float?)
    fun onCarSpeedUnavailable()
    /** Called when user taps "Araç park halinde". Ignored unless stationary signals agree. */
    fun confirmParked(): Boolean
}
