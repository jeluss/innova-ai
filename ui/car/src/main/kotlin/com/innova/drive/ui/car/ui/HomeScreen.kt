package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SpeedLimitSign
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.components.ThinProgressBar
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.PriceKind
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
import com.innova.drive.ui.car.state.SpeedSign
import com.innova.drive.ui.car.state.videoLockReason
import kotlin.math.roundToInt

/**
 * Home: calm and content-first. A media hero (the only filled surface), a glance column (speed limit when known,
 * temperature + condition, best fuel price) and one dock of large icon-over-label shortcuts. Nothing is boxed; the
 * dock shows as many shortcuts as fit at full size and the rest live behind "Tümü". Temperature is not repeated in
 * the status bar on this screen.
 */
@Composable
internal fun HomeScreen(holders: CarStateHolders, playback: CarPlayback, nav: CarNavState) {
    val safety by holders.safety.collectAsState()
    val videoAllowed = videoLockReason(safety, LocalDisplayTarget.current) == null
    if (nav.allAppsOpen) {
        AllAppsScreen(allShortcuts(nav, videoAllowed))
        return
    }
    val playbackState by playback.state.collectAsState()
    val weather by holders.weather.weather.collectAsState()
    val bestFuel by holders.home.bestFuel.collectAsState()
    val signs = remember(holders) { holders.speedLimit.signs() }
    val sign by signs.collectAsState(initial = null)
    val shortcuts = dockShortcuts(nav, videoAllowed)
    val gap = InnovaTheme.spacing.l

    BoxWithConstraints(Modifier.fillMaxSize().padding(ScreenPadding)) {
        val heroWeight = when {
            maxWidth < 640.dp -> 0.56f
            maxWidth < 1000.dp -> 0.6f
            maxWidth >= 1500.dp -> 0.55f
            else -> 0.64f
        }
        val dashboard: @Composable (Modifier) -> Unit = { m ->
            Row(m, horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                MediaHero(
                    state = playbackState,
                    playback = playback,
                    onOpen = { nav.openNowPlaying() },
                    onOpenRadio = { nav.openMedia(MediaTab.RADIO) },
                    modifier = Modifier.weight(heroWeight).fillMaxHeight(),
                )
                GlanceColumn(
                    weather = weather,
                    fuel = bestFuel,
                    sign = sign,
                    onWeather = { nav.open(CarSection.WEATHER) },
                    onFuel = { nav.open(CarSection.FUEL) },
                    onRetryWeather = holders.weather::refresh,
                    onRetryFuel = holders.home::refresh,
                    modifier = Modifier.weight(1f - heroWeight).fillMaxHeight(),
                )
            }
        }
        val dockHeight = com.innova.drive.core.design.components.LauncherTileHeightCar
        if (maxHeight - dockHeight - gap < MinDashboardHeight) {
            // Very small canvases (e.g. 640×360 dp at 320 dpi): the dashboard fills the viewport, the dock is one
            // scroll / focus step below. Nothing is shrunk or truncated.
            val viewport = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
                dashboard(Modifier.fillMaxWidth().height(viewport))
                ShortcutDock(shortcuts, onAll = { nav.allAppsOpen = true })
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                dashboard(Modifier.weight(1f).fillMaxWidth())
                ShortcutDock(shortcuts, onAll = { nav.allAppsOpen = true })
            }
        }
    }
}

private val MinDashboardHeight = 176.dp

// ---------------- Media hero ----------------

@Composable
private fun MediaHero(
    state: PlaybackUiState,
    playback: CarPlayback,
    onOpen: () -> Unit,
    onOpenRadio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    if (!state.hasMedia) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().clip(shape).background(colors.surface, shape).padding(InnovaTheme.spacing.xl).testTag("home_hero"),
                verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeroIconWell()
                    Spacer(Modifier.width(InnovaTheme.spacing.l))
                    Text(
                        stringResource(R.string.car_np_nothing),
                        style = InnovaTheme.typography.title,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PrimaryButton(stringResource(R.string.car_home_open_radio), onOpenRadio, icon = InnovaIcons.Radio)
                if (state.unavailable) {
                    Text(stringResource(R.string.car_media_service_unavailable), style = InnovaTheme.typography.bodySmall, color = colors.warning, maxLines = 2)
                }
            }
        }
        return
    }
    val lowData = LocalLowDataMode.current
    val source = remember { MutableInteractionSource() }
    BoxWithConstraints(modifier) {
        val pad = if (maxHeight < 240.dp) InnovaTheme.spacing.l else InnovaTheme.spacing.xl
        val innerW = maxWidth - pad * 2
        val innerH = maxHeight - pad * 2
        val big = innerH >= 260.dp
        val transportH = if (big) InnovaTheme.sizes.primaryControl else InnovaTheme.sizes.minTouch
        // Large heroes: square artwork beside the text (at least 280 dp left for title and controls). The surface
        // hugs its content and is centred, so a tall slot does not become an empty box.
        val sideArt = minOf(innerH, innerW * 0.5f, innerW - InnovaTheme.spacing.xl - 280.dp)
        val sideBySide = sideArt >= 200.dp
        val art: @Composable (Dp) -> Unit = { size ->
            Box {
                Artwork(
                    model = if (lowData) null else state.artworkUri,
                    contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                    fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                    modifier = Modifier.size(size),
                    cornerRadius = InnovaTheme.shapes.medium,
                )
                if (state.isLive) LiveBadge(Modifier.align(Alignment.TopStart).padding(InnovaTheme.spacing.s))
            }
        }
        val transport: @Composable (Modifier) -> Unit = { m ->
            TransportControls(
                isPlaying = state.isPlaying,
                onPlayPause = playback::togglePlayPause,
                onPrevious = playback::previous,
                onNext = playback::next,
                canPrevious = state.canSkipPrevious,
                canNext = state.canSkipNext,
                loading = state.isBuffering,
                compact = !big,
                spacing = InnovaTheme.spacing.m,
                modifier = m,
            )
        }
        val surface = Modifier
            .clip(shape)
            .innovaClickable(shape = shape, baseColor = colors.surface, interactionSource = source, onClick = onOpen)
            .testTag("home_hero")
        if (sideBySide) {
            Box(surface.align(Alignment.Center).fillMaxWidth().height(sideArt + pad * 2)) {
                Row(Modifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically) {
                    art(sideArt)
                    Spacer(Modifier.width(InnovaTheme.spacing.xl))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xl)) {
                        HeroText(state, large = big)
                        transport(Modifier)
                    }
                }
                HeroProgress(state)
            }
        } else {
            val artSize = (innerH - transportH - InnovaTheme.spacing.m).coerceIn(56.dp, minOf(120.dp, innerW * 0.3f))
            Box(surface.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(pad), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        art(artSize)
                        Spacer(Modifier.width(InnovaTheme.spacing.l))
                        HeroText(state, large = false, modifier = Modifier.weight(1f))
                    }
                    transport(Modifier.fillMaxWidth())
                }
                HeroProgress(state)
            }
        }
    }
}

/** Thin progress line along the hero's bottom edge (not for live streams). */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.HeroProgress(state: PlaybackUiState) {
    if (!state.isLive && state.durationMs > 0) {
        ThinProgressBar(
            state.positionMs.toFloat() / state.durationMs,
            Modifier.align(Alignment.BottomCenter).padding(horizontal = InnovaTheme.spacing.l).padding(bottom = 6.dp),
        )
    }
}

@Composable
private fun HeroText(state: PlaybackUiState, large: Boolean, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Column(modifier) {
        Text(
            state.title.orEmpty(),
            style = if (large) type.headline else type.titleSmall,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        state.subtitle?.let {
            Text(it, style = type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        state.error?.let { err ->
            Text(streamErrorMessage(err), style = type.bodySmall, color = colors.warning, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HeroIconWell() {
    Box(
        Modifier
            .size(64.dp)
            .clip(RoundedCornerShape(InnovaTheme.shapes.large))
            .background(InnovaTheme.colors.surfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        Icon(InnovaIcons.Media, null, tint = InnovaTheme.colors.primary, modifier = Modifier.size(32.dp))
    }
}

// ---------------- Glance ----------------

@Composable
private fun GlanceColumn(
    weather: UiState<WeatherReport>,
    fuel: UiState<BestFuel>,
    sign: SpeedSign?,
    onWeather: () -> Unit,
    onFuel: () -> Unit,
    onRetryWeather: () -> Unit,
    onRetryFuel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        // Narrow glance column (CN7 under Android Auto's own rail): the condition goes under the temperature.
        val stacked = maxWidth < (if (sign != null) 280.dp else 220.dp)
        // Very short dashboards (640×360 dp class): the station line yields its row to the price.
        val stationLine = maxHeight >= 220.dp
        val shortRisk = maxWidth < 360.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l, Alignment.CenterVertically)) {
            WeatherGlance(weather, sign, stacked = stacked, shortRisk = shortRisk, onClick = onWeather, onRetry = onRetryWeather)
            FuelGlance(fuel, stationLine = stationLine, onClick = onFuel, onRetry = onRetryFuel)
        }
    }
}

@Composable
private fun GlanceItem(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    Box(
        modifier
            .fillMaxWidth()
            .innovaClickable(shape = shape, onClick = onClick)
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xs),
    ) { content() }
}

/** Temperature + condition (+ road risk when at least moderate), with the speed-limit roundel when one is known. */
@Composable
private fun WeatherGlance(state: UiState<WeatherReport>, sign: SpeedSign?, stacked: Boolean, shortRisk: Boolean, onClick: () -> Unit, onRetry: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Speed limit: only composed when a limit is known; never speed cameras.
        if (sign != null) {
            Box(Modifier.padding(start = InnovaTheme.spacing.s).testTag("speed_limit")) { SpeedLimitSign(sign.kmh, size = 68.dp) }
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        }
        when (state) {
            UiState.Loading -> GlanceSkeleton(Modifier.weight(1f))
            is UiState.Failed -> GlanceError(appErrorMessage(state.error), onRetry, Modifier.weight(1f))
            is UiState.Ready -> GlanceItem(onClick, Modifier.weight(1f).testTag("home_weather")) {
                val report = state.data
                val risk = topRisk(report.risk, short = shortRisk)
                val temp: @Composable () -> Unit = {
                    Text(
                        stringResource(R.string.car_temp, report.current.temperatureC.roundToInt()),
                        style = type.display,
                        color = colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                val condition: @Composable () -> Unit = {
                    Text(conditionLabel(report.current.condition), style = type.body, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (risk != null) {
                        Text(risk.first, style = type.bodySmall, color = risk.second.color(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Column {
                    if (stacked) {
                        temp()
                        condition()
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            temp()
                            Spacer(Modifier.width(InnovaTheme.spacing.m))
                            Column(Modifier.weight(1f)) { condition() }
                        }
                    }
                    if (state.staleError != null && state.provenance != null) {
                        StaleDataCaption(state.provenance!!.fetchedAt, zone = LocalCarZone.current, offline = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun FuelGlance(state: UiState<BestFuel>, stationLine: Boolean, onClick: () -> Unit, onRetry: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    when (state) {
        UiState.Loading -> GlanceSkeleton(Modifier.fillMaxWidth())
        is UiState.Failed -> GlanceError(appErrorMessage(state.error), onRetry, Modifier.fillMaxWidth())
        is UiState.Ready -> GlanceItem(onClick, Modifier.testTag("home_fuel")) {
            val best = state.data
            val station = best.station
            val price = best.price
            Column {
                Text(
                    stringResource(R.string.car_home_best_fuel, fuelTypeLabel(best.fuelType)),
                    style = type.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    station == null -> Text(stringResource(R.string.car_fuel_no_stations), style = type.body, color = colors.textSecondary, maxLines = 2)
                    price == null -> Text(stringResource(R.string.car_fuel_no_price), style = type.body, color = colors.textSecondary, maxLines = 1)
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            priceText(price.pricePerLiter),
                            style = type.numeric.copy(fontSize = type.headline.fontSize * 1.25f, lineHeight = type.headline.lineHeight * 1.2f),
                            color = colors.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.width(InnovaTheme.spacing.m))
                        // Station prices carry their time; averages say what they are (never passed off as this station's).
                        if (price.kind == PriceKind.STATION) {
                            Text(updatedText(price.updatedAt), style = type.caption, color = colors.textTertiary, maxLines = 1, softWrap = false)
                        } else {
                            InfoPill(priceKindLabel(price.kind))
                        }
                    }
                }
                if (station != null && stationLine) {
                    Text(
                        stringResource(R.string.car_home_station_line, station.name, distanceText(station.distanceMeters).replace(' ', '\u00A0')),
                        style = type.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.staleError != null && state.provenance != null) {
                    StaleDataCaption(state.provenance!!.fetchedAt, zone = LocalCarZone.current)
                }
            }
        }
    }
}

/** Quiet placeholder while a glance value loads (no spinner, no "Yükleniyor" text). */
@Composable
private fun GlanceSkeleton(modifier: Modifier = Modifier) {
    val block = InnovaTheme.colors.surface
    val label = stringResource(com.innova.drive.core.design.R.string.innova_loading)
    Column(
        modifier.padding(horizontal = InnovaTheme.spacing.s).semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
    ) {
        Box(Modifier.width(140.dp).height(40.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block))
        Box(Modifier.width(96.dp).height(18.dp).clip(RoundedCornerShape(InnovaTheme.shapes.small)).background(block))
    }
}

/** One quiet error line with a retry button (glance items, small blocks). */
@Composable
internal fun GlanceError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Row(modifier.padding(start = InnovaTheme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
        Icon(InnovaIcons.Warning, null, tint = colors.warning, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(message, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        InnovaIconButton(
            icon = InnovaIcons.Refresh,
            contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_retry),
            onClick = onRetry,
            tint = colors.textSecondary,
        )
    }
}

/** Highest road risk as (label, tone), or null when nothing is at least moderate. */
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
    // Short form: hazard name only; the colour carries the level.
    return (if (short) stringResource(shortRes) else stringResource(res, riskLabel(level))) to tone
}
