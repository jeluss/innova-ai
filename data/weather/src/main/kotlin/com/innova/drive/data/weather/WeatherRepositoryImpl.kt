package com.innova.drive.data.weather

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.core.network.retryTransient
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

/** Raw payload cached per ≈1 km cell (lat/lon rounded to 0.01°). */
@Serializable
data class CachedWeather(val response: OpenMeteoResponse, val placeName: String?)

@Singleton
class WeatherRepositoryImpl @Inject constructor(
    private val client: OpenMeteoClient,
    private val geocoder: ReverseGeocoder,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : WeatherRepository {

    override suspend fun weather(at: GeoPoint, forceRefresh: Boolean): DataResult<WeatherReport> {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val ttl = if (lowData) TTL_LOW_DATA_MS else TTL_MS
        val cell = String.format(Locale.US, "%.2f,%.2f", at.latitude, at.longitude)
        return cachedFetch(
            cache = cache,
            key = "weather:v1:$cell",
            serializer = CachedWeather.serializer(),
            nowMillis = time.nowMillis(),
            ttlMillis = ttl,
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            maxStaleMillis = MAX_STALE_MS,
            fetch = {
                val response = retryTransient(maxAttempts = 2) { client.forecast(at) }
                CachedWeather(response, placeName(at))
            },
            map = { WeatherMapper.toReport(it.response, at, it.placeName, time.nowMillis()) },
        )
    }

    /** Place label is optional: a geocoding failure never fails the weather request. */
    private suspend fun placeName(at: GeoPoint): String? = try {
        geocoder.reverse(at)?.shortLabel
    } catch (c: CancellationException) {
        throw c
    } catch (_: Throwable) {
        null
    }

    companion object {
        const val SOURCE = "Open-Meteo"
        const val TTL_MS = 15 * 60_000L
        const val TTL_LOW_DATA_MS = 60 * 60_000L
        /** Older forecasts are not shown even as stale data. */
        const val MAX_STALE_MS = 12 * 60 * 60_000L
    }
}
