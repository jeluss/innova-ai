package com.innova.drive.core.model

import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

enum class WeatherCondition {
    CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, HEAVY_RAIN, FREEZING_RAIN, SNOW, HEAVY_SNOW, THUNDERSTORM, UNKNOWN
}

data class CurrentWeather(
    val temperatureC: Double,
    val apparentTemperatureC: Double?,
    val humidityPercent: Int?,
    val windSpeedKmh: Double?,
    val windGustKmh: Double?,
    val precipitationMm: Double?,
    val visibilityMeters: Double?,
    val condition: WeatherCondition,
    val isDay: Boolean,
)

data class HourlyForecast(
    val time: Instant,
    val temperatureC: Double,
    val precipitationProbabilityPercent: Int?,
    val precipitationMm: Double?,
    val snowfallCm: Double?,
    val condition: WeatherCondition,
)

enum class RoadRiskLevel { NONE, LOW, MODERATE, HIGH }

/**
 * Estimated (not measured) road surface risk. UI must label as "tahmini".
 */
data class RoadRiskEstimate(
    val icing: RoadRiskLevel,
    val fog: RoadRiskLevel,
    val wind: RoadRiskLevel,
    val heavyPrecipitation: RoadRiskLevel,
    /** Machine-readable reasons, UI maps to strings. */
    val reasons: List<String>,
)

data class WeatherReport(
    val placeName: String?,
    val location: GeoPoint,
    val current: CurrentWeather,
    val hourly: List<HourlyForecast>,
    val sunrise: LocalTime?,
    val sunset: LocalTime?,
    val risk: RoadRiskEstimate,
)

interface WeatherRepository {
    suspend fun weather(at: GeoPoint, forceRefresh: Boolean = false): DataResult<WeatherReport>

    /** Cache-first stream (see [PlacesRepository.observeNearby]). */
    fun observeWeather(at: GeoPoint, forceRefresh: Boolean = false): Flow<DataResult<WeatherReport>> =
        flow { emit(weather(at, forceRefresh)) }
}
