package com.innova.drive.data.weather

import com.innova.drive.core.model.CurrentWeather
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.WeatherReport
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.roundToInt

/** Converts an Open-Meteo response into the domain [WeatherReport]. Pure; [nowMillis] decides past vs future hours. */
object WeatherMapper {
    private const val HOUR_S = 3_600L

    /** @throws IllegalArgumentException when mandatory fields are missing (mapped to AppError.Parse). */
    fun toReport(r: OpenMeteoResponse, at: GeoPoint, placeName: String?, nowMillis: Long): WeatherReport {
        val c = requireNotNull(r.current) { "current block missing" }
        val temp = requireNotNull(c.temperature) { "current temperature missing" }
        val condition = WmoWeatherCodes.toCondition(c.weatherCode)
        val current = CurrentWeather(
            temperatureC = temp,
            apparentTemperatureC = c.apparentTemperature,
            humidityPercent = c.humidity?.roundToInt(),
            windSpeedKmh = c.windSpeed,
            windGustKmh = c.windGusts,
            precipitationMm = c.precipitation,
            visibilityMeters = c.visibility,
            condition = condition,
            isDay = (c.isDay ?: 1) == 1,
        )

        val nowS = nowMillis / 1000
        val h = r.hourly
        val all: List<IndexedHour> = h?.time?.indices?.mapNotNull { idx ->
            val t = h.temperature.getOrNull(idx) ?: return@mapNotNull null
            IndexedHour(
                startS = h.time[idx],
                humidity = h.humidity.getOrNull(idx),
                forecast = HourlyForecast(
                    time = Instant.ofEpochSecond(h.time[idx]),
                    temperatureC = t,
                    precipitationProbabilityPercent = h.precipitationProbability.getOrNull(idx),
                    precipitationMm = h.precipitation.getOrNull(idx),
                    snowfallCm = h.snowfall.getOrNull(idx),
                    condition = WmoWeatherCodes.toCondition(h.weatherCode.getOrNull(idx)),
                ),
            )
        }.orEmpty()

        // Open-Meteo hourly precipitation/snowfall at time T is the sum over the preceding hour (T-1h, T], so the
        // ongoing hour is the first entry stamped after "now"; the last 3 h are entries stamped in (now-3h, now].
        val currentHour = all.firstOrNull { it.startS > nowS }
        val past = all.filter { it.startS <= nowS && it.startS > nowS - 3 * HOUR_S }
        val next = all.filter { it.startS > nowS && it.startS <= nowS + 3 * HOUR_S }.map { it.forecast }
        val upcoming = all.filter { it.startS + HOUR_S > nowS }.map { it.forecast }.take(12)

        val risk = RoadRiskEstimator.estimate(
            RoadRiskEstimator.Input(
                temperatureC = temp,
                humidityPercent = current.humidityPercent,
                isDay = current.isDay,
                visibilityMeters = c.visibility,
                windGustKmh = c.windGusts,
                condition = condition,
                currentHourPrecipitationMm = maxOfNullable(currentHour?.forecast?.precipitationMm, c.precipitation),
                currentHourSnowfallCm = maxOfNullable(currentHour?.forecast?.snowfallCm, c.snowfall),
                recentPrecipitationMm = past.sumOf { it.forecast.precipitationMm ?: 0.0 },
                recentSnowfallCm = past.sumOf { it.forecast.snowfallCm ?: 0.0 },
                next = next,
            ),
        )

        val offset = ZoneOffset.ofTotalSeconds(r.utcOffsetSeconds.coerceIn(-18 * 3600, 18 * 3600))
        fun localTime(epochS: Long?): LocalTime? = epochS?.let { Instant.ofEpochSecond(it).atOffset(offset).toLocalTime() }
        val d = r.daily
        val dayIndex = d?.time?.indexOfLast { it <= nowS }?.takeIf { it >= 0 } ?: 0

        return WeatherReport(
            placeName = placeName,
            location = at,
            current = current,
            hourly = upcoming,
            sunrise = localTime(d?.sunrise?.getOrNull(dayIndex)),
            sunset = localTime(d?.sunset?.getOrNull(dayIndex)),
            risk = risk,
        )
    }

    private fun maxOfNullable(a: Double?, b: Double?): Double? = when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }

    private class IndexedHour(val startS: Long, val humidity: Double?, val forecast: HourlyForecast)
}
