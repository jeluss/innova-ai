package com.innova.drive.data.weather

import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.WeatherCondition

/** Machine-readable reason codes in [RoadRiskEstimate.reasons]; UI maps them to `weather_risk_*` strings. */
object RoadRiskReason {
    const val ICING_FREEZING_RAIN = "ICING_FREEZING_RAIN"
    const val ICING_WET_NEAR_FREEZING = "ICING_WET_NEAR_FREEZING"
    const val ICING_SNOW = "ICING_SNOW"
    const val ICING_HUMID_COLD_NIGHT = "ICING_HUMID_COLD_NIGHT"
    const val ICING_FORECAST_WET_FREEZE = "ICING_FORECAST_WET_FREEZE"
    const val ICING_NEAR_FREEZING = "ICING_NEAR_FREEZING"
    const val FOG_DENSE = "FOG_DENSE"
    const val FOG = "FOG"
    const val FOG_REDUCED_VISIBILITY = "FOG_REDUCED_VISIBILITY"
    const val FOG_REPORTED = "FOG_REPORTED"
    const val WIND_STORM_GUSTS = "WIND_STORM_GUSTS"
    const val WIND_STRONG_GUSTS = "WIND_STRONG_GUSTS"
    const val WIND_GUSTS = "WIND_GUSTS"
    const val PRECIP_THUNDERSTORM = "PRECIP_THUNDERSTORM"
    const val PRECIP_HEAVY_RAIN = "PRECIP_HEAVY_RAIN"
    const val PRECIP_HEAVY_SNOW = "PRECIP_HEAVY_SNOW"
    const val PRECIP_MODERATE = "PRECIP_MODERATE"
    const val PRECIP_HEAVY_FORECAST = "PRECIP_HEAVY_FORECAST"

    val ALL = listOf(
        ICING_FREEZING_RAIN, ICING_WET_NEAR_FREEZING, ICING_SNOW, ICING_HUMID_COLD_NIGHT, ICING_FORECAST_WET_FREEZE,
        ICING_NEAR_FREEZING, FOG_DENSE, FOG, FOG_REDUCED_VISIBILITY, FOG_REPORTED, WIND_STORM_GUSTS, WIND_STRONG_GUSTS,
        WIND_GUSTS, PRECIP_THUNDERSTORM, PRECIP_HEAVY_RAIN, PRECIP_HEAVY_SNOW, PRECIP_MODERATE, PRECIP_HEAVY_FORECAST,
    )
}

/**
 * Heuristic, *estimated* road-surface risk from forecast data (no road sensors are used). Pure and
 * deterministic. Thresholds:
 * - Icing HIGH: freezing rain/drizzle now or in the next 3 h; or air temperature ≤ 1 °C with precipitation now,
 *   in the last 3 h (≥ 0.2 mm) or likely in the next 3 h (≥ 0.2 mm, probability ≥ 50 %); or snow at ≤ 1 °C.
 *   MODERATE: ≤ 3 °C with humidity ≥ 90 % at night (hoar frost / black ice), or wet now/recently and the
 *   next 3 h drop to ≤ 1 °C. LOW: ≤ 1 °C and dry.
 * - Fog: visibility < 200 m HIGH, < 500 m MODERATE, < 1000 m LOW; WMO fog code without visibility → MODERATE.
 * - Wind (gusts): ≥ 90 km/h HIGH, ≥ 70 MODERATE, ≥ 50 LOW.
 * - Heavy precipitation: thunderstorm, WMO heavy rain/snow, ≥ 7.6 mm/h rain or ≥ 2 cm/h snow → HIGH;
 *   ≥ 2.5 mm/h or ≥ 0.5 cm/h → MODERATE; ≥ 7.6 mm/h forecast in the next 3 h with ≥ 50 % → MODERATE.
 */
object RoadRiskEstimator {

    data class Input(
        val temperatureC: Double,
        val humidityPercent: Int?,
        val isDay: Boolean,
        val visibilityMeters: Double?,
        val windGustKmh: Double?,
        val condition: WeatherCondition,
        /** Precipitation of the current hour (mm/h). */
        val currentHourPrecipitationMm: Double?,
        /** Snowfall of the current hour (cm/h). */
        val currentHourSnowfallCm: Double?,
        /** Sum over the previous 3 hours. */
        val recentPrecipitationMm: Double,
        val recentSnowfallCm: Double,
        /** Forecast for the next ~3 hours. */
        val next: List<HourlyForecast>,
    )

    private const val WET_MM = 0.2
    private const val LIKELY_PERCENT = 50

    fun estimate(i: Input): RoadRiskEstimate {
        val reasons = mutableListOf<String>()
        val icing = icing(i, reasons)
        val fog = fog(i, reasons)
        val wind = wind(i, reasons)
        val precip = precipitation(i, reasons)
        return RoadRiskEstimate(icing = icing, fog = fog, wind = wind, heavyPrecipitation = precip, reasons = reasons)
    }

    private fun icing(i: Input, reasons: MutableList<String>): RoadRiskLevel {
        val t = i.temperatureC
        val freezingNow = i.condition == WeatherCondition.FREEZING_RAIN
        val freezingSoon = i.next.any { it.condition == WeatherCondition.FREEZING_RAIN && likely(it) }
        if (freezingNow || freezingSoon) {
            reasons += RoadRiskReason.ICING_FREEZING_RAIN
            return RoadRiskLevel.HIGH
        }
        val precipNow = (i.currentHourPrecipitationMm ?: 0.0) > 0.0 || i.condition.isPrecipitation()
        val wetRecently = i.recentPrecipitationMm >= WET_MM
        val wetSoon = i.next.any { (it.precipitationMm ?: 0.0) >= WET_MM && likely(it) }
        val snowing = (i.currentHourSnowfallCm ?: 0.0) > 0.0 || i.recentSnowfallCm > 0.0 ||
            i.condition == WeatherCondition.SNOW || i.condition == WeatherCondition.HEAVY_SNOW
        if (t <= 1.0 && snowing) {
            reasons += RoadRiskReason.ICING_SNOW
            return RoadRiskLevel.HIGH
        }
        if (t <= 1.0 && (precipNow || wetRecently || wetSoon)) {
            reasons += RoadRiskReason.ICING_WET_NEAR_FREEZING
            return RoadRiskLevel.HIGH
        }
        if (t <= 3.0 && (i.humidityPercent ?: 0) >= 90 && !i.isDay) {
            reasons += RoadRiskReason.ICING_HUMID_COLD_NIGHT
            return RoadRiskLevel.MODERATE
        }
        val coldSoon = i.next.any { it.temperatureC <= 1.0 }
        if ((precipNow || wetRecently) && coldSoon) {
            reasons += RoadRiskReason.ICING_FORECAST_WET_FREEZE
            return RoadRiskLevel.MODERATE
        }
        if (t <= 1.0) {
            reasons += RoadRiskReason.ICING_NEAR_FREEZING
            return RoadRiskLevel.LOW
        }
        return RoadRiskLevel.NONE
    }

    private fun fog(i: Input, reasons: MutableList<String>): RoadRiskLevel {
        val v = i.visibilityMeters
        return when {
            v != null && v < 200 -> RoadRiskLevel.HIGH.also { reasons += RoadRiskReason.FOG_DENSE }
            v != null && v < 500 -> RoadRiskLevel.MODERATE.also { reasons += RoadRiskReason.FOG }
            v != null && v < 1000 -> RoadRiskLevel.LOW.also { reasons += RoadRiskReason.FOG_REDUCED_VISIBILITY }
            v == null && i.condition == WeatherCondition.FOG -> RoadRiskLevel.MODERATE.also { reasons += RoadRiskReason.FOG_REPORTED }
            else -> RoadRiskLevel.NONE
        }
    }

    private fun wind(i: Input, reasons: MutableList<String>): RoadRiskLevel {
        val g = i.windGustKmh ?: return RoadRiskLevel.NONE
        return when {
            g >= 90 -> RoadRiskLevel.HIGH.also { reasons += RoadRiskReason.WIND_STORM_GUSTS }
            g >= 70 -> RoadRiskLevel.MODERATE.also { reasons += RoadRiskReason.WIND_STRONG_GUSTS }
            g >= 50 -> RoadRiskLevel.LOW.also { reasons += RoadRiskReason.WIND_GUSTS }
            else -> RoadRiskLevel.NONE
        }
    }

    private fun precipitation(i: Input, reasons: MutableList<String>): RoadRiskLevel {
        val rain = i.currentHourPrecipitationMm ?: 0.0
        val snow = i.currentHourSnowfallCm ?: 0.0
        return when {
            i.condition == WeatherCondition.THUNDERSTORM -> RoadRiskLevel.HIGH.also { reasons += RoadRiskReason.PRECIP_THUNDERSTORM }
            i.condition == WeatherCondition.HEAVY_SNOW || snow >= 2.0 -> RoadRiskLevel.HIGH.also { reasons += RoadRiskReason.PRECIP_HEAVY_SNOW }
            i.condition == WeatherCondition.HEAVY_RAIN || rain >= 7.6 -> RoadRiskLevel.HIGH.also { reasons += RoadRiskReason.PRECIP_HEAVY_RAIN }
            rain >= 2.5 || snow >= 0.5 -> RoadRiskLevel.MODERATE.also { reasons += RoadRiskReason.PRECIP_MODERATE }
            i.next.any { (it.precipitationMm ?: 0.0) >= 7.6 && likely(it) } ->
                RoadRiskLevel.MODERATE.also { reasons += RoadRiskReason.PRECIP_HEAVY_FORECAST }
            else -> RoadRiskLevel.NONE
        }
    }

    /** Unknown probability counts as likely only if the model still forecasts an amount. */
    private fun likely(h: HourlyForecast) = (h.precipitationProbabilityPercent ?: LIKELY_PERCENT) >= LIKELY_PERCENT

    private fun WeatherCondition.isPrecipitation() = this in setOf(
        WeatherCondition.DRIZZLE, WeatherCondition.RAIN, WeatherCondition.HEAVY_RAIN, WeatherCondition.FREEZING_RAIN,
        WeatherCondition.SNOW, WeatherCondition.HEAVY_SNOW, WeatherCondition.THUNDERSTORM,
    )
}
