package com.innova.drive.data.weather

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.fetchJson
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class OpenMeteoResponse(
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int = 0,
    val timezone: String? = null,
    val current: OpenMeteoCurrent? = null,
    val hourly: OpenMeteoHourly? = null,
    val daily: OpenMeteoDaily? = null,
)

@Serializable
data class OpenMeteoCurrent(
    val time: Long,
    @SerialName("temperature_2m") val temperature: Double? = null,
    @SerialName("apparent_temperature") val apparentTemperature: Double? = null,
    @SerialName("relative_humidity_2m") val humidity: Double? = null,
    val precipitation: Double? = null,
    val rain: Double? = null,
    val snowfall: Double? = null,
    @SerialName("weather_code") val weatherCode: Int? = null,
    val visibility: Double? = null,
    @SerialName("wind_speed_10m") val windSpeed: Double? = null,
    @SerialName("wind_gusts_10m") val windGusts: Double? = null,
    @SerialName("is_day") val isDay: Int? = null,
)

@Serializable
data class OpenMeteoHourly(
    val time: List<Long> = emptyList(),
    @SerialName("temperature_2m") val temperature: List<Double?> = emptyList(),
    @SerialName("precipitation_probability") val precipitationProbability: List<Int?> = emptyList(),
    val precipitation: List<Double?> = emptyList(),
    val snowfall: List<Double?> = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
    val visibility: List<Double?> = emptyList(),
    @SerialName("relative_humidity_2m") val humidity: List<Double?> = emptyList(),
)

@Serializable
data class OpenMeteoDaily(
    val time: List<Long> = emptyList(),
    val sunrise: List<Long?> = emptyList(),
    val sunset: List<Long?> = emptyList(),
)

data class OpenMeteoConfig(val baseUrl: HttpUrl = "https://api.open-meteo.com/".toHttpUrl())

/** Open-Meteo forecast client (no key). Query documented in docs/API_RESEARCH.md §1. */
class OpenMeteoClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: OpenMeteoConfig = OpenMeteoConfig(),
) {
    fun url(at: GeoPoint): HttpUrl = config.baseUrl.newBuilder()
        .addPathSegments("v1/forecast")
        .addQueryParameter("latitude", String.format(Locale.US, "%.4f", at.latitude))
        .addQueryParameter("longitude", String.format(Locale.US, "%.4f", at.longitude))
        .addQueryParameter("current", CURRENT)
        .addQueryParameter("hourly", HOURLY)
        .addQueryParameter("daily", "sunrise,sunset")
        .addQueryParameter("timezone", "auto")
        .addQueryParameter("timeformat", "unixtime")
        .addQueryParameter("past_hours", "3")
        .addQueryParameter("forecast_hours", "12")
        .addQueryParameter("forecast_days", "1")
        .build()

    suspend fun forecast(at: GeoPoint): OpenMeteoResponse =
        okHttp.fetchJson(Request.Builder().url(url(at)).build(), json, OpenMeteoResponse.serializer())

    private companion object {
        const val CURRENT = "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,rain,snowfall," +
            "weather_code,visibility,wind_speed_10m,wind_gusts_10m,is_day"
        const val HOURLY = "temperature_2m,precipitation_probability,precipitation,snowfall,weather_code,visibility,relative_humidity_2m"
    }
}
