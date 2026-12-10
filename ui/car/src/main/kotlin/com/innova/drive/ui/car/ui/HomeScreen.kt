package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.Monogram
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.Seekbar
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.components.TintedIconCircle
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.car.state.BestFuel
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.MediaTab
import kotlin.math.roundToInt

/**
 * Driving dashboard. Glanceable first: now playing (largest), weather + best fuel (+ OSM speed limit when known),
 * then shortcut tiles to every section. Layout adapts to the panel:
 * - regular (800×480 … 1280×720): cards row + one tile row (scrolls horizontally when tiles would get too narrow)
 * - ultra-wide (1920×720): three columns, tiles as a 2-column grid
 * - portrait-ish (~4:3): cards on top, tiles as a 4-column grid below
 * - short (≤ 400 dp tall, high-dpi panels / big insets): the whole dashboard scrolls vertically
 */
@Composable
internal fun HomeScreen(holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    val layout = LocalCarLayout.current
    val playbackState by playback.state.collectAsState()
    val weather by holders.weather.weather.collectAsState()
    val bestFuel by holders.home.bestFuel.collectAsState()
    val signs = remember(holders) { holders.speedLimit.signs() }
    val sign by signs.collectAsState(initial = null)
    val gutter = InnovaTheme.spacing.m
    val shortcuts = homeShortcuts(nav)

    val nowPlaying: @Composable (Modifier) -> Unit = { m ->
        NowPlayingCard(
            state = playbackState,
            playback = playback,
            onOpen = { nav.openNowPlaying() },
            onOpenRadio = { nav.openMedia(MediaTab.RADIO) },
            modifier = m,
        )
    }
    val infoColumn: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(gutter)) {
            sign?.let { SpeedLimitCard(it, Modifier.fillMaxWidth()) }
            WeatherMiniCard(weather, onClick = { nav.open(CarSection.WEATHER) }, onRetry = holders.weather::refresh, modifier = Modifier.weight(1f).fillMaxWidth())
            BestFuelCard(bestFuel, onClick = { nav.open(CarSection.FUEL) }, onRetry = holders.home::refresh, modifier = Modifier.weight(1f).fillMaxWidth())
        }
    }

    when {
        layout.ultraWide -> Row(Modifier.fillMaxSize().padding(ScreenPadding), horizontalArrangement = Arrangement.spacedBy(gutter)) {
            nowPlaying(Modifier.weight(0.42f).fillMaxHeight())
            infoColumn(Modifier.weight(0.26f).fillMaxHeight())
            ShortcutGrid(shortcuts, columns = 2, vertical = false, modifier = Modifier.weight(0.32f).fillMaxHeight())
        }
        layout.portraitish -> Column(Modifier.fillMaxSize().padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(gutter)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                nowPlaying(Modifier.weight(0.58f).fillMaxHeight())
                infoColumn(Modifier.weight(0.42f).fillMaxHeight())
            }
            ShortcutGrid(shortcuts, columns = 4, vertical = layout.tall, modifier = Modifier.fillMaxWidth())
        }
        // Short screens: the dashboard fills the first viewport exactly; shortcuts are one scroll (or focus step) below.
        layout.short -> androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val firstRow = (maxHeight - 20.dp).coerceAtLeast(240.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(gutter),
            ) {
                Row(Modifier.fillMaxWidth().height(firstRow), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                    nowPlaying(Modifier.weight(0.58f).fillMaxHeight())
                    infoColumn(Modifier.weight(0.42f).fillMaxHeight())
                }
                ShortcutRow(shortcuts, vertical = false)
            }
        }
        else -> Column(Modifier.fillMaxSize().padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(gutter)) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                nowPlaying(Modifier.weight(0.58f).fillMaxHeight())
                infoColumn(Modifier.weight(0.42f).fillMaxHeight())
            }
            ShortcutRow(shortcuts, vertical = layout.tall)
        }
    }
}

@Composable
private fun NowPlayingCard(
    state: PlaybackUiState,
    playback: CarPlayback,
    onOpen: () -> Unit,
    onOpenRadio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val layout = LocalCarLayout.current
    val lowData = LocalLowDataMode.current
    if (!state.hasMedia) {
        Panel(modifier, verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconCircle(InnovaIcons.Media, AlertTone.INFO, size = 48.dp)
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.car_home_nothing_playing), style = type.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.car_home_nothing_playing_body), style = type.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(InnovaTheme.spacing.l))
            PrimaryButton(stringResource(R.string.car_home_open_radio), onOpenRadio, icon = InnovaIcons.Radio)
            if (state.unavailable) {
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                Text(stringResource(R.string.car_media_service_unavailable), style = type.caption, color = colors.warning)
            }
        }
        return
    }
    // 800x480 keeps a compact header; 1280x720 has room for board-sized artwork.
    val artSize = when {
        layout.short -> 96.dp
        layout.compact -> 120.dp
        else -> 200.dp
    }
    Panel(modifier, onClick = onOpen, verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                model = if (lowData) null else state.artworkUri,
                contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                modifier = Modifier.size(artSize),
            )
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f)) {
                if (state.isLive) {
                    LiveBadge()
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                }
                Text(state.title.orEmpty(), style = type.title, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                state.subtitle?.let { Text(it, style = type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (!layout.compact && !layout.short) {
                    state.album?.let { Text(it, style = type.bodySmall, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                if (state.isBuffering) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    InlineLoading(text = stringResource(R.string.car_np_buffering))
                }
                state.error?.let { err ->
                    Text(streamErrorMessage(err), style = type.caption, color = colors.warning, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column {
            if (!state.isLive) {
                Seekbar(state.positionMs, state.durationMs, onSeek = playback::seekTo)
            }
            TransportControls(
                isPlaying = state.isPlaying,
                onPlayPause = playback::togglePlayPause,
                onPrevious = playback::previous,
                onNext = playback::next,
                canPrevious = state.canSkipPrevious,
                canNext = state.canSkipNext,
                loading = state.isBuffering,
                compact = true,
                spacing = InnovaTheme.spacing.l,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WeatherMiniCard(state: UiState<WeatherReport>, onClick: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Panel(modifier, onClick = onClick, verticalArrangement = Arrangement.Center, contentPadding = PaddingValues(InnovaTheme.spacing.l)) {
        when (state) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> CardError(appErrorMessage(state.error), onRetry)
            is UiState.Ready -> {
                val report = state.data
                val layout = LocalCarLayout.current
                val risk = topRisk(report.risk, short = layout.short)
                // Short screens: the road-risk pill replaces icon + condition on one line, so it is never clipped.
                val riskInline = layout.short && risk != null
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!riskInline) {
                        Icon(conditionIcon(report.current.condition, report.current.isDay), null, tint = colors.primary, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(InnovaTheme.spacing.m))
                    }
                    Text(
                        stringResource(R.string.car_temp_c, report.current.temperatureC.roundToInt()),
                        style = type.headline.copy(fontSize = type.numericLarge.fontSize * 0.7f, lineHeight = type.numericLarge.lineHeight * 0.7f, fontFeatureSettings = "tnum"),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.m))
                    Column(Modifier.weight(1f)) {
                        if (riskInline) {
                            InfoPill(risk!!.first, color = risk.second.color())
                        } else {
                            Text(conditionLabel(report.current.condition), style = type.bodySmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            report.placeName?.let { Text(it, style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
                if (risk != null && !riskInline) {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    InfoPill(risk.first, color = risk.second.color())
                }
                if (!layout.compact && !layout.short && report.hourly.isNotEmpty()) {
                    Spacer(Modifier.height(InnovaTheme.spacing.l))
                    HourlyStrip(report.hourly, count = 5)
                }
                if (state.staleError != null && state.provenance != null) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    StaleDataCaption(state.provenance!!.fetchedAt, zone = LocalCarZone.current)
                }
            }
        }
    }
}

/** Highest estimated risk as (label, tone), or null when nothing is at least moderate. */
@Composable
internal fun topRisk(risk: RoadRiskEstimate, short: Boolean = false): Pair<String, AlertTone>? {
    val candidates = listOf(
        Triple(risk.icing, R.string.car_weather_risk_icing, R.string.car_risk_name_icing),
        Triple(risk.fog, R.string.car_weather_risk_fog, R.string.car_risk_name_fog),
        Triple(risk.heavyPrecipitation, R.string.car_weather_risk_precip, R.string.car_risk_name_precip),
        Triple(risk.wind, R.string.car_weather_risk_wind, R.string.car_risk_name_wind),
    )
    val (level, res, shortRes) = candidates.maxByOrNull { it.first.ordinal } ?: return null
    if (level < RoadRiskLevel.MODERATE) return null
    val tone = if (level == RoadRiskLevel.HIGH) AlertTone.DANGER else AlertTone.WARNING
    // Short form: hazard name only; the pill colour carries the level.
    return (if (short) stringResource(shortRes) else stringResource(res, riskLabel(level))) to tone
}

@Composable
private fun BestFuelCard(state: UiState<BestFuel>, onClick: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Panel(modifier, onClick = onClick, verticalArrangement = Arrangement.Center) {
        when (state) {
            UiState.Loading -> InlineLoading()
            is UiState.Failed -> CardError(appErrorMessage(state.error), onRetry)
            is UiState.Ready -> {
                val best = state.data
                Text(
                    stringResource(R.string.car_home_best_fuel, fuelTypeLabel(best.fuelType)),
                    style = type.label,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                val station = best.station
                if (station == null) {
                    Text(stringResource(R.string.car_fuel_no_stations), style = type.bodySmall, color = colors.textSecondary)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Monogram(station.brandDisplayName ?: station.name)
                        Spacer(Modifier.width(InnovaTheme.spacing.m))
                        Column(Modifier.weight(1f)) {
                            Text(station.name, style = type.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(distanceText(station.distanceMeters), style = type.caption, color = colors.textSecondary, maxLines = 1)
                        }
                        Spacer(Modifier.width(InnovaTheme.spacing.s))
                        val price = best.price
                        if (price == null) {
                            Text(stringResource(R.string.car_fuel_no_price), style = type.caption, color = colors.textTertiary, maxLines = 1)
                        } else {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(priceText(price.pricePerLiter), style = type.numeric.copy(fontSize = type.title.fontSize), color = colors.textPrimary, maxLines = 1)
                                Text(if (price.kind == com.innova.drive.core.model.PriceKind.STATION) updatedText(price.updatedAt) else priceKindLabel(price.kind), style = type.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (state.staleError != null && state.provenance != null) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    StaleDataCaption(state.provenance!!.fetchedAt, zone = LocalCarZone.current)
                }
            }
        }
    }
}

/** Compact error line with retry for small cards. */
@Composable
internal fun CardError(message: String, onRetry: () -> Unit) {
    val colors = InnovaTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(InnovaIcons.Warning, null, tint = colors.warning, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(message, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        com.innova.drive.core.design.components.InnovaIconButton(
            icon = InnovaIcons.Refresh,
            contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_retry),
            onClick = onRetry,
        )
    }
}
