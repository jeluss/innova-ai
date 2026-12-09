package com.innova.drive.data.weather

import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.WeatherCondition
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadRiskEstimatorTest {
    private fun input(
        temp: Double = 10.0,
        humidity: Int? = 60,
        isDay: Boolean = true,
        visibility: Double? = 30_000.0,
        gust: Double? = 10.0,
        condition: WeatherCondition = WeatherCondition.CLEAR,
        hourPrecip: Double? = 0.0,
        hourSnow: Double? = 0.0,
        recentPrecip: Double = 0.0,
        recentSnow: Double = 0.0,
        next: List<HourlyForecast> = emptyList(),
    ) = RoadRiskEstimator.Input(temp, humidity, isDay, visibility, gust, condition, hourPrecip, hourSnow, recentPrecip, recentSnow, next)

    private fun hour(temp: Double = 5.0, precip: Double? = 0.0, prob: Int? = 0, condition: WeatherCondition = WeatherCondition.CLOUDY) =
        HourlyForecast(Instant.EPOCH, temp, prob, precip, 0.0, condition)

    @Test fun benignWeatherHasNoRisk() {
        val r = RoadRiskEstimator.estimate(input())
        assertEquals(RoadRiskLevel.NONE, r.icing)
        assertEquals(RoadRiskLevel.NONE, r.fog)
        assertEquals(RoadRiskLevel.NONE, r.wind)
        assertEquals(RoadRiskLevel.NONE, r.heavyPrecipitation)
        assertTrue(r.reasons.isEmpty())
    }

    @Test fun freezingRainIsHighIcing() {
        val r = RoadRiskEstimator.estimate(input(temp = 0.5, condition = WeatherCondition.FREEZING_RAIN))
        assertEquals(RoadRiskLevel.HIGH, r.icing)
        assertTrue(RoadRiskReason.ICING_FREEZING_RAIN in r.reasons)
    }

    @Test fun recentRainAtOneDegreeIsHighIcing() {
        val r = RoadRiskEstimator.estimate(input(temp = 1.0, recentPrecip = 0.6))
        assertEquals(RoadRiskLevel.HIGH, r.icing)
        assertEquals(listOf(RoadRiskReason.ICING_WET_NEAR_FREEZING), r.reasons)
    }

    @Test fun likelyForecastPrecipitationNearFreezingIsHigh() {
        val r = RoadRiskEstimator.estimate(input(temp = 0.0, next = listOf(hour(precip = 0.4, prob = 70))))
        assertEquals(RoadRiskLevel.HIGH, r.icing)
    }

    @Test fun unlikelyForecastPrecipitationNearFreezingIsOnlyLow() {
        val r = RoadRiskEstimator.estimate(input(temp = 0.0, next = listOf(hour(precip = 0.4, prob = 20))))
        assertEquals(RoadRiskLevel.LOW, r.icing)
        assertEquals(listOf(RoadRiskReason.ICING_NEAR_FREEZING), r.reasons)
    }

    @Test fun snowBelowOneDegreeIsHigh() {
        val r = RoadRiskEstimator.estimate(input(temp = -2.0, condition = WeatherCondition.SNOW, hourSnow = 0.3))
        assertEquals(RoadRiskLevel.HIGH, r.icing)
        assertTrue(RoadRiskReason.ICING_SNOW in r.reasons)
    }

    @Test fun humidColdNightIsModerateButNotDuringDay() {
        val night = RoadRiskEstimator.estimate(input(temp = 2.5, humidity = 93, isDay = false))
        assertEquals(RoadRiskLevel.MODERATE, night.icing)
        assertTrue(RoadRiskReason.ICING_HUMID_COLD_NIGHT in night.reasons)
        val day = RoadRiskEstimator.estimate(input(temp = 2.5, humidity = 93, isDay = true))
        assertEquals(RoadRiskLevel.NONE, day.icing)
    }

    @Test fun wetRoadWithFreezeAheadIsModerate() {
        val r = RoadRiskEstimator.estimate(input(temp = 4.0, recentPrecip = 1.0, next = listOf(hour(temp = 0.5))))
        assertEquals(RoadRiskLevel.MODERATE, r.icing)
        assertTrue(RoadRiskReason.ICING_FORECAST_WET_FREEZE in r.reasons)
    }

    @Test fun fogThresholds() {
        assertEquals(RoadRiskLevel.HIGH, RoadRiskEstimator.estimate(input(visibility = 150.0)).fog)
        assertEquals(RoadRiskLevel.MODERATE, RoadRiskEstimator.estimate(input(visibility = 450.0)).fog)
        assertEquals(RoadRiskLevel.LOW, RoadRiskEstimator.estimate(input(visibility = 999.0)).fog)
        assertEquals(RoadRiskLevel.NONE, RoadRiskEstimator.estimate(input(visibility = 1000.0)).fog)
        assertEquals(RoadRiskLevel.MODERATE, RoadRiskEstimator.estimate(input(visibility = null, condition = WeatherCondition.FOG)).fog)
    }

    @Test fun windThresholds() {
        assertEquals(RoadRiskLevel.HIGH, RoadRiskEstimator.estimate(input(gust = 95.0)).wind)
        assertEquals(RoadRiskLevel.MODERATE, RoadRiskEstimator.estimate(input(gust = 72.0)).wind)
        assertEquals(RoadRiskLevel.LOW, RoadRiskEstimator.estimate(input(gust = 50.0)).wind)
        assertEquals(RoadRiskLevel.NONE, RoadRiskEstimator.estimate(input(gust = null)).wind)
    }

    @Test fun precipitationThresholds() {
        assertEquals(RoadRiskLevel.HIGH, RoadRiskEstimator.estimate(input(condition = WeatherCondition.THUNDERSTORM)).heavyPrecipitation)
        assertEquals(RoadRiskLevel.HIGH, RoadRiskEstimator.estimate(input(hourPrecip = 8.0)).heavyPrecipitation)
        assertEquals(RoadRiskLevel.MODERATE, RoadRiskEstimator.estimate(input(hourPrecip = 3.0)).heavyPrecipitation)
        assertEquals(RoadRiskLevel.HIGH, RoadRiskEstimator.estimate(input(temp = -3.0, hourSnow = 2.5)).heavyPrecipitation)
        val forecast = RoadRiskEstimator.estimate(input(next = listOf(hour(precip = 9.0, prob = 80))))
        assertEquals(RoadRiskLevel.MODERATE, forecast.heavyPrecipitation)
        assertTrue(RoadRiskReason.PRECIP_HEAVY_FORECAST in forecast.reasons)
    }

    @Test fun everyReasonHasAStringResource() {
        val xml = java.io.File("src/main/res/values/strings.xml").readText()
        RoadRiskReason.ALL.forEach { assertTrue("missing string for $it", xml.contains("name=\"weather_risk_$it\"")) }
    }

    @Test fun wmoMapping() {
        assertEquals(WeatherCondition.CLEAR, WmoWeatherCodes.toCondition(0))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, WmoWeatherCodes.toCondition(2))
        assertEquals(WeatherCondition.CLOUDY, WmoWeatherCodes.toCondition(3))
        assertEquals(WeatherCondition.FOG, WmoWeatherCodes.toCondition(48))
        assertEquals(WeatherCondition.DRIZZLE, WmoWeatherCodes.toCondition(53))
        assertEquals(WeatherCondition.FREEZING_RAIN, WmoWeatherCodes.toCondition(56))
        assertEquals(WeatherCondition.FREEZING_RAIN, WmoWeatherCodes.toCondition(67))
        assertEquals(WeatherCondition.RAIN, WmoWeatherCodes.toCondition(61))
        assertEquals(WeatherCondition.HEAVY_RAIN, WmoWeatherCodes.toCondition(82))
        assertEquals(WeatherCondition.SNOW, WmoWeatherCodes.toCondition(71))
        assertEquals(WeatherCondition.HEAVY_SNOW, WmoWeatherCodes.toCondition(75))
        assertEquals(WeatherCondition.THUNDERSTORM, WmoWeatherCodes.toCondition(99))
        assertEquals(WeatherCondition.UNKNOWN, WmoWeatherCodes.toCondition(null))
        assertEquals(WeatherCondition.UNKNOWN, WmoWeatherCodes.toCondition(42))
    }
}
