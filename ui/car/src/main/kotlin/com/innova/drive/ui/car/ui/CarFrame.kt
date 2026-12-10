package com.innova.drive.ui.car.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.design.components.InnovaStatusBar
import com.innova.drive.core.design.components.NavRail
import com.innova.drive.core.design.components.NavRailEntry
import com.innova.drive.core.design.components.StatusConnectivity
import com.innova.drive.core.design.components.navRailCapacity
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.rememberCarNavigator
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.MediaTab
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/**
 * Size class of the content area (right of the rail, below the status bar). Head units range from 800×480 to
 * 1920×720 ultra-wide and ~4:3 portrait-ish panels, at 120–320 dpi; screens pick a layout from these flags
 * instead of testing pixel sizes.
 */
@Immutable
internal data class CarLayout(val width: Dp, val height: Dp) {
    /** 800×480-class head unit (or a high-dpi panel with few dp). */
    val compact: Boolean get() = width < 900.dp
    /** Very little height (e.g. 1280×720 px at 320 dpi = 640×360 dp, or large insets). */
    val short: Boolean get() = height < 400.dp
    /** Room for board-sized artwork and two rows of cards. */
    val tall: Boolean get() = height >= 600.dp
    private val aspect: Float get() = if (height.value <= 0f) 1f else width.value / height.value
    /** 1920×720-class ultra-wide panels: three columns instead of stretched cards. */
    val ultraWide: Boolean get() = aspect >= 2.2f
    /** ~4:3 panels (1440×1080 class): stack vertically instead of side by side. */
    val portraitish: Boolean get() = aspect < 1.45f
}

internal val LocalCarLayout = staticCompositionLocalOf { CarLayout(728.dp, 432.dp) }

/** Shows a transient message pill at the bottom of the frame. */
internal val LocalCarToast = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Back handling of the full-screen YouTube page, provided by the frame. */
internal val LocalKioskBack = staticCompositionLocalOf { KioskBack() }

/** Display target for video gating. */
internal val LocalDisplayTarget = staticCompositionLocalOf { DisplayTarget.CAR_SCREEN }

/** Standard outer padding of screen content: generous sides, content starts right under the status bar. */
internal val ScreenPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)

/** Gap between content groups (spacing groups content; no outlines). */
internal val GroupGap = 24.dp

/** Back action of the full-screen YouTube page (page history first, then close). Set by the kiosk while shown. */
@androidx.compose.runtime.Stable
internal class KioskBack {
    var canGoBack by mutableStateOf(false)
    var goBack: () -> Unit = {}
}

/** Insets in dp (left/top/right/bottom, absolute). */
@Immutable
internal data class FrameInsets(val left: Dp, val top: Dp, val right: Dp, val bottom: Dp)

/**
 * Applies the host's visible-area insets but never lets them eat more than 40 % of either axis: a misreported or
 * transient visible area (some hosts briefly report a tiny area) must not collapse the UI into nothing.
 * Negative values are treated as 0. Pure, unit tested.
 */
internal fun clampInsets(insets: FrameInsets, width: Dp, height: Dp): FrameInsets {
    fun axis(a: Dp, b: Dp, total: Dp): Pair<Dp, Dp> {
        val x = a.coerceAtLeast(0.dp)
        val y = b.coerceAtLeast(0.dp)
        val sum = x + y
        val max = total * 0.4f
        if (sum <= max || sum.value <= 0f) return x to y
        val k = max / sum
        return x * k to y * k
    }
    val (l, r) = axis(insets.left, insets.right, width)
    val (t, b) = axis(insets.top, insets.bottom, height)
    return FrameInsets(l, t, r, b)
}

/** Navigate action that reports failure through the frame toast. */
@Composable
internal fun rememberNavigateAction(): (NavigationTarget) -> Unit {
    val navigator = rememberCarNavigator()
    val toast = LocalCarToast.current
    val failed = stringResource(R.string.car_nav_failed)
    return remember(navigator, toast, failed) { { target -> if (!navigator.navigate(target)) toast(failed) } }
}

@Composable
internal fun sectionIcon(section: CarSection) = when (section) {
    CarSection.HOME -> InnovaIcons.Home
    CarSection.MEDIA -> InnovaIcons.Media
    CarSection.FUEL -> InnovaIcons.Fuel
    CarSection.TRIP -> InnovaIcons.Trip
    CarSection.WEATHER -> InnovaIcons.Weather
    CarSection.PLACES -> InnovaIcons.Places
    CarSection.PHARMACY -> InnovaIcons.Pharmacy
    CarSection.EARTHQUAKE -> InnovaIcons.Earthquake
    CarSection.SETTINGS -> InnovaIcons.Settings
    CarSection.TRAFFIC -> InnovaIcons.Traffic
}

@Composable
internal fun sectionLabel(section: CarSection): String = stringResource(
    when (section) {
        CarSection.HOME -> R.string.car_nav_home
        CarSection.MEDIA -> R.string.car_nav_media
        CarSection.FUEL -> R.string.car_nav_fuel
        CarSection.TRIP -> R.string.car_nav_trip
        CarSection.WEATHER -> R.string.car_nav_weather
        CarSection.PLACES -> R.string.car_nav_places
        CarSection.PHARMACY -> R.string.car_nav_pharmacy
        CarSection.EARTHQUAKE -> R.string.car_nav_earthquake
        CarSection.SETTINGS -> R.string.car_nav_settings
        CarSection.TRAFFIC -> R.string.car_nav_traffic
    },
)

@Composable
internal fun CarFrame(
    holders: CarStateHolders,
    nav: CarNavState,
    playback: CarPlayback,
    clock: Flow<Instant>,
    displayTarget: DisplayTarget,
    visibleInsets: PaddingValues,
    onRequestExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val motion = InnovaTheme.motion
    val safety by holders.safety.collectAsState()
    val network by holders.deps.network.collectAsState()
    val now by clock.collectAsState(initial = null)
    val weather by holders.weather.weather.collectAsState()
    val playbackState by playback.state.collectAsState()
    val zone = LocalCarZone.current
    var toast by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val railFocus = remember { FocusRequester() }
    var frameHasFocus by remember { mutableStateOf(false) }
    // Rotary / D-pad users must never be left without a focused control when a screen is swapped out from under
    // the focus (e.g. leaving Now Playing): focus returns to the selected rail item. Touch mode is left alone.
    var focusDropped by remember { mutableStateOf(0) }
    val hostView = androidx.compose.ui.platform.LocalView.current
    var consumeBackUp by remember { mutableStateOf(false) }

    val placesCategory by holders.places.category.collectAsState()
    val localFolder by holders.local.folder.collectAsState()
    val localVideo by holders.local.playingVideo.collectAsState()
    val ytSelected by holders.youtube.selected.collectAsState()
    val spotifyStack by holders.spotify.browseStack.collectAsState()

    val kioskBack = remember { KioskBack() }

    // One level up inside the current section; null at a section root. Immersive states are left first.
    val subBack: (() -> Unit)? = when (nav.section) {
        CarSection.HOME -> if (nav.allAppsOpen) { { nav.allAppsOpen = false } } else null
        CarSection.MEDIA -> when {
            nav.youtubeKiosk -> { { if (kioskBack.canGoBack) kioskBack.goBack() else nav.youtubeKiosk = false } }
            nav.tvFullscreen && nav.mediaTab == MediaTab.TV -> { { nav.tvFullscreen = false } }
            nav.nowPlayingOpen -> { { nav.nowPlayingOpen = false } }
            nav.mediaTab == MediaTab.YOUTUBE && ytSelected != null -> { { holders.youtube.closePlayer() } }
            nav.mediaTab == MediaTab.LOCAL && (localFolder != null || localVideo != null) -> { { holders.local.back() } }
            nav.mediaTab == MediaTab.SPOTIFY && spotifyStack.isNotEmpty() -> { { holders.spotify.back() } }
            else -> null
        }
        CarSection.PLACES -> if (placesCategory != null) { { holders.places.back() } } else null
        else -> null
    }

    CompositionLocalProvider(
        LocalCarToast provides { msg: String -> toast = msg },
        LocalDisplayTarget provides displayTarget,
        LocalCarNow provides now,
        LocalKioskBack provides kioskBack,
    ) {
        BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
            val dir = LocalLayoutDirection.current
            val raw = FrameInsets(
                left = visibleInsets.calculateLeft(dir),
                top = visibleInsets.calculateTopPadding(),
                right = visibleInsets.calculateRight(dir),
                bottom = visibleInsets.calculateBottomPadding(),
            )
            val safe = clampInsets(raw, maxWidth, maxHeight)
            val frameHeight = maxHeight - safe.top - safe.bottom
            val capacity = navRailCapacity(frameHeight, InnovaTheme.sizes.minTouch)
            val railSections = CarSection.railFor(capacity)
            val inRail = nav.section in railSections
            // Sections that left the rail (short screens) get a back arrow to Home.
            val back: (() -> Unit)? = subBack ?: if (!inRail) { { nav.open(CarSection.HOME) } } else null

            // Touch screens have no focused control, so the host's back reaches us through the dispatcher.
            BackHandler(enabled = back != null || nav.section != CarSection.HOME) {
                (back ?: { nav.open(CarSection.HOME) }).invoke()
            }

            fun popToRoot(section: CarSection) {
                when (section) {
                    CarSection.MEDIA -> {
                        nav.nowPlayingOpen = false
                    }
                    CarSection.HOME -> nav.allAppsOpen = false
                    CarSection.PLACES -> holders.places.back()
                    else -> Unit
                }
            }

            fun onKey(e: KeyEvent): Boolean {
                val down = e.type == KeyEventType.KeyDown
                return when (e.key) {
                    Key.Back, Key.Escape -> {
                        if (down) {
                            val action = back ?: if (nav.section != CarSection.HOME) { { nav.open(CarSection.HOME) } } else null
                            if (action != null) {
                                action()
                                consumeBackUp = true
                                true
                            } else {
                                false
                            }
                        } else {
                            // Consume the matching key-up, otherwise a hosting Presentation would treat it as "dismiss".
                            val consumed = consumeBackUp
                            consumeBackUp = false
                            consumed
                        }
                    }
                    Key.NavigateNext -> { if (down) focusManager.moveFocus(FocusDirection.Next); true }
                    Key.NavigatePrevious -> { if (down) focusManager.moveFocus(FocusDirection.Previous); true }
                    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Tab -> {
                        // First D-pad / rotary nudge with nothing focused: start at the selected rail item.
                        if (down && !frameHasFocus) {
                            val ok = runCatching { railFocus.requestFocus() }.isSuccess
                            if (!ok) focusManager.moveFocus(FocusDirection.Enter)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }

            LaunchedEffect(focusDropped) {
                if (focusDropped > 0) {
                    androidx.compose.runtime.withFrameNanos { }
                    if (!frameHasFocus && !hostView.isInTouchMode) {
                        val ok = runCatching { railFocus.requestFocus() }.isSuccess
                        if (!ok) focusManager.moveFocus(FocusDirection.Enter)
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = safe.left, top = safe.top, end = safe.right, bottom = safe.bottom)
                    .onFocusChanged {
                        if (frameHasFocus && !it.hasFocus) focusDropped++
                        frameHasFocus = it.hasFocus
                    }
                    .onPreviewKeyEvent(::onKey)
                    // Rotary controllers (knobs): rotate = move focus to the next / previous control.
                    .onRotaryScrollEvent { e ->
                        focusManager.moveFocus(if (e.verticalScrollPixels > 0f) FocusDirection.Next else FocusDirection.Previous)
                        true
                    },
            ) {
                // Immersive (YouTube full screen, TV full screen): no rail, no status bar, no mini player. The content
                // keeps its place in the tree, so a playing TV stream is not restarted when toggling full screen.
                val immersive = nav.immersive
                if (!immersive) {
                    NavRail(
                        entries = railSections.map { NavRailEntry(it, sectionIcon(it), sectionLabel(it)) },
                        selected = nav.section.takeIf { inRail },
                        onSelect = { s -> if (s == nav.section) popToRoot(s) else nav.open(s) },
                        selectedFocusRequester = railFocus,
                        modifier = Modifier.testTag("car_rail"),
                    )
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val title: String? = when (nav.section) {
                        CarSection.HOME -> if (nav.allAppsOpen) stringResource(R.string.car_all_apps_title) else null
                        CarSection.MEDIA -> if (nav.nowPlayingOpen) stringResource(R.string.car_now_playing_title) else sectionLabel(CarSection.MEDIA)
                        CarSection.PLACES -> placesCategory?.let { placeCategoryLabel(it) } ?: sectionLabel(CarSection.PLACES)
                        else -> sectionLabel(nav.section)
                    }
                    if (!immersive) {
                        InnovaStatusBar(
                            clock = now?.let { formatClock(it, zone) } ?: "",
                            title = title,
                            showWordmark = nav.section == CarSection.HOME && !nav.allAppsOpen,
                            onBack = back,
                            parked = safety.motion == MotionState.PARKED,
                            connectivity = network.toConnectivity(),
                            // Home and Weather show the temperature large; never twice on one screen.
                            temperatureC = (weather as? UiState.Ready)?.data?.current?.temperatureC?.roundToInt()
                                ?.takeIf { nav.section != CarSection.HOME && nav.section != CarSection.WEATHER },
                        )
                    }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        CompositionLocalProvider(LocalCarLayout provides CarLayout(maxWidth, maxHeight)) {
                            if (motion.enabled) {
                                AnimatedContent(
                                    targetState = nav.section,
                                    transitionSpec = {
                                        (fadeIn(tween(motion.medium)) + slideInVertically(tween(motion.medium)) { it / 32 }) togetherWith
                                            fadeOut(tween(motion.short))
                                    },
                                    label = "section",
                                ) { section -> SectionContent(section, holders, nav, playback, onRequestExit) }
                            } else {
                                SectionContent(nav.section, holders, nav, playback, onRequestExit)
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = toast != null,
                            enter = if (motion.enabled) fadeIn(tween(motion.short)) + slideInVertically(tween(motion.short)) { it / 2 } else EnterTransition.None,
                            exit = if (motion.enabled) fadeOut(tween(motion.short)) else ExitTransition.None,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                        ) {
                            Toast(toast.orEmpty())
                        }
                        val message = toast
                        if (message != null) {
                            LaunchedEffect(message) {
                                delay(3_000)
                                toast = null
                            }
                        }
                    }
                    // Short panels (800×480 / CN7 class) give the height to the content: the Home hero, the playing
                    // row in media lists and the steering-wheel keys carry playback there.
                    val roomForMini = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 560
                    val showMini = !immersive && roomForMini && playbackState.hasMedia && when (nav.section) {
                        CarSection.HOME -> false
                        CarSection.MEDIA -> !nav.nowPlayingOpen && (nav.mediaTab == MediaTab.RADIO || nav.mediaTab == MediaTab.LOCAL)
                        else -> true
                    }
                    AnimatedVisibility(
                        visible = showMini,
                        enter = if (motion.enabled) fadeIn(tween(motion.medium)) + slideInVertically(tween(motion.medium)) { it / 2 } else EnterTransition.None,
                        exit = if (motion.enabled) fadeOut(tween(motion.short)) + slideOutVertically(tween(motion.short)) { it / 2 } else ExitTransition.None,
                    ) {
                        MiniPlayer(
                            state = playbackState,
                            playback = playback,
                            onOpen = { nav.openNowPlaying() },
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun PaddingValues.calculateLeft(dir: LayoutDirection): Dp =
    if (dir == LayoutDirection.Ltr) calculateStartPadding(dir) else calculateEndPadding(dir)

private fun PaddingValues.calculateRight(dir: LayoutDirection): Dp =
    if (dir == LayoutDirection.Ltr) calculateEndPadding(dir) else calculateStartPadding(dir)

@Composable
private fun SectionContent(section: CarSection, holders: CarStateHolders, nav: CarNavState, playback: CarPlayback, onRequestExit: () -> Unit) {
    when (section) {
        CarSection.HOME -> HomeScreen(holders, playback, nav)
        CarSection.MEDIA -> MediaHubScreen(holders, playback, nav)
        CarSection.FUEL -> FuelScreen(holders.fuel)
        CarSection.TRIP -> TripScreen(holders.trip)
        CarSection.WEATHER -> WeatherScreen(holders.weather, holders.trip)
        CarSection.PLACES -> PlacesScreen(holders.places)
        CarSection.PHARMACY -> PharmacyScreen(holders.pharmacy)
        CarSection.EARTHQUAKE -> EarthquakeScreen(holders.earthquakes)
        CarSection.SETTINGS -> SettingsScreen(holders.settingsScreen, onRequestExit)
        CarSection.TRAFFIC -> TrafficScreen(holders.trafficMap)
    }
}

private fun NetworkStatus.toConnectivity(): StatusConnectivity = when {
    !online -> StatusConnectivity.OFFLINE
    metered -> StatusConnectivity.CELLULAR
    else -> StatusConnectivity.WIFI
}

@Composable
private fun Toast(message: String, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Row(
        modifier
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(InnovaTheme.shapes.large))
            .background(colors.surfacePressed)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(InnovaIcons.Info, null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(message, style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
