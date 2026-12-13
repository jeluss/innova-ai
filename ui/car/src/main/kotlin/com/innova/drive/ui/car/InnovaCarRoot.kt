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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.MediaControllerPlayback
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.SharedPrefsBookmarkStore
import com.innova.drive.ui.car.ui.CarFrame
import com.innova.drive.ui.car.ui.LocalLowDataMode
import dagger.hilt.android.EntryPointAccessors
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Root of the INNOVA car-screen UI (800×480 … 1920×720 ultra-wide and ~4:3 panels, 120–320 dpi; touch, rotary,
 * D-pad and touchpad input).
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
    /**
     * Head unit day/night (`CarContext.isDarkMode`) when the host knows it. With ThemeMode.AUTO the car UI follows it;
     * null keeps the previous behaviour (dark on the car screen, system setting in the phone preview).
     */
    carDarkMode: Boolean? = null,
    /** False when the host already shows a clock (Android Auto's status area): ours is not drawn. */
    showStatusClock: Boolean = true,
    /**
     * Box at the top-end corner of the content area (inside [visibleInsets]) that host chrome covers, e.g. Android
     * Auto's "Menü" pill (CN7 ≈ 228×76 dp). Kept free of controls and essential text: the status row ends before it;
     * screens without a status row (immersive TV / YouTube) start below it.
     */
    topEndReserved: DpSize = DpSize.Zero,
) {
    val context = LocalContext.current
    val deps = remember(context) {
        CarUiDeps.from(
            EntryPointAccessors.fromApplication(context.applicationContext, CarUiEntryPoint::class.java),
            bookmarks = SharedPrefsBookmarkStore(context),
        )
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
        carDarkMode = carDarkMode,
        showStatusClock = showStatusClock,
        topEndReserved = topEndReserved,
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
    carDarkMode: Boolean? = null,
    showStatusClock: Boolean = true,
    topEndReserved: DpSize = DpSize.Zero,
) {
    val scope = rememberCoroutineScope()
    val h = holders ?: remember(deps) { CarStateHolders(scope, deps) }
    val n = nav ?: remember { CarNavState() }
    val settings by h.settings.collectAsState()
    InnovaTheme(
        themeMode = settings.themeMode,
        accent = settings.accentColor,
        surface = InnovaSurface.CAR,
        // AUTO follows the head unit's day/night when the host reports it; otherwise the car screen stays dark
        // (most head units and Android Auto itself are dark) and the phone preview follows the system.
        carNightMode = carDarkMode ?: if (displayTarget == DisplayTarget.CAR_SCREEN) true else null,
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
                showStatusClock = showStatusClock,
                topEndReserved = topEndReserved,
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
