package com.innova.drive.ui.phone.home

import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.ui.phone.components.GlassTile
import com.innova.drive.ui.phone.components.GlassTileGrid
import com.innova.drive.ui.phone.components.PhoneCardShape
import com.innova.drive.ui.phone.components.PhoneWeatherCard
import com.innova.drive.ui.phone.components.phoneCard
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.innova.drive.ui.phone.common.formatPriceNumber
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.HeroFigure
import com.innova.drive.ui.phone.components.PhoneHairline
import com.innova.drive.ui.phone.components.RowIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.InnovaWordmark
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.HomeMediaSource
import com.innova.drive.ui.car.playback.homeMediaSource
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneClock
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.motionLabel
import com.innova.drive.ui.phone.common.priceKindLabel
import com.innova.drive.ui.phone.common.priceText
import com.innova.drive.ui.phone.common.relativeTimeText
import com.innova.drive.ui.phone.common.weatherIcon
import com.innova.drive.ui.phone.common.weatherLabel
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.QuickTileGrid
import com.innova.drive.ui.phone.components.QuickTileSpec
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.StaleDataCaption
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.VerticalHairline
import com.innova.drive.ui.phone.components.enterMotion
import com.innova.drive.ui.phone.media.ExternalNowPlayingCard
import com.innova.drive.ui.phone.media.NowPlayingCard
import com.innova.drive.ui.phone.traffic.HomeTrafficRoute
import com.innova.drive.ui.phone.traffic.TrafficLinks
import com.innova.drive.ui.phone.video.MediaIntents
import kotlin.math.roundToInt

@Composable
fun HomeRoute(
    playback: CarPlayback,
    onOpenCarPreview: () -> Unit,
    onNavigate: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
    externalViewModel: ExternalNowPlayingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val np by playback.state.collectAsStateWithLifecycle()
    val external by externalViewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.loadIfNeeded()
        externalViewModel.refreshAccess()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    val parkedLabel = stringResource(R.string.phone_trip_parked_title)
    HomeScreen(
        state = state,
        nowPlaying = np,
        onPlayPause = playback::togglePlayPause,
        onPrevious = playback::previous,
        onNext = playback::next,
        onOpenCarPreview = onOpenCarPreview,
        onRefresh = { viewModel.refresh() },
        onGrantLocation = { PhoneIntents.openAppSettings(context) },
        onNavigate = onNavigate,
        traffic = { HomeTrafficRoute(onOpenSettings = { onNavigate(TrafficLinks.SETTINGS) }) },
        onWalkToCar = { p -> PhoneIntents.walkTo(context, p.location.latitude, p.location.longitude, p.note ?: parkedLabel) },
        onOpenYouTube = { MediaIntents.openYouTubeHome(context) != MediaIntents.YouTubeOpen.FAILED },
        external = external,
        onOpenMaps = { PhoneIntents.openMaps(context) },
        externalControls = ExternalControls(
            onPlayPause = externalViewModel::playPause,
            onPrevious = externalViewModel::previous,
            onNext = externalViewModel::next,
            loadArtwork = externalViewModel::artwork,
            onOpenAccess = { MediaIntents.notificationAccessSettings(context, externalViewModel.listenerComponent) },
        ),
    )
}

/** Actions for another app's session on the home card (Spotify via notification access). */
class ExternalControls(
    val onPlayPause: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val loadArtwork: suspend () -> ByteArray? = { null },
    /** Opens Android's "Bildirim erişimi" page for INNOVA Drive. */
    val onOpenAccess: () -> Unit = {},
)

/** Destinations the home screen links to (routes are owned by the nav graph). */
object HomeLinks {
    const val MEDIA = "media"
    const val TRIP = "trip"
    const val KEYS = "settings/keys"
    const val SOURCES = "settings/sources"
    const val DIAGNOSTICS = "settings/diagnostics"
    const val COMPAT = "settings/compat"
    const val PHARMACY = "home/pharmacy"
    const val EARTHQUAKES = "home/earthquakes"
    const val TOLL = "home/toll"
    const val TV = "media/tv"
    const val FUEL = "home/fuel"
    const val WEATHER = "home/weather"
    const val ALL = "home/all"
    const val NAV = "home/nav"
    const val VEHICLE = "vehicle"
    const val MAINTENANCE = "vehicle/maintenance"
}

/**
 * Home, a dashboard: vehicle status line (the screen's lead), "Arabam nerede?" when a spot is saved, now playing
 * (the one surface), the numbers that matter (cheapest fuel, temperature), traffic, then a plain two-column list of
 * destinations. No greeting, no tiles, no cards.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    nowPlaying: PlaybackUiState,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenCarPreview: () -> Unit,
    onRefresh: () -> Unit,
    onGrantLocation: () -> Unit,
    onNavigate: (String) -> Unit,
    /** Keyless traffic card (Google Maps traffic, Ev/İş routes); hosted by [HomeRoute]. */
    traffic: @Composable () -> Unit = {},
    /** Opens walking navigation to the saved parking spot; returns false when no map app could be opened. */
    onWalkToCar: (ParkedLocation) -> Boolean = { true },
    /** Opens the official YouTube app home (m.youtube.com fallback); false when nothing could be opened. */
    onOpenYouTube: () -> Boolean = { true },
    /** Other apps' media session (Spotify, …): shown when INNOVA's own player is not playing. */
    external: ExternalNowPlaying = ExternalNowPlaying(),
    externalControls: ExternalControls = ExternalControls(),
    /** Opens the map app (Navigasyon tile); false when none could be opened. */
    onOpenMaps: () -> Boolean = { true },
) {
    PhoneScreen(
        title = stringResource(R.string.phone_tab_home),
        header = { HomeHeader(state) },
    ) {
        item(key = "weather") {
            HomeWeather(state.weather, onRefresh, onGrantLocation, onOpen = { onNavigate(HomeLinks.WEATHER) }, Modifier.padding(top = InnovaTheme.spacing.s).enterMotion(0))
        }
        item(key = "main_tiles") {
            GlassTileGrid(
                listOf(
                    GlassTile("media", InnovaIcons.Media, stringResource(R.string.phone_home_tile_media), accent = true) { onNavigate(HomeLinks.MEDIA) },
                    GlassTile("nav", InnovaIcons.Navigate, stringResource(R.string.phone_home_tile_nav), accent = true) { onNavigate(HomeLinks.NAV) },
                    GlassTile("fuel", InnovaIcons.Fuel, stringResource(R.string.phone_home_tile_fuel), accent = true) { onNavigate(HomeLinks.FUEL) },
                    GlassTile("weather", InnovaIcons.Weather, stringResource(R.string.phone_home_tile_weather), accent = true) { onNavigate(HomeLinks.WEATHER) },
                    GlassTile("trip", InnovaIcons.Trip, stringResource(R.string.phone_home_tile_trip), accent = true) { onNavigate(HomeLinks.TRIP) },
                    GlassTile("all", InnovaIcons.AllApps, stringResource(R.string.phone_home_tile_all), accent = true) { onNavigate(HomeLinks.ALL) },
                ),
                Modifier.padding(top = InnovaTheme.spacing.m).enterMotion(1),
            )
        }
        item(key = "car") {
            CarStatus(
                state,
                onOpenCarPreview,
                onOpenCompat = { onNavigate(HomeLinks.COMPAT) },
                Modifier.padding(top = InnovaTheme.spacing.m).phoneCard().padding(horizontal = InnovaTheme.spacing.l, vertical = InnovaTheme.spacing.s).enterMotion(1),
            )
        }
        state.parked?.let { parked ->
            item(key = "parked") { ParkedCarCard(parked, onWalkToCar, Modifier.enterMotion(1)) }
        }
        item(key = "np") {
            Column(Modifier.enterMotion(2)) {
                SectionTitle(stringResource(R.string.phone_np_title))
                Spacer(Modifier.height(InnovaTheme.spacing.xs))
                // Our player while it plays, else what Spotify (or another app) is playing, else idle.
                when (val source = homeMediaSource(nowPlaying, external.playback)) {
                    is HomeMediaSource.External -> ExternalNowPlayingCard(
                        source.playback,
                        onPlayPause = externalControls.onPlayPause,
                        onPrevious = externalControls.onPrevious,
                        onNext = externalControls.onNext,
                        loadArtwork = externalControls.loadArtwork,
                    )
                    else -> NowPlayingCard(
                        nowPlaying,
                        onPlayPause,
                        onPrevious,
                        onNext,
                        onOpenMedia = { onNavigate(HomeLinks.MEDIA) },
                        onGrantExternalAccess = externalControls.onOpenAccess.takeIf { external.access == MediaSessionAccess.NOT_GRANTED },
                    )
                }
            }
        }
        item(key = "road_header") {
            SectionTitle(
                stringResource(R.string.phone_home_fuel),
                trailing = { InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_refresh), onRefresh, Modifier.testTag("home_refresh"), tint = InnovaTheme.colors.textSecondary, iconSize = InnovaTheme.sizes.iconSmall) },
            )
        }
        item(key = "road") {
            FuelSummary(
                state.fuel,
                onRefresh,
                onGrantLocation,
                Modifier
                    .fillMaxWidth()
                    .phoneCard()
                    .innovaClickable(shape = PhoneCardShape) { onNavigate(HomeLinks.FUEL) }
                    .padding(InnovaTheme.spacing.l)
                    .enterMotion(2),
            )
        }
        item(key = "traffic") { traffic() }
    }
}

/**
 * Weather at the top of home: the sky card when ready (tap → weather screen); loading or the error card otherwise.
 */
@Composable
private fun HomeWeather(state: UiState<WeatherReport>, onRetry: () -> Unit, onGrantLocation: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) = Column(modifier) {
    Box(Modifier.fillMaxWidth().testTag("home_weather_card")) {
        when (state) {
            UiState.Loading -> Column(Modifier.fillMaxWidth().phoneCard().padding(InnovaTheme.spacing.l)) { InlineLoading() }
            is UiState.Failed -> Column(Modifier.fillMaxWidth().phoneCard().padding(InnovaTheme.spacing.l)) { CardError(state.error, onRetry, onGrantLocation) }
            is UiState.Ready -> {
                val w = state.data
                val hourly = w.hourly
                val hi = hourly.take(24).maxOfOrNull { it.temperatureC }
                val lo = hourly.take(24).minOfOrNull { it.temperatureC }
                PhoneWeatherCard(
                    scene = sceneOf(w),
                    condition = w.current.condition,
                    isDay = w.current.isDay,
                    temperature = stringResource(R.string.phone_temp_c, w.current.temperatureC.roundToInt()),
                    conditionLabel = weatherLabel(w.current.condition),
                    place = w.placeName,
                    onClick = onOpen,
                    detail = if (hi != null && lo != null) stringResource(
                        R.string.phone_weather_hilo,
                        stringResource(R.string.phone_temp_c, hi.roundToInt()),
                        stringResource(R.string.phone_temp_c, lo.roundToInt()),
                    ) else null,
                )
            }
        }
    }
    if (state is UiState.Ready && state.data.risk.icing >= RoadRiskLevel.MODERATE) {
        StatusPill(stringResource(R.string.phone_home_icing_risk), AlertTone.WARNING, Modifier.padding(top = InnovaTheme.spacing.s))
    }
}

@Composable
fun AllFeaturesRoute(onBack: () -> Unit, onNavigate: (String) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    AllFeaturesScreen(
        onBack = onBack,
        onNavigate = onNavigate,
        videoAllowed = state.safety?.videoAllowedOn(DisplayTarget.PHONE) ?: true,
        onOpenYouTube = { MediaIntents.openYouTubeHome(context) != MediaIntents.YouTubeOpen.FAILED },
    )
}

/** Everything else the phone app offers ("Tümü"), as a glass tile grid. */
@Composable
fun AllFeaturesScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    videoAllowed: Boolean = true,
    onOpenYouTube: () -> Boolean = { true },
) {
    var youTubeFailed by rememberSaveable { mutableStateOf(false) }
    PhoneScreen(title = stringResource(R.string.phone_all_title), onBack = onBack) {
        item(key = "tiles") {
            Column(Modifier.padding(top = InnovaTheme.spacing.s)) {
                GlassTileGrid(
                    listOf(
                        GlassTile("vehicles", InnovaIcons.Car, stringResource(R.string.phone_all_vehicles)) { onNavigate(HomeLinks.VEHICLE) },
                        GlassTile("maintenance", PhoneIcons.Maintenance, stringResource(R.string.phone_all_maintenance)) { onNavigate(HomeLinks.MAINTENANCE) },
                        GlassTile("fuel", InnovaIcons.Fuel, stringResource(R.string.phone_home_tile_fuel)) { onNavigate(HomeLinks.FUEL) },
                        GlassTile("weather", InnovaIcons.Weather, stringResource(R.string.phone_home_tile_weather)) { onNavigate(HomeLinks.WEATHER) },
                        GlassTile("trip", InnovaIcons.Trip, stringResource(R.string.phone_feat_trip)) { onNavigate(HomeLinks.TRIP) },
                        GlassTile("toll", PhoneIcons.Toll, stringResource(R.string.phone_feat_toll)) { onNavigate(HomeLinks.TOLL) },
                        GlassTile("youtube", InnovaIcons.YouTube, stringResource(R.string.phone_feat_youtube), locked = !videoAllowed) { youTubeFailed = !onOpenYouTube() },
                        GlassTile("tv", InnovaIcons.LiveTv, stringResource(R.string.phone_feat_tv)) { onNavigate(HomeLinks.TV) },
                        GlassTile("pharmacy", InnovaIcons.Pharmacy, stringResource(R.string.phone_feat_pharmacy)) { onNavigate(HomeLinks.PHARMACY) },
                        GlassTile("earthquakes", PhoneIcons.Earthquake, stringResource(R.string.phone_feat_quake)) { onNavigate(HomeLinks.EARTHQUAKES) },
                        GlassTile("sources", PhoneIcons.VideoLibrary, stringResource(R.string.phone_feat_sources)) { onNavigate(HomeLinks.SOURCES) },
                        GlassTile("diagnostics", PhoneIcons.Diagnostics, stringResource(R.string.phone_feat_diagnostics)) { onNavigate(HomeLinks.DIAGNOSTICS) },
                    ),
                )
                if (youTubeFailed) {
                    Spacer(Modifier.height(InnovaTheme.spacing.m))
                    MessageBanner(
                        stringResource(R.string.phone_v3_youtube_open_failed),
                        AlertTone.WARNING,
                        { youTubeFailed = false },
                        Modifier.testTag("youtube_open_failed"),
                    )
                }
            }
        }
    }
}

/** Wordmark and network state. No greeting or date filler. */
@Composable
private fun HomeHeader(state: HomeUiState) {
    Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier
                .widthIn(max = PhoneContentMaxWidth)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = PhoneTheme.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InnovaWordmark(Modifier.weight(1f).semantics { heading() })
            val online = state.network?.online
            if (online != null) {
                StatusPill(
                    stringResource(if (online) com.innova.drive.core.design.R.string.innova_network_online else com.innova.drive.core.design.R.string.innova_network_offline),
                    if (online) AlertTone.SUCCESS else AlertTone.WARNING,
                )
            }
        }
    }
}

/**
 * Vehicle status, the screen's lead: a tone dot, "Araç bağlı" in 28 sp, the motion line, and two text actions
 * (car screen preview, compatibility). No icon well, no button pair.
 */
@Composable
private fun CarStatus(state: HomeUiState, onOpenCarPreview: () -> Unit, onOpenCompat: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val safety = state.safety
    val connected = safety?.carConnected == true
    Column(modifier.fillMaxWidth().padding(top = InnovaTheme.spacing.m).testTag("home_car_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (connected) colors.success else colors.textTertiary))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(
                when {
                    safety == null -> stringResource(R.string.phone_status_reading)
                    connected -> motionLabel(safety.motion)
                    else -> stringResource(R.string.phone_car_not_connected_detail)
                },
                style = PhoneTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        Text(
            stringResource(if (connected) R.string.phone_car_connected else R.string.phone_car_not_connected),
            style = PhoneTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        // Text actions aligned with the title (each button's own 8 dp inset is pulled back).
        Row(Modifier.offset(x = -InnovaTheme.spacing.s), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
            QuietButton(
                stringResource(R.string.phone_home_car_screen),
                onOpenCarPreview,
                icon = PhoneIcons.AdvancedScreen,
                modifier = Modifier.testTag("car_preview_button"),
            )
            QuietButton(
                stringResource(R.string.phone_home_compat_short),
                onOpenCompat,
                icon = PhoneIcons.Compatibility,
                modifier = Modifier.testTag("home_compat_link"),
            )
        }
    }
}

@Composable
private fun SummaryColumn(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier) {
        Text(title, style = PhoneTheme.typography.caption, color = InnovaTheme.colors.textSecondary)
        Spacer(Modifier.height(InnovaTheme.spacing.xxs))
        content()
    }
}

@Composable
private fun CardError(error: AppError, onRetry: () -> Unit, onGrantLocation: () -> Unit) {
    PhoneErrorCard(error, onRetry = onRetry, onGrantLocation = onGrantLocation, compact = true)
}

@Composable
private fun FuelSummary(state: UiState<FuelSummary>, onRetry: () -> Unit, onGrantLocation: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val title = (state as? UiState.Ready)?.data?.let { stringResource(R.string.phone_home_fuel_cheapest, fuelTypeLabel(it.fuelType)) }
        ?: stringResource(R.string.phone_home_fuel)
    SummaryColumn(title, modifier.testTag("home_fuel_card")) {
        when (state) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> CardError(state.error, onRetry, onGrantLocation)
            is UiState.Ready -> {
                val s = state.data
                val price = s.cheapestPrice
                val station = s.cheapest
                if (price == null || station == null) {
                    Text(
                        stringResource(if (s.stationCount == 0) R.string.phone_home_fuel_none else R.string.phone_home_fuel_no_price, fuelTypeLabel(s.fuelType)),
                        style = PhoneTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                } else {
                    val number = formatPriceNumber(price.pricePerLiter)
                    val full = priceText(price.pricePerLiter)
                    HeroFigure(number, Modifier.fillMaxWidth(), unit = full.removePrefix(number).trim().ifEmpty { null })
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    Text(station.name, style = PhoneTheme.typography.bodySmall, color = colors.textPrimary)
                    Text(
                        "${distanceText(station.distanceMeters)} · ${priceKindLabel(price.kind)}",
                        style = PhoneTheme.typography.caption,
                        color = colors.textTertiary,
                    )
                }
                val prov = state.provenance
                if (state.staleError != null && prov != null) {
                    StaleDataCaption(prov.fetchedAt, Modifier.padding(top = InnovaTheme.spacing.s))
                }
            }
        }
    }
}

@Composable
private fun WeatherSummary(state: UiState<WeatherReport>, onRetry: () -> Unit, onGrantLocation: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    SummaryColumn(stringResource(R.string.phone_home_weather), modifier.testTag("home_weather_card")) {
        when (state) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> CardError(state.error, onRetry, onGrantLocation)
            is UiState.Ready -> {
                val w = state.data
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeroFigure(stringResource(R.string.phone_temp_c, w.current.temperatureC.roundToInt()), Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(InnovaTheme.spacing.m))
                    Icon(weatherIcon(w.current.condition, w.current.isDay), null, tint = colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.icon))
                }
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                Text(weatherLabel(w.current.condition), style = PhoneTheme.typography.bodySmall, color = colors.textPrimary)
                w.placeName?.let {
                    Text(it, style = PhoneTheme.typography.caption, color = colors.textTertiary)
                }
                if (w.risk.icing >= RoadRiskLevel.MODERATE) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    StatusPill(stringResource(R.string.phone_home_icing_risk), AlertTone.WARNING)
                }
                val prov = state.provenance
                if (state.staleError != null && prov != null) {
                    StaleDataCaption(prov.fetchedAt, Modifier.padding(top = InnovaTheme.spacing.s))
                }
            }
        }
    }
}

/** "Arabam nerede?": a flat block (bare parking glyph, saved time, note) with a text action, only when a spot is saved. */
@Composable
private fun ParkedCarCard(parked: ParkedLocation, onWalk: (ParkedLocation) -> Boolean, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val zone = LocalPhoneZone.current
    val now = LocalPhoneClock.current.instant()
    var failed by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(top = InnovaTheme.spacing.m).phoneCard().padding(horizontal = InnovaTheme.spacing.l).testTag("home_parked_card")) {
        Row(Modifier.padding(top = InnovaTheme.spacing.l), verticalAlignment = Alignment.Top) {
            RowIcon(PhoneIcons.Parking, tint = colors.textSecondary)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.phone_v3_parked_title),
                    style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                parked.note?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(note, style = PhoneTheme.typography.bodySmall, color = colors.textPrimary, modifier = Modifier.testTag("home_parked_note"))
                }
                Text(
                    stringResource(R.string.phone_v3_parked_saved, relativeTimeText(parked.savedAt, now, zone), formatTime(parked.savedAt, zone)),
                    style = PhoneTheme.typography.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.testTag("home_parked_time"),
                )
                GhostButton(
                    stringResource(R.string.phone_v3_parked_walk),
                    { failed = !onWalk(parked) },
                    icon = PhoneIcons.Walk,
                    modifier = Modifier.offset(x = -InnovaTheme.spacing.s).testTag("home_parked_walk"),
                )
                if (failed) {
                    Text(
                        stringResource(R.string.phone_v3_parked_walk_failed),
                        style = PhoneTheme.typography.bodySmall,
                        color = colors.danger,
                        modifier = Modifier.testTag("home_parked_walk_failed"),
                    )
                }
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
    }
}
