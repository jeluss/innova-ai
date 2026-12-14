package com.innova.drive.ui.phone.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.isGoldenHour
import com.innova.drive.core.design.components.sceneFor
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneClock
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.common.weatherIcon
import com.innova.drive.ui.phone.common.weatherLabel
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.PhoneCard
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.PhoneWeatherCard
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.StatusPill
import java.time.LocalTime
import kotlin.math.roundToInt

/** Sky scene for a report at the current local time (golden hour near sunrise/sunset). */
@Composable
internal fun sceneOf(w: WeatherReport) = sceneFor(
    w.current.condition,
    w.current.isDay,
    isGoldenHour(LocalTime.now(LocalPhoneClock.current.withZone(LocalPhoneZone.current)), w.sunrise, w.sunset),
)

/** Day at [t] by the report's sunrise/sunset; day when unknown. */
internal fun isDayAt(t: LocalTime, w: WeatherReport): Boolean {
    val rise = w.sunrise ?: return true
    val set = w.sunset ?: return true
    return !t.isBefore(rise) && t.isBefore(set)
}

@Composable
fun WeatherRoute(onBack: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.loadIfNeeded()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    WeatherScreen(state.weather, onBack, onRetry = { viewModel.refresh() }, onGrantLocation = { PhoneIntents.openAppSettings(context) })
}

@Composable
fun WeatherScreen(weather: UiState<WeatherReport>, onBack: () -> Unit, onRetry: () -> Unit, onGrantLocation: () -> Unit) {
    val colors = InnovaTheme.colors
    PhoneScreen(title = stringResource(R.string.phone_weather_title), onBack = onBack) {
        when (weather) {
            UiState.Loading -> item(key = "loading") { InlineLoading(Modifier.padding(vertical = 16.dp)) }
            is UiState.Failed -> item(key = "error") { PhoneErrorCard(weather.error, onRetry = onRetry, onGrantLocation = onGrantLocation) }
            is UiState.Ready -> {
                val w = weather.data
                val c = w.current
                item(key = "now") {
                    PhoneWeatherCard(
                        scene = sceneOf(w),
                        condition = c.condition,
                        isDay = c.isDay,
                        temperature = stringResource(R.string.phone_temp_c, c.temperatureC.roundToInt()),
                        conditionLabel = weatherLabel(c.condition),
                        place = w.placeName,
                        onClick = onRetry,
                        detail = c.apparentTemperatureC?.let { stringResource(R.string.phone_weather_feels, stringResource(R.string.phone_temp_c, it.roundToInt())) },
                    )
                }
                item(key = "details") {
                    val parts = listOfNotNull(
                        c.humidityPercent?.let { stringResource(R.string.phone_weather_humidity, it) },
                        c.windSpeedKmh?.let { stringResource(R.string.phone_weather_wind, it.roundToInt().toString()) },
                    )
                    if (parts.isNotEmpty() || w.risk.icing >= RoadRiskLevel.MODERATE) {
                        PhoneCard(Modifier.padding(top = 12.dp).testTag("weather_details")) {
                            if (parts.isNotEmpty()) Text(parts.joinToString("   ·   "), style = PhoneTheme.typography.body, color = colors.textPrimary)
                            if (w.risk.icing >= RoadRiskLevel.MODERATE) {
                                Spacer(Modifier.height(8.dp))
                                StatusPill(stringResource(R.string.phone_home_icing_risk), AlertTone.WARNING)
                            }
                        }
                    }
                }
                if (w.hourly.isNotEmpty()) {
                    item(key = "hourly_title") { SectionTitle(stringResource(R.string.phone_weather_hourly)) }
                    item(key = "hourly") {
                        val zone = LocalPhoneZone.current
                        val now = LocalPhoneClock.current.instant()
                        val hours = w.hourly.filter { it.time >= now.minusSeconds(3_600) }.take(12)
                        PhoneCard(Modifier.testTag("weather_hourly")) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                hours.forEach { h ->
                                    Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(formatTime(h.time, zone), style = PhoneTheme.typography.caption, color = colors.textSecondary)
                                        Spacer(Modifier.height(6.dp))
                                        Icon(weatherIcon(h.condition, isDayAt(h.time.atZone(zone).toLocalTime(), w)), null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            stringResource(R.string.phone_temp_c, h.temperatureC.roundToInt()),
                                            style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                                            color = colors.textPrimary,
                                        )
                                        h.precipitationProbabilityPercent?.takeIf { it >= 20 }?.let {
                                            Text("%$it", style = PhoneTheme.typography.caption, color = colors.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
