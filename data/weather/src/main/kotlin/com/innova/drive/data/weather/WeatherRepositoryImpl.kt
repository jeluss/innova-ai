package com.innova.drive.data.weather

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.network.CacheFirstRequest
import com.innova.drive.core.network.CachePolicy
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.Prefetcher
import com.innova.drive.core.network.cacheFirst
import com.innova.drive.core.network.cacheFirstFlow
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.core.network.retryTransient
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable

/** Raw payload cached per ≈1 km cell (lat/lon rounded to 0.01°). */
@Serializable
data class CachedWeather(val response: OpenMeteoResponse, val placeName: String?)

/**
 * Open-Meteo forecast per ≈1 km cell, cache-first: fresh 15 min (60 min in low-data mode); a copy up to 45 min old is
 * shown at once while it is refreshed; on failure a copy up to 12 h old comes back inside [DataResult.Error.cached].
 * The forecast and the place name (Nominatim, cached per cell) are fetched in parallel.
 */
@Singleton
class WeatherRepositoryImpl @Inject constructor(
    private val client: OpenMeteoClient,
    private val geocoder: ReverseGeocoder,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : WeatherRepository, Prefetcher {
    internal var graceMs: Long = CachePolicy.DEFAULT_GRACE_MS

    override suspend fun weather(at: GeoPoint, forceRefresh: Boolean): DataResult<WeatherReport> =
        cacheFirst(request(at, forceRefresh))

    override fun observeWeather(at: GeoPoint, forceRefresh: Boolean): Flow<DataResult<WeatherReport>> =
        flow { emitAll(cacheFirstFlow(request(at, forceRefresh))) }

    override suspend fun prefetch(near: GeoPoint) {
        weather(near, forceRefresh = false)
    }

    private suspend fun request(at: GeoPoint, forceRefresh: Boolean): CacheFirstRequest<CachedWeather, WeatherReport> {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val cell = String.format(Locale.US, "%.2f,%.2f", at.latitude, at.longitude)
        return CacheFirstRequest(
            cache = cache,
            key = "weather:v1:$cell",
            serializer = CachedWeather.serializer(),
            nowMillis = time.nowMillis(),
            policy = CachePolicy(
                ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
                serveStaleMillis = SERVE_STALE_MS,
                maxStaleMillis = MAX_STALE_MS,
                graceMillis = graceMs,
            ),
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            fetch = {
                coroutineScope {
                    val name = async { placeName(at) }
                    val response = retryTransient(maxAttempts = 2) { client.forecast(at) }
                    CachedWeather(response, name.await())
                }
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
        /** Shown at once (with its own time) while refreshed; older copies wait for the network. */
        const val SERVE_STALE_MS = 45 * 60_000L
        /** Older forecasts are not shown even as stale data. */
        const val MAX_STALE_MS = 12 * 60 * 60_000L
    }
}
