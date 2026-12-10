package com.innova.drive.ui.phone.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import com.innova.drive.ui.phone.components.PhoneContentMaxWidth
import com.innova.drive.core.design.components.InnovaIconButton
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.common.relativeTimeText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.GhostButton
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaWordmark
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SectionHeader
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.components.TintedIconCircle
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.traffic.HomeTrafficRoute
import com.innova.drive.ui.phone.traffic.TrafficLinks
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.motionLabel
import com.innova.drive.ui.phone.common.priceKindLabel
import com.innova.drive.ui.phone.common.priceText
import com.innova.drive.ui.phone.common.weatherIcon
import com.innova.drive.ui.phone.common.weatherLabel
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.media.NowPlayingCard
import com.innova.drive.ui.phone.common.LocalPhoneClock
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.dayPartOf
import com.innova.drive.ui.phone.common.formatWeekdayDate
import com.innova.drive.ui.phone.common.greetingText
import com.innova.drive.ui.phone.components.HeroHeader
import com.innova.drive.ui.phone.components.HeroPanel
import com.innova.drive.ui.phone.components.MetricBlock
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.QuickTileGrid
import com.innova.drive.ui.phone.components.QuickTileSpec
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.enterMotion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

@Composable
fun HomeRoute(
    playback: CarPlayback,
    onOpenCarPreview: () -> Unit,
    onNavigate: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val np by playback.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.loadIfNeeded()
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
    )
}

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
}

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
) {
    PhoneScreen(
        title = stringResource(R.string.phone_tab_home),
        header = { HomeHeader(state) },
    ) {
        item(key = "car") { CarConnectionCard(state, onOpenCarPreview, onOpenCompat = { onNavigate(HomeLinks.COMPAT) }, Modifier.enterMotion(0)) }
        state.parked?.let { parked ->
            item(key = "parked") { ParkedCarCard(parked, onWalkToCar, Modifier.enterMotion(1)) }
        }
        item(key = "np_header") { SectionTitle(stringResource(R.string.phone_np_title)) }
        item(key = "np") {
            NowPlayingCard(nowPlaying, onPlayPause, onPrevious, onNext, onOpenMedia = { onNavigate(HomeLinks.MEDIA) }, modifier = Modifier.enterMotion(1))
        }
        item(key = "road_header") {
            SectionTitle(
                stringResource(R.string.phone_home_on_the_road),
                trailing = { InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_refresh), onRefresh, Modifier.testTag("home_refresh")) },
            )
        }
        item(key = "road") {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).enterMotion(2), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                FuelSummaryCard(state.fuel, onRefresh, onGrantLocation, Modifier.weight(1f).fillMaxHeight())
                WeatherSummaryCard(state.weather, onRefresh, onGrantLocation, Modifier.weight(1f).fillMaxHeight())
            }
        }
        item(key = "traffic") { traffic() }
        item(key = "tiles_header") { SectionTitle(stringResource(R.string.phone_v3_home_quick)) }
        item(key = "tiles") {
            QuickTileGrid(
                listOf(
                    QuickTileSpec("pharmacy", InnovaIcons.Pharmacy, stringResource(R.string.phone_v3_pharmacy_title), stringResource(R.string.phone_v3_tile_pharmacy_sub), AlertTone.SUCCESS) { onNavigate(HomeLinks.PHARMACY) },
                    QuickTileSpec("earthquakes", PhoneIcons.Earthquake, stringResource(R.string.phone_v3_quake_title), stringResource(R.string.phone_v3_tile_quake_sub), AlertTone.WARNING) { onNavigate(HomeLinks.EARTHQUAKES) },
                    QuickTileSpec("toll", PhoneIcons.Toll, stringResource(R.string.phone_toll_title), stringResource(R.string.phone_toll_tile_sub)) { onNavigate(HomeLinks.TOLL) },
                    QuickTileSpec("trip", InnovaIcons.Trip, stringResource(R.string.phone_trip_title), stringResource(R.string.phone_home_trip_sub)) { onNavigate(HomeLinks.TRIP) },
                    QuickTileSpec("sources", PhoneIcons.VideoLibrary, stringResource(R.string.phone_sources_title), stringResource(R.string.phone_v3_tile_sources_sub)) { onNavigate(HomeLinks.SOURCES) },
                    QuickTileSpec("compat", PhoneIcons.Compatibility, stringResource(R.string.phone_v3_compat_title), stringResource(R.string.phone_v3_tile_compat_sub)) { onNavigate(HomeLinks.COMPAT) },
                    QuickTileSpec("diagnostics", PhoneIcons.Diagnostics, stringResource(R.string.phone_diag_title), stringResource(R.string.phone_home_diag_sub)) { onNavigate(HomeLinks.DIAGNOSTICS) },
                ),
                tileModifier = { Modifier.testTag("tile_${it.key}") },
            )
        }
    }
}

@Composable
private fun HomeHeader(state: HomeUiState) {
    val zone = LocalPhoneZone.current
    val now = LocalPhoneClock.current.instant()
    Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = PhoneContentMaxWidth)
                .fillMaxWidth()
                .padding(start = InnovaTheme.spacing.l, end = InnovaTheme.spacing.l, top = InnovaTheme.spacing.m, bottom = InnovaTheme.spacing.s),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                InnovaWordmark(Modifier.weight(1f))
                val online = state.network?.online
                if (online != null) {
                    StatusPill(
                        stringResource(if (online) com.innova.drive.core.design.R.string.innova_network_online else com.innova.drive.core.design.R.string.innova_network_offline),
                        if (online) AlertTone.SUCCESS else AlertTone.WARNING,
                    )
                }
            }
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Text(
                greetingText(dayPartOf(now, zone)),
                style = InnovaTheme.typography.headline.copy(fontWeight = FontWeight.SemiBold),
                color = InnovaTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() }.testTag("home_greeting"),
            )
            Text(formatWeekdayDate(now, zone), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun CarConnectionCard(state: HomeUiState, onOpenCarPreview: () -> Unit, onOpenCompat: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val safety = state.safety
    val connected = safety?.carConnected == true
    HeroPanel(modifier.testTag("home_car_card"), accent = if (connected) colors.success else colors.primary) {
        HeroHeader(
            icon = InnovaIcons.Car,
            tone = if (connected) AlertTone.SUCCESS else AlertTone.INFO,
            eyebrow = stringResource(R.string.phone_aa_connection),
            title = stringResource(if (connected) R.string.phone_car_connected else R.string.phone_car_not_connected),
            trailing = {
                StatusPill(
                    stringResource(if (connected) R.string.phone_status_live else R.string.phone_status_waiting),
                    if (connected) AlertTone.SUCCESS else AlertTone.INFO,
                )
            },
        )
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        if (connected && safety != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l)) {
                MetricBlock(stringResource(R.string.phone_v3_home_motion), motionLabel(safety.motion), Modifier.weight(1f))
                MetricBlock(
                    stringResource(R.string.phone_v3_home_speed_signal),
                    stringResource(if (safety.carSpeedAvailable) R.string.phone_v3_available else R.string.phone_v3_unavailable),
                    Modifier.weight(1f),
                    valueColor = if (safety.carSpeedAvailable) colors.success else colors.warning,
                )
            }
        } else {
            Text(
                if (safety == null) stringResource(R.string.phone_status_reading) else stringResource(R.string.phone_car_not_connected_detail),
                style = InnovaTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        PrimaryButton(
            stringResource(R.string.phone_car_preview_button),
            onOpenCarPreview,
            icon = PhoneIcons.AdvancedScreen,
            modifier = Modifier.fillMaxWidth().testTag("car_preview_button"),
        )
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        GhostButton(
            stringResource(R.string.phone_v3_home_media_only_link),
            onOpenCompat,
            icon = PhoneIcons.Compatibility,
            modifier = Modifier.fillMaxWidth().testTag("home_compat_link"),
        )
    }
}

@Composable
private fun SummaryCardFrame(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Panel(modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(InnovaTheme.spacing.m + InnovaTheme.spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = InnovaTheme.colors.primary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(title, style = InnovaTheme.typography.label, color = InnovaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        content()
    }
}

@Composable
private fun CardError(error: AppError, onRetry: () -> Unit, onGrantLocation: () -> Unit) {
    PhoneErrorCard(error, onRetry = onRetry, onGrantLocation = onGrantLocation, compact = true)
}

@Composable
private fun FuelSummaryCard(state: UiState<FuelSummary>, onRetry: () -> Unit, onGrantLocation: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    SummaryCardFrame(InnovaIcons.Fuel, stringResource(R.string.phone_home_fuel), modifier.testTag("home_fuel_card")) {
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
                        style = InnovaTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                } else {
                    Text(stringResource(R.string.phone_home_fuel_cheapest, fuelTypeLabel(s.fuelType)), style = InnovaTheme.typography.caption, color = colors.textSecondary)
                    Text(priceText(price.pricePerLiter), style = InnovaTheme.typography.headline.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1)
                    Text(station.name, style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(distanceText(station.distanceMeters), style = InnovaTheme.typography.caption, color = colors.textSecondary)
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    InfoPill(priceKindLabel(price.kind))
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
private fun WeatherSummaryCard(state: UiState<WeatherReport>, onRetry: () -> Unit, onGrantLocation: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    SummaryCardFrame(InnovaIcons.Weather, stringResource(R.string.phone_home_weather), modifier.testTag("home_weather_card")) {
        when (state) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> CardError(state.error, onRetry, onGrantLocation)
            is UiState.Ready -> {
                val w = state.data
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.phone_temp_c, w.current.temperatureC.roundToInt()),
                        style = InnovaTheme.typography.headline.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.s))
                    Icon(weatherIcon(w.current.condition, w.current.isDay), null, tint = colors.primary, modifier = Modifier.size(InnovaTheme.sizes.icon))
                }
                Text(weatherLabel(w.current.condition), style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                w.placeName?.let { Text(it, style = InnovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (w.risk.icing >= RoadRiskLevel.MODERATE) {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    InfoPill(stringResource(R.string.phone_home_icing_risk), color = colors.warning)
                }
                val prov = state.provenance
                if (state.staleError != null && prov != null) {
                    StaleDataCaption(prov.fetchedAt, Modifier.padding(top = InnovaTheme.spacing.s))
                }
            }
        }
    }
}

/** "Arabam nerede?": shown only when a parking spot was saved (manually or on Android Auto disconnect). */
@Composable
private fun ParkedCarCard(parked: ParkedLocation, onWalk: (ParkedLocation) -> Boolean, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val zone = LocalPhoneZone.current
    val now = LocalPhoneClock.current.instant()
    var failed by rememberSaveable { mutableStateOf(false) }
    Panel(modifier.fillMaxWidth().testTag("home_parked_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconCircle(PhoneIcons.Parking, AlertTone.INFO, size = 44.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.phone_v3_parked_title),
                    style = InnovaTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.phone_v3_parked_saved, relativeTimeText(parked.savedAt, now, zone), formatTime(parked.savedAt, zone)),
                    style = InnovaTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.testTag("home_parked_time"),
                )
            }
        }
        parked.note?.takeIf { it.isNotBlank() }?.let { note ->
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            Text(note, style = InnovaTheme.typography.body, color = colors.textPrimary, modifier = Modifier.testTag("home_parked_note"))
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        PrimaryButton(
            stringResource(R.string.phone_v3_parked_walk),
            { failed = !onWalk(parked) },
            icon = PhoneIcons.Walk,
            modifier = Modifier.fillMaxWidth().testTag("home_parked_walk"),
        )
        if (failed) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            Text(
                stringResource(R.string.phone_v3_parked_walk_failed),
                style = InnovaTheme.typography.bodySmall,
                color = colors.danger,
                modifier = Modifier.testTag("home_parked_walk_failed"),
            )
        }
    }
}
