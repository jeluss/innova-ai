package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.design.components.NavRail
import com.innova.drive.core.design.components.NavRailEntry
import com.innova.drive.core.design.components.InnovaStatusBar
import com.innova.drive.core.design.components.StatusConnectivity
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

/** Size class of the content area (right of the rail, below the status bar). */
@Immutable
internal data class CarLayout(val width: Dp, val height: Dp) {
    /** 800×480-class head unit. */
    val compact: Boolean get() = width < 900.dp
    val short: Boolean get() = height < 400.dp
}

internal val LocalCarLayout = staticCompositionLocalOf { CarLayout(728.dp, 432.dp) }

/** Shows a transient message pill at the bottom of the frame. */
internal val LocalCarToast = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Display target for video gating. */
internal val LocalDisplayTarget = staticCompositionLocalOf { DisplayTarget.CAR_SCREEN }

/** Standard outer padding of screen content. */
internal val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)

/** Navigate action that reports failure through the frame toast. */
@Composable
internal fun rememberNavigateAction(): (NavigationTarget) -> Unit {
    val navigator = rememberCarNavigator()
    val toast = LocalCarToast.current
    val failed = stringResource(R.string.car_nav_failed)
    return remember(navigator, toast, failed) { { target -> if (!navigator.navigate(target)) toast(failed) } }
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
) {
    val colors = InnovaTheme.colors
    val safety by holders.safety.collectAsState()
    val network by holders.deps.network.collectAsState()
    val now by clock.collectAsState(initial = null)
    val weather by holders.weather.weather.collectAsState()
    val playbackState by playback.state.collectAsState()
    val zone = LocalCarZone.current
    var toast by remember { mutableStateOf<String?>(null) }

    val entries = listOf(
        NavRailEntry(CarSection.HOME, InnovaIcons.Home, stringResource(R.string.car_nav_home)),
        NavRailEntry(CarSection.MEDIA, InnovaIcons.Media, stringResource(R.string.car_nav_media)),
        NavRailEntry(CarSection.FUEL, InnovaIcons.Fuel, stringResource(R.string.car_nav_fuel)),
        NavRailEntry(CarSection.TRIP, InnovaIcons.Trip, stringResource(R.string.car_nav_trip)),
        NavRailEntry(CarSection.WEATHER, InnovaIcons.Weather, stringResource(R.string.car_nav_weather)),
        NavRailEntry(CarSection.PLACES, InnovaIcons.Places, stringResource(R.string.car_nav_places)),
        NavRailEntry(CarSection.SETTINGS, InnovaIcons.Settings, stringResource(R.string.car_nav_settings)),
    )

    val placesCategory by holders.places.category.collectAsState()
    val localFolder by holders.local.folder.collectAsState()
    val ytSelected by holders.youtube.selected.collectAsState()
    val spotifyStack by holders.spotify.browseStack.collectAsState()

    val back: (() -> Unit)? = when (nav.section) {
        CarSection.MEDIA -> when {
            nav.nowPlayingOpen -> { { nav.nowPlayingOpen = false } }
            nav.mediaTab == MediaTab.YOUTUBE && ytSelected != null -> { { holders.youtube.closePlayer() } }
            nav.mediaTab == MediaTab.LOCAL && localFolder != null -> { { holders.local.back() } }
            nav.mediaTab == MediaTab.SPOTIFY && spotifyStack.isNotEmpty() -> { { holders.spotify.back() } }
            else -> null
        }
        CarSection.PLACES -> if (placesCategory != null) { { holders.places.back() } } else null
        else -> null
    }
    val title: String? = when (nav.section) {
        CarSection.HOME -> null
        CarSection.MEDIA -> if (nav.nowPlayingOpen) stringResource(R.string.car_now_playing_title) else stringResource(R.string.car_nav_media)
        CarSection.FUEL -> stringResource(R.string.car_nav_fuel)
        CarSection.TRIP -> stringResource(R.string.car_nav_trip)
        CarSection.WEATHER -> stringResource(R.string.car_nav_weather)
        CarSection.PLACES -> placesCategory?.let { placeCategoryLabel(it) } ?: stringResource(R.string.car_nav_places)
        CarSection.SETTINGS -> stringResource(R.string.car_nav_settings)
    }
    val showMini = playbackState.hasMedia && when (nav.section) {
        CarSection.HOME -> false
        CarSection.MEDIA -> !nav.nowPlayingOpen && (nav.mediaTab == MediaTab.RADIO || nav.mediaTab == MediaTab.LOCAL)
        else -> true
    }

    CompositionLocalProvider(
        LocalCarToast provides { msg: String -> toast = msg },
        LocalDisplayTarget provides displayTarget,
    ) {
        Row(
            modifier
                .fillMaxSize()
                .background(colors.background)
                .padding(visibleInsets),
        ) {
            NavRail(entries = entries, selected = nav.section, onSelect = { nav.open(it) })
            Column(Modifier.weight(1f).fillMaxSize()) {
                InnovaStatusBar(
                    clock = now?.let { formatClock(it, zone) } ?: "",
                    title = title,
                    showWordmark = nav.section == CarSection.HOME,
                    onBack = back,
                    parked = safety.motion == MotionState.PARKED,
                    connectivity = network.toConnectivity(),
                    temperatureC = (weather as? UiState.Ready)?.data?.current?.temperatureC?.roundToInt(),
                )
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    CompositionLocalProvider(LocalCarLayout provides CarLayout(maxWidth, maxHeight)) {
                        SectionContent(holders, nav, playback, onRequestExit)
                    }
                    val message = toast
                    if (message != null) {
                        Toast(message, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
                        LaunchedEffect(message) {
                            delay(3_000)
                            toast = null
                        }
                    }
                }
                if (showMini) {
                    MiniPlayer(
                        state = playbackState,
                        playback = playback,
                        onOpen = { nav.openNowPlaying() },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionContent(holders: CarStateHolders, nav: CarNavState, playback: CarPlayback, onRequestExit: () -> Unit) {
    when (nav.section) {
        CarSection.HOME -> HomeScreen(holders, playback, nav)
        CarSection.MEDIA -> MediaHubScreen(holders, playback, nav)
        CarSection.FUEL -> FuelScreen(holders.fuel)
        CarSection.TRIP -> TripScreen(holders.trip)
        CarSection.WEATHER -> WeatherScreen(holders.weather, holders.trip)
        CarSection.PLACES -> PlacesScreen(holders.places)
        CarSection.SETTINGS -> SettingsScreen(holders.settingsScreen, onRequestExit)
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
            .clip(RoundedCornerShape(InnovaTheme.shapes.large))
            .background(colors.surfaceElevated)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(InnovaIcons.Info, null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(message, style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
