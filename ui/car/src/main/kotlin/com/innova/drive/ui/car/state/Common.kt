package com.innova.drive.ui.car.state

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.UiState

/** Maps a repository result to UI state; cached data on error is shown as stale. */
fun <T> DataResult<T>.toUiState(): UiState<T> = when (this) {
    is DataResult.Success -> UiState.Ready(data, provenance)
    is DataResult.Error -> {
        val c = cached
        if (c != null) UiState.Ready(c, cachedProvenance, staleError = error) else UiState.Failed(error)
    }
}

/** Data of a ready state (fresh or stale), else null. */
fun <T> UiState<T>.readyData(): T? = (this as? UiState.Ready<T>)?.data

/** Why video/TV/browser is locked on the given display. */
enum class VideoLockReason {
    /** Car screen but no car connection reported. */
    NOT_CONNECTED,

    /** Head unit gives no speed signal → video never allowed on the car screen. */
    NO_SPEED_SIGNAL,

    /** Vehicle is moving. */
    MOVING,

    /** Stationary but the user has not confirmed being parked. */
    NEEDS_CONFIRMATION,

    /** Signals not yet conclusive (e.g. waiting for 5 s of zero speed). */
    VERIFYING,
    ;

    /** Whether "Araç park halinde" may be offered (confirmParked() still validates the signals). */
    val canConfirm: Boolean get() = this == NEEDS_CONFIRMATION || this == VERIFYING
}

/** Null when video may be shown on [target]; otherwise the reason it is locked. Pure, no debug bypass. */
fun videoLockReason(state: SafetyState, target: DisplayTarget): VideoLockReason? {
    if (state.videoAllowedOn(target)) return null
    if (target == DisplayTarget.PHONE) return VideoLockReason.MOVING
    return when {
        !state.carConnected -> VideoLockReason.NOT_CONNECTED
        !state.carSpeedAvailable -> VideoLockReason.NO_SPEED_SIGNAL
        state.motion == MotionState.MOVING -> VideoLockReason.MOVING
        state.motion == MotionState.STOPPED_UNCONFIRMED -> VideoLockReason.NEEDS_CONFIRMATION
        else -> VideoLockReason.VERIFYING
    }
}

/** Typed location failure used by all location-based holders. */
internal val NoLocation: UiState<Nothing> = UiState.Failed(AppError.LocationUnavailable)
