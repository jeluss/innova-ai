package com.innova.drive.data.weather

import com.innova.drive.core.model.WeatherCondition

/** WMO 4677 weather interpretation codes as used by Open-Meteo. */
object WmoWeatherCodes {
    fun toCondition(code: Int?): WeatherCondition = when (code) {
        0, 1 -> WeatherCondition.CLEAR
        2 -> WeatherCondition.PARTLY_CLOUDY
        3 -> WeatherCondition.CLOUDY
        45, 48 -> WeatherCondition.FOG
        51, 53, 55 -> WeatherCondition.DRIZZLE
        56, 57, 66, 67 -> WeatherCondition.FREEZING_RAIN
        61, 63, 80, 81 -> WeatherCondition.RAIN
        65, 82 -> WeatherCondition.HEAVY_RAIN
        71, 73, 77, 85 -> WeatherCondition.SNOW
        75, 86 -> WeatherCondition.HEAVY_SNOW
        95, 96, 99 -> WeatherCondition.THUNDERSTORM
        else -> WeatherCondition.UNKNOWN
    }
}
