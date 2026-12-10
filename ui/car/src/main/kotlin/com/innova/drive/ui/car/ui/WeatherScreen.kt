package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.SourceAttribution
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import com.innova.drive.core.design.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.ErrorView
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.SectionHeader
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

/** Weather & road: current, hourly strip, sunrise/sunset, estimated road risk, traffic, trip summary. */
@Composable
internal fun WeatherScreen(state: WeatherScreenState, trip: TripScreenState) {
    val weather by state.weather.collectAsState()
    val traffic by state.traffic.collectAsState()
    val favorites by state.favorites.collectAsState()
    val center by state.center.collectAsState()
    val activeTrip by trip.activeTrip.collectAsState()
    val gutter = InnovaTheme.spacing.m
    when (val w = weather) {
        UiState.Loading -> LoadingSkeleton(Modifier.padding(ScreenPadding), rows = 5)
        is UiState.Failed -> ErrorView(w.error, onRetry = state::refresh)
        is UiState.Ready -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(gutter),
        ) {
            if (w.staleError != null && w.provenance != null) StaleDataCaption(w.provenance!!.fetchedAt, zone = LocalCarZone.current)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                CurrentCard(w.data, Modifier.weight(0.4f).fillMaxHeight())
                RiskCard(w.data.risk, Modifier.weight(0.3f).fillMaxHeight())
                TrafficCard(traffic, favorites, center, state::refresh, Modifier.weight(0.3f).fillMaxHeight())
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                HourlyCard(w.data, Modifier.weight(0.62f).fillMaxHeight())
                Column(Modifier.weight(0.38f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gutter)) {
                    SunCard(w.data.sunrise, w.data.sunset, Modifier.fillMaxWidth())
                    TripSummaryCard(activeTrip, Modifier.fillMaxWidth().weight(1f))
                }
            }
            SourceAttribution(stringResource(com.innova.drive.core.design.R.string.innova_attribution_open_meteo))
        }
    }
}

@Composable
private fun CurrentCard(report: WeatherReport, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val c = report.current
    Panel(modifier) {
        report.placeName?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(InnovaIcons.Places, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(it, style = type.label, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(InnovaTheme.spacing.s))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(conditionIcon(c.condition, c.isDay), null, tint = colors.primary, modifier = Modifier.size(44.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(stringResource(R.string.car_temp_c, c.temperatureC.roundToInt()), style = type.numericLarge, color = colors.textPrimary, maxLines = 1)
        }
        Text(conditionLabel(c.condition), style = type.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        val details = listOfNotNull(
            c.apparentTemperatureC?.let { stringResource(R.string.car_weather_feels, stringResource(R.string.car_temp, it.roundToInt())) },
            c.humidityPercent?.let { stringResource(R.string.car_weather_humidity, it) },
        )
        if (details.isNotEmpty()) {
            Text(details.joinToString(" • "), style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        c.windSpeedKmh?.let {
            Text(stringResource(R.string.car_weather_wind, it.roundToInt().toString()), style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RiskCard(risk: RoadRiskEstimate, modifier: Modifier) {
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
    AlertCard(
        icon = if (risk.icing >= RoadRiskLevel.LOW) InnovaIcons.Snow else if (risk.fog >= RoadRiskLevel.LOW) InnovaIcons.Fog else InnovaIcons.Car,
        title = stringResource(R.string.car_weather_road_risk),
        tone = tone,
        label = stringResource(R.string.car_weather_estimated),
        modifier = modifier,
    ) {
        if (lines.isEmpty()) {
            Text(stringResource(R.string.car_weather_no_risk), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
        } else {
            lines.take(3).forEach { (level, res) ->
                val lineTone = when (level) {
                    RoadRiskLevel.HIGH -> AlertTone.DANGER
                    RoadRiskLevel.MODERATE -> AlertTone.WARNING
                    else -> AlertTone.INFO
                }
                Text(stringResource(res, riskLabel(level)), style = InnovaTheme.typography.bodySmall, color = if (level >= RoadRiskLevel.MODERATE) lineTone.color() else InnovaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Traffic card. No TomTom key (the default) → [KeylessTrafficCard] (Google Maps traffic, Ev/İş routes), never a
 * "key required" error. With a key: TomTom flow + incidents with source and time.
 */
@Composable
private fun TrafficCard(
    state: UiState<TrafficSummary>,
    favorites: List<FavoriteLocation>,
    center: GeoPoint?,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val type = InnovaTheme.typography
    val colors = InnovaTheme.colors
    when (state) {
        UiState.Loading -> Panel(modifier) {
            SectionHeader(stringResource(R.string.car_weather_traffic))
            LoadingSkeleton(rows = 1, withLeading = false)
        }
        is UiState.Failed -> {
            val e = state.error
            if (e is AppError.MissingApiKey || e is AppError.InvalidApiKey) {
                KeylessTrafficCard(
                    favorites = favorites,
                    center = center,
                    modifier = modifier,
                    note = if (e is AppError.InvalidApiKey) stringResource(R.string.car_traffic_invalid_key_note) else null,
                )
            } else {
                AlertCard(InnovaIcons.Traffic, stringResource(R.string.car_weather_traffic), AlertTone.WARNING, modifier, body = appErrorMessage(e), onClick = onRetry)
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
            AlertCard(InnovaIcons.Traffic, congestionLabel(level), tone, modifier) {
                flow?.let {
                    Text(stringResource(R.string.car_weather_traffic_speed, it.currentSpeedKmh, it.freeFlowSpeedKmh), style = type.bodySmall, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val n = state.data.incidents.size
                Text(
                    if (n == 0) stringResource(R.string.car_weather_traffic_no_incidents) else stringResource(R.string.car_weather_traffic_incidents, n),
                    style = type.bodySmall,
                    color = if (n == 0) colors.textSecondary else colors.warning,
                    maxLines = 1,
                )
                state.provenance?.let { p ->
                    Text(
                        stringResource(R.string.car_traffic_source, formatClock(p.fetchedAt, LocalCarZone.current)),
                        style = type.caption,
                        color = if (state.staleError != null) colors.warning else colors.textTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HourlyCard(report: WeatherReport, modifier: Modifier) {
    Panel(modifier, contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        SectionHeader(stringResource(R.string.car_weather_hourly))
        val compact = LocalCarLayout.current.compact
        HourlyStrip(report.hourly, count = if (compact) 6 else 8, large = !compact)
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
                Text(formatClock(h.time, zone), style = type.caption, color = colors.textSecondary)
                val gap = if (large) InnovaTheme.spacing.m else 6.dp
                Spacer(Modifier.height(gap))
                Icon(conditionIcon(h.condition), null, tint = colors.textPrimary, modifier = Modifier.size(if (large) 36.dp else 24.dp))
                Spacer(Modifier.height(gap))
                Text(stringResource(R.string.car_temp, h.temperatureC.roundToInt()), style = if (large) type.title else type.numeric, color = colors.textPrimary)
                val p = h.precipitationProbabilityPercent
                Text(
                    if (p != null && p > 0) stringResource(R.string.car_percent, p) else " ",
                    style = type.caption,
                    color = colors.primary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private val SunFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun SunCard(sunrise: LocalTime?, sunset: LocalTime?, modifier: Modifier) {
    if (sunrise == null && sunset == null) return
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Panel(modifier, contentPadding = PaddingValues(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(InnovaIcons.Sunrise, null, tint = colors.warning, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.car_weather_sunrise), style = type.caption, color = colors.textSecondary, maxLines = 1)
                Text(sunrise?.format(SunFormatter) ?: stringResource(R.string.car_no_value), style = type.numeric, color = colors.textPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.car_weather_sunset), style = type.caption, color = colors.textSecondary, maxLines = 1)
                Text(sunset?.format(SunFormatter) ?: stringResource(R.string.car_no_value), style = type.numeric, color = colors.textPrimary)
            }
        }
    }
}

@Composable
private fun TripSummaryCard(trip: TripStats?, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Panel(modifier, contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        SectionHeader(stringResource(R.string.car_weather_trip))
        if (trip == null) {
            Text(stringResource(R.string.car_weather_no_trip), style = type.bodySmall, color = colors.textTertiary)
        } else {
            Row(Modifier.fillMaxWidth()) {
                MiniStat(stringResource(R.string.car_trip_distance), stringResource(R.string.car_distance_km, oneDecimal(trip.distanceMeters / 1000)), Modifier.weight(1f))
                MiniStat(stringResource(R.string.car_trip_duration), durationText(trip.movingDuration), Modifier.weight(1f))
                MiniStat(stringResource(R.string.car_trip_avg_speed), stringResource(R.string.car_speed_kmh, trip.averageSpeedKmh.roundToInt()), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = InnovaTheme.typography.numeric, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
