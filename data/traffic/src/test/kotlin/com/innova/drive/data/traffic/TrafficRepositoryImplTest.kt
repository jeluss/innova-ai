package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.IncidentType
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrafficRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private var now = Instant.parse("2026-12-08T18:30:00Z").toEpochMilli()
    private val center = GeoPoint(40.9909, 29.0303)
    private val apiKey = "test-key-123456"

    private val secrets = object : SecretStore {
        var value: String? = apiKey
        override suspend fun get(key: SecretKey) = if (key == SecretKey.TOMTOM_API_KEY) value else null
        override suspend fun put(key: SecretKey, value: String?) { this.value = value }
        override fun observeConfigured() = flowOf(setOfNotNull(SecretKey.TOMTOM_API_KEY.takeIf { value != null }))
    }
    private val settings = object : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) { settings.value = transform(settings.value) }
    }

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun repo() = TrafficRepositoryImpl(
        TomTomTrafficClient(
            OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).retryOnConnectionFailure(false).build(),
            json,
            TomTomConfig(server.url("/")),
        ),
        secrets,
        CacheStore(tmp.root, json),
        settings,
        TimeSource { now },
    )

    private fun respond(flow: MockResponse, incidents: MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path!!.startsWith("/traffic/services/4/flowSegmentData/absolute/10/json") -> flow
                request.path!!.startsWith("/maps/orbis/traffic/incidents/details") -> incidents
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    private fun ok() = respond(MockResponse().setBody(fixture("tomtom_flow.json")), MockResponse().setBody(fixture("tomtom_incidents.json")))

    private val unauthorized = """{"detailedError":{"code":"Unauthorized","message":"You are missing valid authentication credentials"}}"""

    @Test fun missingKeyMakesNoRequest() = runTest {
        secrets.value = null
        assertEquals(DataResult.Error<Any>(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC)), repo().summary(center))
        secrets.value = "   "
        assertEquals(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC), (repo().summary(center) as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }

    @Test fun mapsFlowAndIncidents() = runTest {
        ok()
        val s = (repo().summary(center) as DataResult.Success).data
        val flow = s.flow!!
        assertEquals(41, flow.currentSpeedKmh)
        assertEquals(70, flow.freeFlowSpeedKmh)
        assertEquals(CongestionLevel.MODERATE, flow.congestion) // 41/70 = 0.59
        assertEquals(0.98, flow.confidence!!, 1e-9)
        assertNull(flow.roadName)
        assertEquals(listOf("jam-1", "acc-2", "works-3"), s.incidents.map { it.id })
        val jam = s.incidents[0]
        assertEquals(IncidentType.JAM, jam.type)
        assertEquals("D100", jam.roadName)
        assertEquals("Duran trafik", jam.description)
        assertEquals(240, jam.delaySeconds)
        assertEquals(GeoPoint(40.9915, 29.0320), jam.location) // nearest point of the line
        assertTrue(jam.distanceMeters!! < 300)
        assertEquals(Instant.parse("2026-12-08T18:10:00Z"), jam.startTime)
        assertNull(jam.endTime)
        val acc = s.incidents[1]
        assertEquals(IncidentType.ACCIDENT, acc.type)
        assertEquals("Kaza, Şerit kapalı", acc.description)
        assertEquals("Bağdat Caddesi → Suadiye", acc.roadName)
        assertNull(acc.delaySeconds)
        assertEquals(IncidentType.ROADWORKS, s.incidents[2].type)
    }

    @Test fun requestsCarryKeyBboxAndFields() = runTest {
        ok()
        repo().summary(center, radiusMeters = 5_000)
        val recorded = (1..2).map { server.takeRequest() }
        val reqs = recorded.map { it.requestUrl!! }
        val flowReq = reqs.single { it.encodedPath.contains("flowSegmentData") }
        assertEquals("40.990900,29.030300", flowReq.queryParameter("point"))
        assertEquals("KMPH", flowReq.queryParameter("unit"))
        assertEquals(apiKey, flowReq.queryParameter("key"))
        val incRec = recorded.single { it.requestUrl!!.encodedPath.contains("incidents/details") }
        val inc = incRec.requestUrl!!
        val bbox = inc.queryParameter("bbox")!!.split(',').map { it.toDouble() }
        assertTrue(bbox[0] < 29.0303 && bbox[2] > 29.0303 && bbox[1] < 40.9909 && bbox[3] > 40.9909)
        assertEquals("2", inc.queryParameter("apiVersion"))
        assertEquals("present", inc.queryParameter("timeValidity"))
        // Orbis: key and language in headers, never in the URL.
        assertNull(inc.queryParameter("key"))
        assertEquals(apiKey, incRec.getHeader("TomTom-Api-Key"))
        assertEquals("tr-TR", incRec.getHeader("Accept-Language"))
        assertTrue(incRec.getHeader("Attributes")!!.contains("iconCategory"))
    }

    @Test fun radiusLimitsIncidentsAndBoxStaysUnderTomTomLimit() = runTest {
        ok()
        val s = (repo().summary(center, radiusMeters = 3_000) as DataResult.Success).data
        assertEquals(listOf("jam-1", "acc-2"), s.incidents.map { it.id })
        assertTrue(BoundingBox.around(center, 200_000).areaKm2() < 10_000)
    }

    @Test fun noRoadSegmentGivesNullFlowButIncidents() = runTest {
        respond(MockResponse().setResponseCode(400).setBody("""{"error":"Point too far from nearest existing segment."}"""), MockResponse().setBody(fixture("tomtom_incidents.json")))
        val s = (repo().summary(center) as DataResult.Success).data
        assertNull(s.flow)
        assertEquals(3, s.incidents.size)
    }

    @Test fun unauthorizedAndForbiddenAreInvalidKey() = runTest {
        respond(MockResponse().setResponseCode(401).setBody(unauthorized), MockResponse().setResponseCode(401).setBody(unauthorized))
        assertEquals(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC), (repo().summary(center) as DataResult.Error).error)
        respond(MockResponse().setResponseCode(403), MockResponse().setResponseCode(403))
        assertEquals(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC), (repo().summary(center, forceRefresh = true) as DataResult.Error).error)
    }

    @Test fun rateLimitServerErrorTimeoutMalformed() = runTest {
        respond(MockResponse().setResponseCode(429).setHeader("Retry-After", "60"), MockResponse().setBody(fixture("tomtom_incidents.json")))
        assertEquals(AppError.RateLimited(60), (repo().summary(center) as DataResult.Error).error)
        respond(MockResponse().setBody(fixture("tomtom_flow.json")), MockResponse().setResponseCode(503))
        assertEquals(AppError.Http(503), (repo().summary(center) as DataResult.Error).error)
        respond(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE), MockResponse().setBody(fixture("tomtom_incidents.json")))
        assertEquals(AppError.Timeout, (repo().summary(center) as DataResult.Error).error)
        respond(MockResponse().setBody("""{"flowSegmentData": {"currentSpeed": """), MockResponse().setBody(fixture("tomtom_incidents.json")))
        assertTrue((repo().summary(center) as DataResult.Error).error is AppError.Parse)
    }

    @Test fun shortCacheThenStaleOnFailure() = runTest {
        ok()
        val repo = repo()
        repo.summary(center)
        now += 60_000
        assertTrue((repo.summary(center) as DataResult.Success).provenance.fromCache)
        assertEquals(2, server.requestCount)
        now += 3 * 60_000 // TTL (2 min) passed
        respond(MockResponse().setResponseCode(502), MockResponse().setResponseCode(502))
        val r = repo.summary(center) as DataResult.Error
        assertEquals(AppError.Http(502), r.error)
        assertEquals(3, r.cached!!.incidents.size)
        now += 20 * 60_000 // beyond 15 min stale limit
        assertNull((repo.summary(center) as DataResult.Error).cached)
    }

    @Test fun keyNeverWrittenToCache() = runTest {
        ok()
        repo().summary(center)
        val files = tmp.root.walkTopDown().filter { it.isFile }.toList()
        assertTrue(files.isNotEmpty())
        assertFalse(files.any { it.readText().contains(apiKey) })
    }

    @Test fun congestionThresholds() {
        assertEquals(CongestionLevel.FREE, TrafficMapper.congestion(68, 70, false))
        assertEquals(CongestionLevel.LIGHT, TrafficMapper.congestion(50, 70, false))
        assertEquals(CongestionLevel.HEAVY, TrafficMapper.congestion(20, 70, null))
        assertEquals(CongestionLevel.STANDSTILL, TrafficMapper.congestion(5, 70, false))
        assertEquals(CongestionLevel.STANDSTILL, TrafficMapper.congestion(60, 70, true))
        assertEquals(CongestionLevel.UNKNOWN, TrafficMapper.congestion(30, 0, false))
        assertEquals(IncidentType.WEATHER, TrafficMapper.type(5))
        assertEquals(IncidentType.OTHER, TrafficMapper.type(14))
        assertEquals(IncidentType.LANE_CLOSED, TrafficMapper.type(7))
    }
}
