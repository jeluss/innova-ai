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
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel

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
    // Android Auto recreates the surface (and with it this composition) when the window size changes, e.g. entering or
    // leaving split screen. The UI state (section, tab, search, playing stream, navigation) lives in a retained session
    // so the screen comes back exactly as it was instead of restarting.
    val retained = remember(context) { CarUiRetainer.acquire(context) }
    DisposableEffect(retained) { onDispose { CarUiRetainer.release(retained) } }
    val deps = retained.holders.deps
    val playback = retained.playback
    val clock = remember { minuteTicker() }
    CarApp(
        deps = deps,
        playback = playback,
        clock = clock,
        holders = retained.holders,
        nav = retained.nav,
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

/**
 * Car UI state that outlives one composition: kept while a car screen shows it and for [GRACE_MS] after the last one
 * went away (surface recreated for split screen, "Menü" screens), then released (media controller disconnected, state
 * holders' work cancelled).
 */
internal object CarUiRetainer {
    const val GRACE_MS = 60_000L

    class Retained(val scope: kotlinx.coroutines.CoroutineScope, val holders: CarStateHolders, val nav: CarNavState, val playback: MediaControllerPlayback) {
        var users = 0
        var pendingRelease: kotlinx.coroutines.Job? = null
    }

    private var current: Retained? = null
    private val main = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    @androidx.annotation.MainThread
    fun acquire(context: android.content.Context): Retained {
        val r = current ?: run {
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
            val deps = CarUiDeps.from(
                EntryPointAccessors.fromApplication(context.applicationContext, CarUiEntryPoint::class.java),
                bookmarks = SharedPrefsBookmarkStore(context.applicationContext),
            )
            Retained(scope, CarStateHolders(scope, deps), CarNavState(), MediaControllerPlayback(context.applicationContext, scope)).also { current = it }
        }
        r.pendingRelease?.cancel()
        r.pendingRelease = null
        r.users++
        return r
    }

    @androidx.annotation.MainThread
    fun release(r: Retained) {
        r.users = (r.users - 1).coerceAtLeast(0)
        if (r.users > 0) return
        r.pendingRelease?.cancel()
        r.pendingRelease = main.launch {
            delay(GRACE_MS)
            if (r.users == 0 && current === r) {
                current = null
                r.playback.release()
                r.scope.cancel()
            }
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
