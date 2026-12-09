package com.innova.drive.data.weather

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.geocode.ReverseGeocode
import com.innova.drive.core.network.geocode.ReverseGeocoder
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FakeSettings(initial: AppSettings = AppSettings()) : SettingsRepository {
    val state = MutableStateFlow(initial)
    override val settings = state
    override suspend fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
}

class WeatherRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private val fixture = javaClass.classLoader!!.getResource("fixtures/open_meteo_ankara.json")!!.readText()
    private val ankara = GeoPoint(39.93, 32.85)

    /** Fixture "current.time" = 1796765400 (2026-12-09 00:30 +03:00). */
    private var now = 1_796_765_400_000L
    private val settings = FakeSettings()
    private var geocodeCalls = 0

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun repo(readTimeoutMs: Long = 2_000): WeatherRepositoryImpl {
        val ok = OkHttpClient.Builder().readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build()
        val geocoder = ReverseGeocoder { geocodeCalls++; ReverseGeocode("Ankara", "Çankaya", "Eti Mahallesi", "tr", 6, null) }
        return WeatherRepositoryImpl(
            OpenMeteoClient(ok, json, OpenMeteoConfig(server.url("/"))),
            geocoder,
            CacheStore(tmp.root, json),
            settings,
            TimeSource { now },
        )
    }

    @Test fun mapsRealAnkaraResponse() = runTest {
        server.enqueue(MockResponse().setBody(fixture))
        val r = repo().weather(ankara)
        assertTrue(r is DataResult.Success)
        val report = (r as DataResult.Success).data
        assertFalse(r.provenance.fromCache)
        assertEquals("Open-Meteo", r.provenance.sourceName)
        assertEquals("Çankaya, Ankara", report.placeName)
        assertEquals(-2.2, report.current.temperatureC, 1e-9)
        assertEquals(78, report.current.humidityPercent)
        assertEquals(WeatherCondition.CLEAR, report.current.condition)
        assertFalse(report.current.isDay)
        assertEquals(LocalTime.of(7, 58, 6), report.sunrise) // 1796792286 at +03:00
        assertEquals(LocalTime.of(17, 23, 8), report.sunset)
        assertTrue(report.hourly.isNotEmpty() && report.hourly.size <= 12)
        assertTrue(report.hourly.first().time.epochSecond + 3600 > now / 1000)
        // -2.2 °C, dry, humidity 78 %: only "near freezing" (LOW), nothing else.
        assertEquals(listOf(RoadRiskReason.ICING_NEAR_FREEZING), report.risk.reasons)
        val path = server.takeRequest().path!!
        assertTrue(path.startsWith("/v1/forecast?latitude=39.9300&longitude=32.8500"))
        assertTrue(path.contains("timezone=auto") && path.contains("past_hours=3"))
    }

    @Test fun freshCacheAvoidsNetwork() = runTest {
        server.enqueue(MockResponse().setBody(fixture))
        val repo = repo()
        repo.weather(ankara)
        now += 10 * 60_000L
        val second = repo.weather(GeoPoint(39.931, 32.851)) // same 1 km cell
        assertTrue(second is DataResult.Success && second.provenance.fromCache)
        assertEquals(1, server.requestCount)
    }

    @Test fun ttlExpiryRefetchesAndLowDataExtendsTtl() = runTest {
        repeat(2) { server.enqueue(MockResponse().setBody(fixture)) }
        val repo = repo()
        repo.weather(ankara)
        now += 20 * 60_000L
        repo.weather(ankara)
        assertEquals(2, server.requestCount)
        settings.update { it.copy(lowDataMode = true) }
        now += 30 * 60_000L
        val r = repo.weather(ankara)
        assertTrue(r is DataResult.Success && r.provenance.fromCache)
        assertEquals(2, server.requestCount)
    }

    @Test fun forceRefreshBypassesCache() = runTest {
        repeat(2) { server.enqueue(MockResponse().setBody(fixture)) }
        val repo = repo()
        repo.weather(ankara)
        repo.weather(ankara, forceRefresh = true)
        assertEquals(2, server.requestCount)
    }

    @Test fun serverErrorReturnsStaleCache() = runTest {
        server.enqueue(MockResponse().setBody(fixture))
        val repo = repo()
        repo.weather(ankara)
        now += 30 * 60_000L
        repeat(2) { server.enqueue(MockResponse().setResponseCode(503)) }
        val r = repo.weather(ankara)
        assertTrue(r is DataResult.Error)
        r as DataResult.Error
        assertEquals(AppError.Http(503), r.error)
        assertNotNull(r.cached)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test fun clientErrorWithoutCache() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":true,"reason":"bad"}"""))
        val r = repo().weather(ankara)
        assertEquals(AppError.Http(400), (r as DataResult.Error).error)
        assertNull(r.cached)
        assertEquals(1, server.requestCount) // 4xx not retried
    }

    @Test fun rateLimitedIsTyped() = runTest {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(429)) }
        val r = repo().weather(ankara)
        assertTrue((r as DataResult.Error).error is AppError.RateLimited)
    }

    @Test fun timeoutIsTyped() = runTest {
        repeat(2) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)) }
        val r = repo(readTimeoutMs = 200).weather(ankara)
        assertEquals(AppError.Timeout, (r as DataResult.Error).error)
    }

    @Test fun malformedJsonIsParseError() = runTest {
        repeat(2) { server.enqueue(MockResponse().setBody("""{"current": {"time": "yesterday"""")) }
        val r = repo().weather(ankara)
        assertTrue((r as DataResult.Error).error is AppError.Parse)
    }

    @Test fun missingCurrentTemperatureIsParseErrorNotFabricated() = runTest {
        server.enqueue(MockResponse().setBody("""{"utc_offset_seconds":0,"current":{"time":1796765400}}"""))
        val r = repo().weather(ankara)
        assertTrue((r as DataResult.Error).error is AppError.Parse)
    }

    @Test fun geocoderFailureDoesNotFailWeather() = runTest {
        server.enqueue(MockResponse().setBody(fixture))
        val ok = OkHttpClient.Builder().build()
        val repo = WeatherRepositoryImpl(
            OpenMeteoClient(ok, json, OpenMeteoConfig(server.url("/"))),
            { throw java.io.IOException("offline") },
            CacheStore(tmp.root, json), settings, TimeSource { now },
        )
        val r = repo.weather(ankara)
        assertTrue(r is DataResult.Success)
        assertNull((r as DataResult.Success).data.placeName)
    }
}
