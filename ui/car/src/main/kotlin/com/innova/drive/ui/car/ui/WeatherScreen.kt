package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.glassPanel
import com.innova.drive.core.design.components.LocalGlass
import com.innova.drive.core.design.components.LineEdge
import com.innova.drive.core.design.components.hairlineEdge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.ErrorView
import com.innova.drive.core.design.components.GhostButton
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.TripScreenState
import com.innova.drive.ui.car.state.WeatherScreenState
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Weather & road, flat: current conditions large on the left, road risk and traffic as blocks on the right, then the
 * hourly strip (the screen's one filled surface), sun times and the trip summary. Scrolls on short panels.
 */
@Composable
internal fun WeatherScreen(state: WeatherScreenState, trip: TripScreenState) {
    val weather by state.weather.collectAsState()
    val traffic by state.traffic.collectAsState()
    val favorites by state.favorites.collectAsState()
    val center by state.center.collectAsState()
    val activeTrip by trip.activeTrip.collectAsState()
    when (val w = weather) {
        UiState.Loading -> LoadingSkeleton(Modifier.padding(ScreenPadding), rows = 4)
        is UiState.Failed -> ErrorView(w.error, onRetry = state::refresh)
        is UiState.Ready -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val twoColumns = maxWidth >= 640.dp
            val hourCount = if (maxWidth < 700.dp) 5 else if (maxWidth < 1100.dp) 7 else 9
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(GroupGap),
            ) {
                if (w.staleError != null && w.provenance != null) StaleDataCaption(w.provenance!!.fetchedAt, zone = LocalCarZone.current)
                val glass = LocalGlass.current
                // v5: the current conditions stand on the sky; everything else sits in glass cards.
                val card = if (glass) Modifier.glassPanel().padding(InnovaTheme.spacing.l) else Modifier
                val road: @Composable (Modifier) -> Unit = { m ->
                    Column(m.then(card), verticalArrangement = Arrangement.spacedBy(GroupGap)) {
                        RiskBlock(w.data.risk)
                        TrafficBlock(traffic, favorites, center, state::refresh)
                    }
                }
                if (twoColumns) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GroupGap * 2)) {
                        CurrentBlock(w.data, Modifier.weight(0.45f))
                        road(Modifier.weight(0.55f))
                    }
                } else {
                    CurrentBlock(w.data, Modifier.fillMaxWidth())
                    road(Modifier.fillMaxWidth())
                }
                if (w.data.hourly.isNotEmpty()) {
                    // An open band between hairlines, not a card.
                    Column(if (glass) Modifier.fillMaxWidth().then(card) else Modifier.fillMaxWidth().hairlineEdge(LineEdge.TOP).hairlineEdge(LineEdge.BOTTOM).padding(vertical = InnovaTheme.spacing.l)) {
                        GroupLabel(stringResource(R.string.car_weather_hourly))
                        HourlyStrip(w.data.hourly, count = hourCount, large = true)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (glass) GroupGap else GroupGap * 2)) {
                    SunBlock(w.data.sunrise, w.data.sunset, Modifier.weight(1f).then(card))
                    TripSummaryBlock(activeTrip, Modifier.weight(1f).then(card))
                }
            }
        }
    }
}

@Composable
private fun CurrentBlock(report: WeatherReport, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val c = report.current
    // v5 on the sky: a much larger, lighter temperature (regular tier only; compact keeps the v4 size).
    val big = LocalGlass.current && !InnovaTheme.sizes.compact
    val tempStyle = if (big) {
        type.numericHero.copy(fontSize = type.numericHero.fontSize * 1.6f, lineHeight = type.numericHero.lineHeight * 1.5f, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraLight)
    } else {
        type.numericHero
    }
    Column(modifier) {
        report.placeName?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(InnovaIcons.Places, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(InnovaTheme.spacing.xs))
                Text(it, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(conditionIcon(c.condition, c.isDay), null, tint = colors.textSecondary, modifier = Modifier.size(if (big) 64.dp else 56.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Text(stringResource(R.string.car_temp_c, c.temperatureC.roundToInt()), style = tempStyle, color = colors.textPrimary, maxLines = 1, softWrap = false)
        }
        Text(conditionLabel(c.condition), style = type.title.copy(fontWeight = type.body.fontWeight), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        c.apparentTemperatureC?.let { BlockLine(stringResource(R.string.car_weather_feels, stringResource(R.string.car_temp, it.roundToInt()))) }
        c.humidityPercent?.let { BlockLine(stringResource(R.string.car_weather_humidity, it)) }
        c.windSpeedKmh?.let { BlockLine(stringResource(R.string.car_weather_wind, it.roundToInt().toString())) }
    }
}

@Composable
private fun RiskBlock(risk: RoadRiskEstimate) {
    val lines = listOf(
        risk.icing to R.string.car_weather_risk_icing,
        risk.fog to R.string.car_weather_risk_fog,
        risk.heavyPrecipitation to R.string.car_weather_risk_precip,
        risk.wind to R.string.car_weather_risk_wind,
    ).filter { it.first > RoadRiskLevel.NONE }.sortedByDescending { it.first.ordinal }
    val top = lines.firstOrNull()?.first ?: RoadRiskLevel.NONE
    val tone = when (top) {
        RoadRiskLevel.HIGH -> AlertTone.DANGER
        RoadRiskLevel.MODERATE -> AlertTone.WARNING
        RoadRiskLevel.LOW -> AlertTone.INFO
        RoadRiskLevel.NONE -> AlertTone.SUCCESS
    }
    InfoBlock(
        icon = if (risk.icing >= RoadRiskLevel.LOW) InnovaIcons.Snow else if (risk.fog >= RoadRiskLevel.LOW) InnovaIcons.Fog else InnovaIcons.Car,
        title = stringResource(R.string.car_weather_road_risk),
        tint = tone.color(),
    ) {
        if (lines.isEmpty()) {
            BlockLine(stringResource(R.string.car_weather_no_risk))
        } else {
            lines.take(3).forEach { (level, res) ->
                val color = when (level) {
                    RoadRiskLevel.HIGH -> AlertTone.DANGER.color()
                    RoadRiskLevel.MODERATE -> AlertTone.WARNING.color()
                    else -> InnovaTheme.colors.textSecondary
                }
                Text(stringResource(res, riskLabel(level)), style = InnovaTheme.typography.body, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Traffic block. No TomTom key (the default) → nothing here (live traffic is the Trafik section), never a
 * "key required" error. With a key: TomTom flow + incidents.
 */
@Composable
private fun TrafficBlock(
    state: UiState<TrafficSummary>,
    favorites: List<FavoriteLocation>,
    center: GeoPoint?,
    onRetry: () -> Unit,
) {
    val type = InnovaTheme.typography
    val colors = InnovaTheme.colors
    when (state) {
        UiState.Loading -> InfoBlock(InnovaIcons.Traffic, stringResource(R.string.car_weather_traffic)) {
            LoadingSkeleton(rows = 1, withLeading = false)
        }
        is UiState.Failed -> {
            val e = state.error
            if (e is AppError.MissingApiKey || e is AppError.InvalidApiKey) {
                // No key: live traffic lives in the Trafik section (Waze map); nothing to show here.
                Unit
            } else {
                InfoBlock(InnovaIcons.Traffic, stringResource(R.string.car_weather_traffic), tint = colors.warning) {
                    BlockLine(appErrorMessage(e))
                    GhostButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = onRetry, icon = InnovaIcons.Refresh)
                }
            }
        }
        is UiState.Ready -> {
            val flow = state.data.flow
            val level = flow?.congestion ?: CongestionLevel.UNKNOWN
            val tone = when (level) {
                CongestionLevel.FREE, CongestionLevel.LIGHT -> AlertTone.SUCCESS
                CongestionLevel.MODERATE -> AlertTone.WARNING
                CongestionLevel.HEAVY, CongestionLevel.STANDSTILL -> AlertTone.DANGER
                CongestionLevel.UNKNOWN -> AlertTone.INFO
            }
            InfoBlock(InnovaIcons.Traffic, congestionLabel(level), tint = tone.color()) {
                flow?.let { BlockLine(stringResource(R.string.car_weather_traffic_speed, it.currentSpeedKmh, it.freeFlowSpeedKmh)) }
                val n = state.data.incidents.size
                Text(
                    if (n == 0) stringResource(R.string.car_weather_traffic_no_incidents) else stringResource(R.string.car_weather_traffic_incidents, n),
                    style = type.bodySmall,
                    color = if (n == 0) colors.textSecondary else colors.warning,
                    maxLines = 1,
                )
                // Time only when the figures are old (refresh failed): that is the one stamp a driver can use.
                val p = state.provenance
                if (state.staleError != null && p != null) StaleDataCaption(p.fetchedAt, zone = LocalCarZone.current)
            }
        }
    }
}

/** Evenly spaced hourly forecast columns: time, condition icon, temperature, precipitation chance. */
@Composable
internal fun HourlyStrip(hourly: List<HourlyForecast>, count: Int, modifier: Modifier = Modifier, large: Boolean = false) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val zone = LocalCarZone.current
    Row(modifier.fillMaxWidth()) {
        hourly.take(count).forEach { h ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatClock(h.time, zone), style = type.bodySmall, color = colors.textSecondary, maxLines = 1, softWrap = false)
                val gap = if (large) InnovaTheme.spacing.s else 6.dp
                Spacer(Modifier.height(gap))
                Icon(conditionIcon(h.condition), null, tint = colors.textSecondary, modifier = Modifier.size(if (large) 36.dp else 28.dp))
                Spacer(Modifier.height(gap))
                Text(stringResource(R.string.car_temp, h.temperatureC.roundToInt()), style = type.numeric.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textPrimary, maxLines = 1, softWrap = false)
                val p = h.precipitationProbabilityPercent
                Text(
                    if (p != null && p > 0) stringResource(R.string.car_percent, p) else " ",
                    style = type.caption,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

private val SunFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun SunBlock(sunrise: LocalTime?, sunset: LocalTime?, modifier: Modifier) {
    if (sunrise == null && sunset == null) {
        Spacer(modifier)
        return
    }
    InfoBlock(InnovaIcons.Sunrise, stringResource(R.string.car_weather_sunrise) + " · " + stringResource(R.string.car_weather_sunset), modifier, tint = InnovaTheme.colors.textSecondary) {
        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xl)) {
            Text(sunrise?.format(SunFormatter) ?: stringResource(R.string.car_no_value), style = InnovaTheme.typography.numeric, color = InnovaTheme.colors.textPrimary)
            Text(sunset?.format(SunFormatter) ?: stringResource(R.string.car_no_value), style = InnovaTheme.typography.numeric, color = InnovaTheme.colors.textPrimary)
        }
    }
}

@Composable
private fun TripSummaryBlock(trip: TripStats?, modifier: Modifier) {
    InfoBlock(InnovaIcons.Trip, stringResource(R.string.car_weather_trip), modifier) {
        if (trip == null) {
            BlockLine(stringResource(R.string.car_weather_no_trip))
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l)) {
                Stat(stringResource(R.string.car_trip_distance), stringResource(R.string.car_distance_km, oneDecimal(trip.distanceMeters / 1000)), Modifier.weight(1f))
                Stat(stringResource(R.string.car_trip_duration), durationText(trip.movingDuration), Modifier.weight(1f))
            }
        }
    }
}
