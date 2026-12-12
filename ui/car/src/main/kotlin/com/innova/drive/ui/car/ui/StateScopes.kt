package com.innova.drive.ui.car.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import com.innova.drive.core.model.SafetyState
import com.innova.drive.ui.car.state.VideoLockReason
import com.innova.drive.ui.car.state.videoLockReason
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The video lock reason for the current display, recomposing only when it changes. [SafetyState] also carries the
 * live car / GPS speeds, so collecting it whole would recompose the caller on every speed update while driving.
 */
@Composable
internal fun rememberVideoLock(safety: StateFlow<SafetyState>): State<VideoLockReason?> {
    val target = LocalDisplayTarget.current
    val flow = remember(safety, target) { safety.map { videoLockReason(it, target) }.distinctUntilChanged() }
    return flow.collectAsState(initial = videoLockReason(safety.value, target))
}

/**
 * Test hook: invoked with [tag] each time an instrumented scope (frame body, Home body, media hero) recomposes, so
 * tests can assert that a ticking position, clock or speed does not recompose them. Null (no-op) in production.
 */
internal val LocalRecompositionProbe = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Reports a recomposition of the enclosing scope to [LocalRecompositionProbe]; inlined into the caller's group. */
@Composable
@NonRestartableComposable
internal fun RecompositionProbe(tag: String) {
    val probe = LocalRecompositionProbe.current ?: return
    SideEffect { probe(tag) }
}
