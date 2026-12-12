package com.innova.drive.ui.car.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.innova.drive.core.model.ExternalPlayback
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/*
 * Recomposition scoping for playback. The session publishes its position twice a second; only the progress line and
 * the seek bar need it. Everything else (hero, mini player, frame) collects the position-free view below, and the
 * progress line reads the position in its draw pass through a lambda, so a tick redraws 3 dp of pixels instead of
 * recomposing the screen.
 */

/** The session state without the ticking position: changes on track, play/pause, buffering and errors only. */
@Composable
internal fun CarPlayback.rememberPlaybackMeta(): State<PlaybackUiState> {
    val flow = remember(this) { state.map { it.copy(positionMs = 0) }.distinctUntilChanged() }
    return flow.collectAsState(initial = state.value.copy(positionMs = 0))
}

/** Whether the session has an item; for the frame (mini player visibility). */
@Composable
internal fun CarPlayback.rememberHasMedia(): State<Boolean> {
    val flow = remember(this) { state.map { it.hasMedia }.distinctUntilChanged() }
    return flow.collectAsState(initial = state.value.hasMedia)
}

/**
 * 0..1 progress of our own session, read lazily: call the returned lambda only from a draw (or layout) block. The
 * caller does not recompose when the position ticks.
 */
@Composable
internal fun CarPlayback.rememberProgressReader(): () -> Float {
    val full = state.collectAsState()
    return remember(full) {
        {
            val s = full.value
            if (s.durationMs > 0) (s.positionMs.toFloat() / s.durationMs).coerceIn(0f, 1f) else 0f
        }
    }
}

/**
 * Another app's session only reports position snapshots. This advances the snapshot locally once a second while
 * playing, in a state that only the returned reader touches (draw pass), so the hero is not recomposed per tick.
 * Null when the session has no known duration / position.
 */
@Composable
internal fun rememberSessionProgressReader(p: ExternalPlayback): (() -> Float)? {
    val duration = p.durationMs
    val start = p.positionMs
    val position = remember(p) { mutableLongStateOf(start ?: 0L) }
    LaunchedEffect(p) {
        while (p.isPlaying && start != null && (duration == null || position.longValue < duration)) {
            delay(1_000)
            position.longValue = if (duration != null) (position.longValue + 1_000).coerceAtMost(duration) else position.longValue + 1_000
        }
    }
    if (duration == null || duration <= 0 || start == null) return null
    val latestDuration by rememberUpdatedState(duration)
    return remember(position) { { (position.longValue.toFloat() / latestDuration).coerceIn(0f, 1f) } }
}

/** Locally advanced position of another app's session (for a seek bar with times; recomposes its caller per second). */
@Composable
internal fun rememberSessionPosition(p: ExternalPlayback): Long {
    val duration = p.durationMs
    var position by remember(p) { mutableLongStateOf(p.positionMs ?: 0L) }
    LaunchedEffect(p) {
        while (p.isPlaying && p.positionMs != null && (duration == null || position < duration)) {
            delay(1_000)
            position = if (duration != null) (position + 1_000).coerceAtMost(duration) else position + 1_000
        }
    }
    return position
}
