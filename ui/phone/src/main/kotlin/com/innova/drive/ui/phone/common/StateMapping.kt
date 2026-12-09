package com.innova.drive.ui.phone.common

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.UiState

/** Maps a repository result to a UI state. Cached data after an error is shown as stale, never as fresh. */
fun <T> DataResult<T>.toUiState(): UiState<T> = when (this) {
    is DataResult.Success -> UiState.Ready(data, provenance)
    is DataResult.Error -> {
        val c = cached
        if (c != null) UiState.Ready(c, cachedProvenance, staleError = error) else UiState.Failed(error)
    }
}

/** Progress of a one-off action (connect test, import, save). */
sealed interface ActionState {
    data object Idle : ActionState
    data object Running : ActionState
    data object Done : ActionState
    data class Failed(val error: AppError) : ActionState
}

/**
 * Masked display of a stored secret: only the last 4 characters are ever shown ("•••• 1a2b").
 * Short values (≤ 8 chars) show no characters at all so most of a short secret is never revealed.
 */
fun maskSecret(value: String): String {
    val v = value.trim()
    return if (v.length <= 8) MASK else "$MASK ${v.takeLast(4)}"
}

/** Last 4 chars, or null when the value is too short to reveal any part of it. */
fun secretTail(value: String): String? {
    val v = value.trim()
    return if (v.length <= 8) null else v.takeLast(4)
}

const val MASK = "••••"

/** Runs a repository/controller call; unexpected exceptions become [AppError.Unknown]. Cancellation propagates. */
suspend fun <T> safeCall(block: suspend () -> DataResult<T>): DataResult<T> = try {
    block()
} catch (c: kotlinx.coroutines.CancellationException) {
    throw c
} catch (t: Throwable) {
    DataResult.Error(AppError.Unknown(t.javaClass.simpleName))
}

/** Same as [safeCall] for calls without a result. Returns false on failure. */
suspend fun safeRun(block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (c: kotlinx.coroutines.CancellationException) {
    throw c
} catch (_: Throwable) {
    false
}
