package com.innova.drive.data.places

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import java.net.URLDecoder
import java.time.ZoneOffset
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlacesRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private val settings = object : SettingsRepository {
        val state = MutableStateFlow(AppSettings())
        override val settings = state
        override suspend fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    /** Monday 2026-12-07 10:00 UTC. */
    private var now = 1_796_637_600_000L
    private val center = GeoPoint(39.93, 32.85)

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun repo(readTimeoutMs: Long = 2_000) = PlacesRepositoryImpl(
        OverpassClient(
            OkHttpClient.Builder().readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),
            json,
            OverpassConfig(listOf(server.url("/api/interpreter"))),
            Backoff(5, 10),
            maxRounds = 1,
        ),
        CacheStore(tmp.root, json),
        settings,
        TimeSource { now },
    ).also { it.zone = ZoneOffset.UTC }

    private val body = """{"elements":[
      {"type":"node","id":3,"lat":39.95,"lon":32.85,"tags":{"amenity":"pharmacy","name":"Uzak Eczanesi","opening_hours":"Mo-Fr 08:30-19:00; Sa 09:00-14:00; Su off"}},
      {"type":"node","id":1,"lat":39.931,"lon":32.85,"tags":{"amenity":"pharmacy","name":"Yakın Eczanesi","phone":"+90 312 000 00 00;+90 312 111","addr:street":"Atatürk Blv.","addr:housenumber":"5","addr:district":"Çankaya","opening_hours":"PH off"}},
      {"type":"way","id":2,"center":{"lat":39.94,"lon":32.85},"tags":{"amenity":"pharmacy","brand":"Zincir Eczane","opening_hours":"24/7"}},
      {"type":"relation","id":9,"tags":{"amenity":"pharmacy","name":"Konumsuz"}}
    ]}"""

    @Test fun mapsSortsAndComputesOpenState() = runTest {
        server.enqueue(MockResponse().setBody(body))
        val r = repo().nearby(center, PlaceCategory.PHARMACY, 3_000)
        val places = (r as DataResult.Success).data
        assertEquals(listOf("osm:node/1", "osm:way/2", "osm:node/3"), places.map { it.id })
        val near = places[0]
        assertEquals("Yakın Eczanesi", near.name)
        assertEquals("+90 312 000 00 00", near.phone)
        assertEquals("Atatürk Blv. 5, Çankaya", near.address)
        assertNull(near.isOpenNow) // "PH off" not understood → unknown, never guessed
        assertEquals("Zincir Eczane", places[1].name)
        assertEquals(true, places[1].isOpenNow)
        assertEquals(true, places[2].isOpenNow)
        assertTrue(places.zipWithNext().all { (a, b) -> a.distanceMeters <= b.distanceMeters })
        val q = URLDecoder.decode(server.takeRequest().body.readUtf8().removePrefix("data="), "UTF-8")
        assertTrue(q.contains("nwr[\"amenity\"=\"pharmacy\"](around:3000,39.930000,32.850000);"))
    }

    @Test fun realFixtureParses() = runTest {
        server.enqueue(MockResponse().setBody(javaClass.classLoader!!.getResource("fixtures/overpass_pharmacy_ankara.json")!!.readText()))
        val places = (repo().nearby(center, PlaceCategory.PHARMACY) as DataResult.Success).data
        assertEquals(5, places.size)
        assertTrue(places.all { it.category == PlaceCategory.PHARMACY && it.id.startsWith("osm:node/") })
    }

    @Test fun restAreaQueriesBothTags() = runTest {
        server.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        repo().nearby(center, PlaceCategory.REST_AREA, 30_000)
        val q = URLDecoder.decode(server.takeRequest().body.readUtf8().removePrefix("data="), "UTF-8")
        assertTrue(q.contains("\"highway\"=\"services\"") && q.contains("\"highway\"=\"rest_area\""))
    }

    @Test fun cachedWithinTtlAndStaleOnError() = runTest {
        server.enqueue(MockResponse().setBody(body))
        val repo = repo()
        repo.nearby(center, PlaceCategory.PHARMACY)
        now += 5 * 60_000L
        val cached = repo.nearby(GeoPoint(39.9301, 32.8501), PlaceCategory.PHARMACY)
        assertTrue(cached is DataResult.Success && cached.provenance.fromCache)
        assertEquals(1, server.requestCount)
        now += 20 * 60_000L
        server.enqueue(MockResponse().setResponseCode(504))
        val r = repo.nearby(center, PlaceCategory.PHARMACY)
        r as DataResult.Error
        assertEquals(AppError.Http(504), r.error)
        assertEquals(3, r.cached!!.size)
    }

    @Test fun rateLimitWithoutCache() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        val r = repo().nearby(center, PlaceCategory.PARKING)
        assertTrue((r as DataResult.Error).error is AppError.RateLimited)
        assertNull(r.cached)
    }

    @Test fun malformedJson() = runTest {
        server.enqueue(MockResponse().setBody("""{"elements":[{"type":"node"""))
        assertTrue((repo().nearby(center, PlaceCategory.CAFE) as DataResult.Error).error is AppError.Parse)
    }

    @Test fun timeout() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppError.Timeout, (repo(200).nearby(center, PlaceCategory.CAFE) as DataResult.Error).error)
    }
}
