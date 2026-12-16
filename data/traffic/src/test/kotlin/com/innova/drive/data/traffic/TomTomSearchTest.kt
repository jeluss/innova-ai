package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TomTomSearchTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val now = Instant.parse("2026-12-14T11:00:00Z").toEpochMilli()
    private val apiKey = "test-key-abcdef"
    private val here = GeoPoint(41.0, 29.0)

    private val secrets = object : SecretStore {
        var value: String? = apiKey
        override suspend fun get(key: SecretKey) = if (key == SecretKey.TOMTOM_API_KEY) value else null
        override suspend fun put(key: SecretKey, value: String?) { this.value = value }
        override fun observeConfigured() = flowOf(emptySet<SecretKey>())
    }

    // TEST-ONLY response in the documented fuzzy-search shape.
    private val body = """
        {"summary":{"query":"örnek","numResults":2},
         "results":[
          {"type":"POI","id":"p1","dist":1200.5,"poi":{"name":"Örnek Kafe"},
           "address":{"freeformAddress":"Örnek Caddesi 1, Kadıköy, İstanbul"},"position":{"lat":41.01,"lon":29.02}},
          {"type":"Street","id":"s1","address":{"freeformAddress":"Örnek Sokak, Üsküdar, İstanbul"},
           "position":{"lat":41.02,"lon":29.03}},
          {"type":"Street","id":"bad","address":{"freeformAddress":"Konumsuz"}}
         ]}
    """.trimIndent()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun repo(q: TomTomQuota = TomTomQuota(tmp.root.resolve("q.json"), json, TimeSource { now })) = TomTomPlaceSearchRepository(
        TomTomSearchClient(OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build(), json, TomTomConfig(server.url("/"))),
        secrets,
        q,
        TimeSource { now },
    )

    @Test fun parsesPoiAndAddressResults_dropsResultsWithoutPosition() = runTest {
        server.enqueue(MockResponse().setBody(body))
        val r = (repo().search("örnek", here) as DataResult.Success).data
        assertEquals(2, r.size)
        assertEquals("Örnek Kafe", r[0].name)
        assertEquals("Örnek Caddesi 1, Kadıköy, İstanbul", r[0].address)
        assertTrue(r[0].isPoi)
        assertEquals(1200.5, r[0].distanceMeters!!, 0.01)
        assertEquals("Örnek Sokak", r[1].name)
        assertFalse(r[1].isPoi)
    }

    @Test fun requestShape() = runTest {
        server.enqueue(MockResponse().setBody(body))
        repo().search("örnek cad", here)
        val u = server.takeRequest().requestUrl!!
        assertEquals(listOf("maps", "orbis", "places", "search", "örnek cad.json"), u.pathSegments)
        assertEquals("1", u.queryParameter("apiVersion"))
        assertEquals("TR", u.queryParameter("countrySet"))
        assertEquals("tr-TR", u.queryParameter("language"))
        assertEquals("41.00000", u.queryParameter("lat"))
        assertEquals("29.00000", u.queryParameter("lon"))
    }

    @Test fun sameQueryServedFromMemory() = runTest {
        server.enqueue(MockResponse().setBody(body))
        val repo = repo()
        repo.search("örnek", here)
        val second = repo.search("Örnek ", here) as DataResult.Success
        assertTrue(second.provenance.fromCache)
        assertEquals(1, server.requestCount)
    }

    @Test fun shortQueryMakesNoRequest() = runTest {
        assertEquals(emptyList<Any>(), (repo().search("a", here) as DataResult.Success).data)
        assertEquals(0, server.requestCount)
    }

    @Test fun missingKeyMakesNoRequest() = runTest {
        secrets.value = null
        assertEquals(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC), (repo().search("örnek", here) as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }

    @Test fun forbiddenIsInvalidKey_andErrorNeverCarriesTheKey() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("{}"))
        val e = (repo().search("örnek", here) as DataResult.Error).error
        assertEquals(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC), e)
        assertFalse(e.toString().contains(apiKey))
    }

    @Test fun serverErrorAndTimeoutAreErrors_withoutKey() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        val e1 = (repo().search("örnek", here) as DataResult.Error).error
        assertFalse(e1.toString().contains(apiKey))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val e2 = (repo().search("başka", here) as DataResult.Error).error
        assertFalse(e2.toString().contains(apiKey))
    }

    @Test fun malformedJsonIsError() = runTest {
        server.enqueue(MockResponse().setBody("{not json"))
        assertTrue(repo().search("örnek", here) is DataResult.Error)
    }

    @Test fun quotaExhaustedMakesNoRequest() = runTest {
        val q = TomTomQuota(tmp.root.resolve("q.json"), json, TimeSource { now })
        repeat(q.limit(TomTomProduct.SEARCH)) { q.tryAcquire(TomTomProduct.SEARCH) }
        assertEquals(AppError.RateLimited(null), (repo(q).search("örnek", here) as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }

    /** Real Orbis Search answer (2026-12-16, trimmed, no key): street names and subtitles as a driver reads them. */
    @Test fun realShapeNamesStreetsByTheirStreetName() {
        val text = javaClass.classLoader!!.getResource("fixtures/tomtom_search_real.json")!!.readText()
        val r = TomTomSearchClient.parse(json.parseToJsonElement(text))
        assertEquals(4, r.size)
        // Before: "Kocatepe" (the neighbourhood, first part of the free-form address).
        assertEquals("İstiklal Caddesi", r[0].name)
        assertEquals("Kocatepe, İstanbul", r[0].address)
        assertFalse(r[0].isPoi)
        assertEquals("Istiklal Street", r[1].name)
        assertEquals("Tomtom, İstiklal Caddesi 161, İstanbul", r[1].address)
        assertTrue(r[1].isPoi)
        assertEquals("Taksim Filamingo", r[3].name)
        assertEquals(384.33, r[3].distanceMeters!!, 0.01)
    }
}
