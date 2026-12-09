package com.innova.drive.ui.car

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.MediaControllerPlayback
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.ui.CarFrame
import com.innova.drive.ui.car.ui.LocalLowDataMode
import dagger.hilt.android.EntryPointAccessors
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Root of the INNOVA car-screen UI (landscape, 800×480 … 1280×720).
 *
 * Hosted by `:car` in a `Presentation` on the Android Auto surface (pass `SurfaceCallback.onVisibleAreaChanged`
 * as [visibleInsets]) and by the phone app's car preview. Dependencies come from [CarUiEntryPoint]; no
 * `hiltViewModel()` is used. To route "navigate" to the car's navigation app, wrap this call in
 * `CompositionLocalProvider(LocalCarNavigator provides ...)`.
 */
@Composable
fun InnovaCarRoot(
    modifier: Modifier = Modifier,
    visibleInsets: PaddingValues = PaddingValues(0.dp),
    displayTarget: DisplayTarget = DisplayTarget.CAR_SCREEN,
    onRequestExit: () -> Unit = {},
) {
    val context = LocalContext.current
    val deps = remember(context) {
        CarUiDeps.from(EntryPointAccessors.fromApplication(context.applicationContext, CarUiEntryPoint::class.java))
    }
    val scope = rememberCoroutineScope()
    val playback = remember(context) { MediaControllerPlayback(context, scope) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    val clock = remember { minuteTicker() }
    CarApp(
        deps = deps,
        playback = playback,
        clock = clock,
        modifier = modifier,
        visibleInsets = visibleInsets,
        displayTarget = displayTarget,
        onRequestExit = onRequestExit,
    )
}

/**
 * Testable car app: everything [InnovaCarRoot] does except resolving Hilt / Media3.
 * [holders] and [nav] can be injected by tests.
 */
@Composable
internal fun CarApp(
    deps: CarUiDeps,
    playback: CarPlayback,
    clock: Flow<Instant>,
    modifier: Modifier = Modifier,
    visibleInsets: PaddingValues = PaddingValues(0.dp),
    displayTarget: DisplayTarget = DisplayTarget.CAR_SCREEN,
    onRequestExit: () -> Unit = {},
    holders: CarStateHolders? = null,
    nav: CarNavState? = null,
) {
    val scope = rememberCoroutineScope()
    val h = holders ?: remember(deps) { CarStateHolders(scope, deps) }
    val n = nav ?: remember { CarNavState() }
    val settings by h.settings.collectAsState()
    InnovaTheme(
        themeMode = settings.themeMode,
        surface = InnovaSurface.CAR,
        // Head units run the car UI dark unless the user explicitly picks the light theme.
        carNightMode = if (displayTarget == DisplayTarget.CAR_SCREEN) true else null,
        reduceMotion = settings.reduceAnimations,
    ) {
        CompositionLocalProvider(LocalLowDataMode provides settings.lowDataMode) {
            CarFrame(
                holders = h,
                nav = n,
                playback = playback,
                clock = clock,
                displayTarget = displayTarget,
                visibleInsets = visibleInsets,
                onRequestExit = onRequestExit,
                modifier = modifier,
            )
        }
    }
}

/** Emits now, then at every minute boundary. */
private fun minuteTicker(): Flow<Instant> = flow {
    while (true) {
        val now = Instant.now()
        emit(now)
        delay(60_000L - (now.toEpochMilli() % 60_000L) + 50L)
    }
}
