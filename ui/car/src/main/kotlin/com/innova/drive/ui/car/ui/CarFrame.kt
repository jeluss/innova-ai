package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.isGoldenHour
import com.innova.drive.core.design.components.HomeSkyBackdrop
import com.innova.drive.core.design.components.sceneFor
import com.innova.drive.core.design.components.SceneKind
import com.innova.drive.core.design.components.InnovaGlass
import com.innova.drive.core.design.components.CarBackdrop
import com.innova.drive.core.design.components.WeatherScene
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import com.innova.drive.core.design.components.SpeedLimitSign
import com.innova.drive.core.design.theme.CompactCarSizes
import com.innova.drive.core.design.theme.InnovaCompactTier
import com.innova.drive.ui.car.playback.rememberHasMedia
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.isSpecified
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

/**
 * Standard outer padding of screen content: generous sides, content starts right under the status bar. The compact
 * tier (short canvases) keeps 16 dp sides and gives the rest of the height to content.
 */
internal val ScreenPadding: PaddingValues
    @Composable @ReadOnlyComposable get() = if (InnovaTheme.sizes.compact) CompactScreenPadding else RegularScreenPadding

private val RegularScreenPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)
private val CompactScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)

/** Gap between content groups (spacing groups content; no outlines). 12 dp in the compact tier. */
internal val GroupGap: Dp
    @Composable @ReadOnlyComposable get() = if (InnovaTheme.sizes.compact) 12.dp else 24.dp

/**
 * Car canvases (after the host's insets) shorter than this use the compact tier: 56 dp targets, 48 dp status bar,
 * 72 dp rail and the compact type scale, so Home fits without scrolling down to ~520×300 dp.
 */
internal val CompactTierMaxHeight = 380.dp

/** What the host's top-end box (e.g. Android Auto's "Menü" pill) takes from the frame. */
@Immutable
internal data class TopEndReserve(
    /** Extra end padding of the status row. */
    val statusEnd: Dp,
    /** Top padding of the content when there is no status row (immersive screens). */
    val contentTop: Dp,
)

/**
 * The host's reserved top-end box ([reserved], inside the insets) on a frame of [width]×[height]: with a status row
 * the row ends before the box; without one the content starts below it. Unspecified or negative sizes count as none,
 * and a bad value can take at most half the width / 40 % of the height. Pure, unit tested.
 */
internal fun topEndReserve(reserved: DpSize, width: Dp, height: Dp, statusRow: Boolean): TopEndReserve {
    val box = topEndBox(reserved, width, height)
    if (box == DpSize.Zero) return TopEndReserve(0.dp, 0.dp)
    return if (statusRow) TopEndReserve(statusEnd = box.width, contentTop = 0.dp) else TopEndReserve(statusEnd = 0.dp, contentTop = box.height)
}

/** The host's top-end box clamped like [topEndReserve] (≤ half the width, ≤ 40 % of the height); Zero when none. Pure. */
internal fun topEndBox(reserved: DpSize, width: Dp, height: Dp): DpSize {
    if (!reserved.isSpecified) return DpSize.Zero
    val w = reserved.width.coerceIn(0.dp, (width * 0.5f).coerceAtLeast(0.dp))
    val h = reserved.height.coerceIn(0.dp, (height * 0.4f).coerceAtLeast(0.dp))
    if (w <= 0.dp || h <= 0.dp) return DpSize.Zero
    return DpSize(w, h)
}

/**
 * Map-first screens (Navigasyon) fill the whole content area, top band included; this is the host's top-end box
 * (Android Auto's "Menü" pill) inside that area, which their overlays keep free. Zero elsewhere.
 */
internal val LocalTopEndBox = staticCompositionLocalOf { DpSize.Zero }

/**
 * True when the host keeps a bar of its own along the left, right or bottom edge (inside the surface, reported through
 * the insets): Android Auto's dock with its clock, launcher and media controls. Screens then avoid repeating what that
 * dock already shows (the guidance media card folds). False when unknown.
 */
internal val LocalHostDock = staticCompositionLocalOf { false }

/** A host bar at least this thick on a side / bottom edge counts as a dock ([LocalHostDock]). */
internal val HostDockMinInset = 40.dp

/** Whether the host's (clamped) insets contain a dock-sized bar on the left, right or bottom edge. Pure. */
internal fun hasHostDock(insets: FrameInsets): Boolean =
    insets.left >= HostDockMinInset || insets.right >= HostDockMinInset || insets.bottom >= HostDockMinInset

/** Whether a frame of [height] (after insets) uses the compact tier. Pure. */
internal fun useCompactTier(height: Dp): Boolean = height < CompactTierMaxHeight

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
    CarSection.NAV -> InnovaIcons.Navigate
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
        CarSection.NAV -> R.string.car_nav_navigation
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

/** Rail slot: a section, or the trailing "Tümü" slot when not every section fits. */
internal sealed interface RailKey {
    data class Section(val section: CarSection) : RailKey
    data object All : RailKey
}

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
    showStatusClock: Boolean = true,
    topEndReserved: DpSize = DpSize.Zero,
) {
    val colors = InnovaTheme.colors
    val motion = InnovaTheme.motion
    // Only what the frame itself shows is collected here, each reduced to the value it needs: the safety state carries
    // live speeds and the session its position, and collecting those whole would recompose the frame several times a
    // second while driving / playing.
    val network by holders.deps.network.collectAsState()
    // Read only by the status clock and by relative times (carNow()), not here: the minute tick does not recompose the frame.
    val nowState = clock.collectAsState(initial = null)
    val outsideTemp by remember(holders) {
        holders.weather.weather.map { (it as? UiState.Ready)?.data?.current?.temperatureC?.roundToInt() }.distinctUntilChanged()
    }.collectAsState(initial = null)
    // v5: the Weather tab draws the sky of the current weather behind everything; reduced to the scene kind only.
    val hasMedia by playback.rememberHasMedia()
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
    val immersiveRequests = remember { ImmersiveRequests() }
    val navPhase by holders.navigation.phase.collectAsState()
    val kioskFullscreen by holders.youtubeKiosk.fullscreen.collectAsState()
    val browserFullscreen by holders.browser.fullscreen.collectAsState()
    val navSearch by holders.navigation.searchState.collectAsState()
    val navStopPicker by holders.navigation.stopPicker.collectAsState()

    // One level up inside the current section; null at a section root. Immersive states are left first.
    // Built in a plain function: lambdas created in conditional branches of this composable are memoized in
    // conditional groups, and toggling them (search results shown / cleared, route preview, stop picker…) made the
    // whole frame content — the navigation map included — be disposed and recreated.
    val subBack: (() -> Unit)? = frameSubBack(
        nav, holders, kioskBack, kioskFullscreen, browserFullscreen, ytSelected != null, localFolder != null || localVideo != null,
        spotifyStack.isNotEmpty(), placesCategory != null, navStopPicker != null, navPhase != com.innova.drive.ui.car.state.CarNavPhase.Pick,
        navSearch.results != null,
    )

    // "Yol tarifi" anywhere in the car UI opens INNOVA's own TomTom navigation (route preview), not another app.
    val ownNavigator = remember(holders, nav) {
        com.innova.drive.ui.car.CarNavigator { t ->
            holders.navigation.planTo(com.innova.drive.core.model.Destination(t.name, t.location, t.address))
            nav.open(CarSection.NAV)
            true
        }
    }
    val navSession by holders.navigation.active.collectAsState()
    CompositionLocalProvider(
        com.innova.drive.ui.car.LocalCarNavigator provides ownNavigator,
        LocalCarToast provides { msg: String -> toast = msg },
        LocalDisplayTarget provides displayTarget,
        LocalCarClock provides nowState,
        LocalKioskBack provides kioskBack,
        LocalImmersiveRequests provides immersiveRequests,
    ) {
        // Full-screen video / web page requested by a media screen (only granted inside a VideoGate) counts as immersive.
        val immersive = nav.immersive || (immersiveRequests.active && nav.section == CarSection.MEDIA)
        val glass = colors.isDark
        BoxWithConstraints(modifier.fillMaxSize().background(if (immersive) colors.videoCanvas else colors.background)) {
            RecompositionProbe("frame")
            if (glass && !immersive) {
                FrameBackdrop(
                    kind = when {
                        nav.section == CarSection.WEATHER -> BackdropKind.WEATHER
                        nav.section == CarSection.HOME && !nav.allAppsOpen -> BackdropKind.HOME_SKY
                        else -> BackdropKind.PLAIN
                    },
                    holders = holders,
                    animate = motion.enabled,
                )
            }
            InnovaGlass(glass) {
            val dir = LocalLayoutDirection.current
            val raw = FrameInsets(
                left = visibleInsets.calculateLeft(dir),
                top = visibleInsets.calculateTopPadding(),
                right = visibleInsets.calculateRight(dir),
                bottom = visibleInsets.calculateBottomPadding(),
            )
            val safe = clampInsets(raw, maxWidth, maxHeight)
            val frameHeight = maxHeight - safe.top - safe.bottom
            val compactTier = useCompactTier(frameHeight)
            // Navigasyon is map-first: no status row, the map runs to the top and the overlays avoid the host's box.
            val mapFirst = nav.section == CarSection.NAV && !immersive
            val reserve = topEndReserve(topEndReserved, maxWidth - safe.left - safe.right, frameHeight, statusRow = !immersive && !mapFirst)
            // Map and full-screen video/page run under the host's top-end box; their controls avoid LocalTopEndBox.
            val fillsTop = mapFirst || immersive
            val mapTopEndBox = if (fillsTop) topEndBox(topEndReserved, maxWidth - safe.left - safe.right, frameHeight) else DpSize.Zero
            // Full-size rail items only when every section fits at that size; otherwise the compact 56 dp rail.
            val railTouch = if (!compactTier && navRailCapacity(frameHeight, InnovaTheme.sizes.minTouch) >= CarSection.railOrder.size) {
                InnovaTheme.sizes.minTouch
            } else {
                CompactCarSizes.minTouch
            }
            val rail = CarSection.railLayout(navRailCapacity(frameHeight, railTouch))
            val railSections = rail.sections
            val inRail = nav.section in railSections
            // Sections that left the rail (short screens) get a back arrow to Home.
            val back: (() -> Unit)? = subBack ?: homeBack(nav, inRail)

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

            InnovaCompactTier(compactTier) {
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
                if (!immersive) {
                    val allLabel = stringResource(R.string.car_tile_all)
                    val entries = railSections.map { NavRailEntry<RailKey>(RailKey.Section(it), sectionIcon(it), sectionLabel(it)) } +
                        if (rail.more) listOf(NavRailEntry<RailKey>(RailKey.All, InnovaIcons.AllApps, allLabel)) else emptyList()
                    // "Tümü" is selected on the all-apps page and in sections that are not in the rail.
                    val selectedKey: RailKey? = when {
                        rail.more && ((nav.section == CarSection.HOME && nav.allAppsOpen) || !inRail) -> RailKey.All
                        inRail -> RailKey.Section(nav.section)
                        else -> null
                    }
                    NavRail(
                        entries = entries,
                        selected = selectedKey,
                        onSelect = { key ->
                            when (key) {
                                RailKey.All -> {
                                    nav.open(CarSection.HOME)
                                    nav.allAppsOpen = true
                                }
                                is RailKey.Section -> if (key.section == nav.section) popToRoot(key.section) else nav.open(key.section)
                            }
                        },
                        selectedFocusRequester = railFocus,
                        itemSize = railTouch,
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
                    if (!immersive && !mapFirst) {
                        val onHome = nav.section == CarSection.HOME && !nav.allAppsOpen
                        FrameStatusBar(
                            clock = nowState.takeIf { showStatusClock },
                            title = title,
                            showWordmark = onHome,
                            onBack = back,
                            connectivity = network.toConnectivity(),
                            // Home and Weather show the temperature large; never twice on one screen.
                            temperatureC = outsideTemp?.takeIf { nav.section != CarSection.HOME && nav.section != CarSection.WEATHER },
                            // Compact Home gives the glance column's height to temperature and fuel: the speed limit
                            // moves up here.
                            speedSign = if (compactTier && onHome) holders else null,
                            endInset = reserve.statusEnd,
                            // Guiding while another screen is open: next turn in the status row, tap → map. Home shows
                            // the full guidance card / map pane instead.
                            navChip = navSession?.takeIf { nav.section != CarSection.NAV && !onHome }?.let { ns -> { NavChip(ns, onClick = { nav.open(CarSection.NAV) }) } },
                        )
                    }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = if (fillsTop) 0.dp else reserve.contentTop)) {
                        CompositionLocalProvider(LocalCarLayout provides CarLayout(maxWidth, maxHeight), LocalTopEndBox provides mapTopEndBox, LocalHostDock provides hasHostDock(safe)) {
                            // Instant swap: the tapped section is composed and drawn in the very next frame (old one
                            // disposed at once). The former AnimatedContent kept both sections alive for ~320 ms and
                            // showed the new one only after a 40 ms delay at 0 alpha — on Android Auto that read as a
                            // late tap, and remeasuring Home under the media bar sliding in stalled 800×314 frames.
                            SectionEnter(nav.section, animate = motion.enabled) {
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
                    // Media bar on non-media screens for whatever plays (our radio/music or Spotify & co.). Short
                    // frames (800×480 / split screen) get a slimmer bar; the navigation screen has its own media panel.
                    val anyMedia = rememberHasAnyMedia(playback, holders.externalMedia)
                    val barHeight = if (frameHeight >= 520.dp) 84.dp else 60.dp
                    val showMini = !immersive && anyMedia && frameHeight >= 300.dp && when (nav.section) {
                        CarSection.HOME, CarSection.NAV -> false
                        CarSection.MEDIA -> !nav.nowPlayingOpen && (nav.mediaTab == MediaTab.RADIO || nav.mediaTab == MediaTab.LOCAL)
                        else -> true
                    }
                    // Fade only and gone at once on exit: the bar takes its full height in the first frame, so the
                    // section above is laid out once (no per-frame remeasure while it slides) and never left half
                    // covered or the bar half off the bottom edge.
                    AnimatedVisibility(
                        visible = showMini,
                        enter = if (motion.enabled) fadeIn(tween(motion.short)) else EnterTransition.None,
                        exit = ExitTransition.None,
                        modifier = Modifier.testTag("frame_media_bar"),
                    ) {
                        MediaBar(
                            playback = playback,
                            external = holders.externalMedia,
                            onOpen = {
                                // Our own item → Now Playing; another app's session → its tab (Spotify).
                                if (playback.state.value.hasMedia) nav.openNowPlaying() else { nav.open(CarSection.MEDIA); nav.mediaTab = MediaTab.SPOTIFY }
                            },
                            height = barHeight,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        )
                    }
                }
            }
            }
            }
        }
    }
}

/**
 * Hosts the current section. A new section is composed and laid out in the frame of the tap and only its opacity
 * eases in (from [SectionEnterAlpha], [SectionEnterMs]; a draw-layer change, no relayout). [animate] off → plain swap.
 */
@Composable
private fun SectionEnter(section: CarSection, animate: Boolean, content: @Composable () -> Unit) {
    val tag = Modifier.fillMaxSize().testTag("section_${section.name.lowercase()}")
    if (!animate) {
        Box(tag) { content() }
        return
    }
    val alpha = remember(section) { androidx.compose.animation.core.Animatable(SectionEnterAlpha) }
    LaunchedEffect(section) { alpha.animateTo(1f, tween(SectionEnterMs)) }
    Box(tag.graphicsLayer { this.alpha = alpha.value }) { content() }
}

/** Start opacity of a freshly opened section: visible at once, then settles. */
internal const val SectionEnterAlpha = 0.6f
internal const val SectionEnterMs = 150

private fun homeBack(nav: CarNavState, inRail: Boolean): (() -> Unit)? = if (!inRail) { { nav.open(CarSection.HOME) } } else null

/** One level up inside the current section; null at a section root. Immersive states are left first. Not composable. */
private fun frameSubBack(
    nav: CarNavState,
    holders: CarStateHolders,
    kioskBack: KioskBack,
    kioskFullscreen: Boolean,
    browserFullscreen: Boolean,
    ytSelected: Boolean,
    localDeep: Boolean,
    spotifyDeep: Boolean,
    placesCategory: Boolean,
    navStopPicker: Boolean,
    navPlanning: Boolean,
    navResults: Boolean,
): (() -> Unit)? = when (nav.section) {
    CarSection.HOME -> if (nav.allAppsOpen) { { nav.allAppsOpen = false } } else null
    CarSection.MEDIA -> when {
        nav.youtubeKiosk && kioskFullscreen -> { { holders.youtubeKiosk.exitFullscreen() } }
        nav.youtubeKiosk -> { { if (kioskBack.canGoBack) kioskBack.goBack() else nav.youtubeKiosk = false } }
        nav.mediaTab == MediaTab.BROWSER && browserFullscreen -> { { holders.browser.exitFullscreen() } }
        nav.tvFullscreen && nav.mediaTab == MediaTab.TV -> { { nav.tvFullscreen = false } }
        nav.nowPlayingOpen -> { { nav.nowPlayingOpen = false } }
        nav.mediaTab == MediaTab.YOUTUBE && ytSelected -> { { holders.youtube.closePlayer() } }
        nav.mediaTab == MediaTab.LOCAL && localDeep -> { { holders.local.back() } }
        nav.mediaTab == MediaTab.SPOTIFY && spotifyDeep -> { { holders.spotify.back() } }
        else -> null
    }
    CarSection.PLACES -> if (placesCategory) { { holders.places.back() } } else null
    CarSection.NAV -> when {
        navStopPicker || navPlanning -> { { holders.navigation.back() } }
        navResults -> { { holders.navigation.clearSearch() } }
        else -> null
    }
    else -> null
}

private enum class BackdropKind { PLAIN, HOME_SKY, WEATHER }

/**
 * v5 backdrop: the theme gradient everywhere, the current weather's sky (with mountains, fading out) behind the Home
 * header, and the full sky on the Weather tab. Reads the weather and the minute clock in its own scope (golden hour
 * → sunset sky), so neither recomposes the frame.
 */
@Composable
private fun FrameBackdrop(kind: BackdropKind, holders: CarStateHolders, animate: Boolean) {
    val weather by holders.weather.weather.collectAsState()
    val report = (weather as? UiState.Ready)?.data
    val now = carNow()
    val zone = LocalCarZone.current
    val scene = report?.current?.let { c ->
        val local = (now ?: java.time.Instant.now()).atZone(zone).toLocalTime()
        sceneFor(c.condition, c.isDay, goldenHour = isGoldenHour(local, report.sunrise, report.sunset))
    } ?: SceneKind.NEUTRAL
    val content: @Composable (Pair<BackdropKind, SceneKind>) -> Unit = { (k, s) ->
        when (k) {
            BackdropKind.WEATHER -> WeatherScene(s, Modifier.fillMaxSize())
            BackdropKind.HOME_SKY -> HomeSkyBackdrop(s, Modifier.fillMaxSize())
            BackdropKind.PLAIN -> CarBackdrop(Modifier.fillMaxSize())
        }
    }
    val target = kind to (if (kind == BackdropKind.PLAIN) SceneKind.NEUTRAL else scene)
    if (animate) {
        androidx.compose.animation.Crossfade(targetState = target, animationSpec = tween(220), label = "backdrop") { content(it) }
    } else {
        content(target)
    }
}

/** Status bar with its own scope: the clock (once a minute) and the speed sign recompose only this bar. */
@Composable
private fun FrameStatusBar(
    clock: State<Instant?>?,
    title: String?,
    showWordmark: Boolean,
    onBack: (() -> Unit)?,
    connectivity: StatusConnectivity,
    temperatureC: Int?,
    speedSign: CarStateHolders?,
    endInset: Dp,
    navChip: (@Composable () -> Unit)? = null,
) {
    val zone = LocalCarZone.current
    InnovaStatusBar(
        // Null when the host draws its own clock (Android Auto): ours would duplicate it.
        clock = clock?.let { c -> c.value?.let { formatClock(it, zone) } ?: "" },
        title = title,
        showWordmark = showWordmark,
        onBack = onBack,
        connectivity = connectivity,
        temperatureC = temperatureC,
        accessory = if (speedSign == null && navChip == null) null else {
            {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    navChip?.invoke()
                    speedSign?.let { StatusSpeedSign(it) }
                }
            }
        },
        endInset = endInset,
    )
}

/** Speed-limit roundel in the status row (compact Home); only composed when a limit is known. */
@Composable
private fun StatusSpeedSign(holders: CarStateHolders) {
    val signs = remember(holders) { holders.speedLimit.signs() }
    val sign by signs.collectAsState(initial = null)
    val s = sign ?: return
    Box(Modifier.testTag("speed_limit")) { SpeedLimitSign(s.kmh, size = 40.dp) }
}

private fun PaddingValues.calculateLeft(dir: LayoutDirection): Dp =
    if (dir == LayoutDirection.Ltr) calculateStartPadding(dir) else calculateEndPadding(dir)

private fun PaddingValues.calculateRight(dir: LayoutDirection): Dp =
    if (dir == LayoutDirection.Ltr) calculateEndPadding(dir) else calculateStartPadding(dir)

@Composable
private fun SectionContent(section: CarSection, holders: CarStateHolders, nav: CarNavState, playback: CarPlayback, onRequestExit: () -> Unit) {
    when (section) {
        CarSection.HOME -> HomeScreen(holders, playback, nav)
        CarSection.NAV -> NavScreen(holders, playback, nav)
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
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(colors.surfacePressed)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(InnovaIcons.Info, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(message, style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
