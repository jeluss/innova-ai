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
    )
}

/** Destinations the home screen links to (routes are owned by the nav graph). */
object HomeLinks {
    const val MEDIA = "media"
    const val TRIP = "trip"
    const val KEYS = "settings/keys"
    const val SOURCES = "settings/sources"
    const val DIAGNOSTICS = "settings/diagnostics"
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
) {
    PhoneScreen(
        title = stringResource(R.string.phone_tab_home),
        header = { HomeHeader(state) },
    ) {
        item(key = "car") { CarConnectionCard(state, onOpenCarPreview) }
        item(key = "np_header") { SectionHeader(stringResource(R.string.phone_np_title), Modifier.padding(start = InnovaTheme.spacing.xs, top = InnovaTheme.spacing.s)) }
        item(key = "np") {
            NowPlayingCard(nowPlaying, onPlayPause, onPrevious, onNext, onOpenMedia = { onNavigate(HomeLinks.MEDIA) })
        }
        item(key = "road_header") {
            SectionHeader(
                stringResource(R.string.phone_home_on_the_road),
                Modifier.padding(start = InnovaTheme.spacing.xs, top = InnovaTheme.spacing.s),
                trailingContent = { InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_refresh), onRefresh, Modifier.testTag("home_refresh")) },
            )
        }
        item(key = "road") {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                FuelSummaryCard(state.fuel, onRefresh, onGrantLocation, Modifier.weight(1f).fillMaxHeight())
                WeatherSummaryCard(state.weather, onRefresh, onGrantLocation, Modifier.weight(1f).fillMaxHeight())
            }
        }
        item(key = "traffic") { traffic() }
        item(key = "links") {
            SettingsGroup(stringResource(R.string.phone_home_shortcuts)) {
                ListRow(stringResource(R.string.phone_trip_title), subtitle = stringResource(R.string.phone_home_trip_sub), leading = { RowIcon(InnovaIcons.Trip) }, showChevron = true, onClick = { onNavigate(HomeLinks.TRIP) })
                GroupDivider()
                ListRow(stringResource(R.string.phone_sources_title), subtitle = stringResource(R.string.phone_home_sources_sub), leading = { RowIcon(PhoneIcons.VideoLibrary) }, showChevron = true, onClick = { onNavigate(HomeLinks.SOURCES) })
                GroupDivider()
                ListRow(stringResource(R.string.phone_diag_title), subtitle = stringResource(R.string.phone_home_diag_sub), leading = { RowIcon(PhoneIcons.Diagnostics) }, showChevron = true, onClick = { onNavigate(HomeLinks.DIAGNOSTICS) })
            }
        }
    }
}

@Composable
private fun HomeHeader(state: HomeUiState) {
    Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = InnovaTheme.spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InnovaWordmark(Modifier.weight(1f))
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

@Composable
private fun CarConnectionCard(state: HomeUiState, onOpenCarPreview: () -> Unit) {
    val colors = InnovaTheme.colors
    val safety = state.safety
    val connected = safety?.carConnected == true
    Panel(Modifier.fillMaxWidth().testTag("home_car_card"), elevated = connected) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconCircle(InnovaIcons.Car, if (connected) AlertTone.SUCCESS else AlertTone.INFO, size = 48.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.phone_aa_connection), style = InnovaTheme.typography.caption, color = colors.textSecondary)
                Text(
                    stringResource(if (connected) R.string.phone_car_connected else R.string.phone_car_not_connected),
                    style = InnovaTheme.typography.title,
                    color = colors.textPrimary,
                )
            }
            StatusPill(
                stringResource(if (connected) R.string.phone_status_live else R.string.phone_status_waiting),
                if (connected) AlertTone.SUCCESS else AlertTone.INFO,
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        Text(
            when {
                safety == null -> stringResource(R.string.phone_status_reading)
                connected -> stringResource(
                    R.string.phone_car_connected_detail,
                    motionLabel(safety.motion),
                    stringResource(if (safety.carSpeedAvailable) R.string.phone_speed_signal_yes else R.string.phone_speed_signal_no),
                )
                else -> stringResource(R.string.phone_car_not_connected_detail)
            },
            style = InnovaTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        PrimaryButton(
            stringResource(R.string.phone_car_preview_button),
            onOpenCarPreview,
            icon = PhoneIcons.AdvancedScreen,
            modifier = Modifier.fillMaxWidth().testTag("car_preview_button"),
        )
        Text(
            stringResource(R.string.phone_car_preview_hint),
            style = InnovaTheme.typography.caption,
            color = colors.textTertiary,
            modifier = Modifier.padding(top = InnovaTheme.spacing.s),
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
    Panel(modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(InnovaTheme.spacing.m)) {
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
    Text(
        if (error is AppError.PermissionDenied) stringResource(R.string.phone_location_permission_needed) else appErrorMessage(error),
        style = InnovaTheme.typography.bodySmall,
        color = InnovaTheme.colors.textSecondary,
    )
    Spacer(Modifier.height(InnovaTheme.spacing.xs))
    if (error is AppError.PermissionDenied) {
        GhostButton(stringResource(R.string.phone_grant_permission), onGrantLocation)
    } else if (error !is AppError.MissingApiKey) {
        GhostButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), onRetry, icon = InnovaIcons.Refresh)
    }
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
                    Text(priceText(price.pricePerLiter), style = InnovaTheme.typography.headline.copy(fontFeatureSettings = "tnum"), color = colors.textPrimary, maxLines = 1)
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
                        style = InnovaTheme.typography.headline.copy(fontFeatureSettings = "tnum"),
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
