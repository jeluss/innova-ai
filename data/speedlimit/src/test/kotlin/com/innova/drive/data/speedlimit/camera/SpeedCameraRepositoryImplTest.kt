package com.innova.drive.data.speedlimit.camera

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteCameraKind
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import java.net.URLDecoder
import java.time.Instant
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeedCameraRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private var now = Instant.parse("2026-12-16T18:00:00Z").toEpochMilli()

    /** D-100 at Kuruçeşme, eastbound; lies inside the single tile 40.6–40.8 N / 29.8–30.0 E. */
    private val eastbound = listOf(GeoPoint(40.7617, 29.8500), GeoPoint(40.7617, 29.8625), GeoPoint(40.7617, 29.8750))

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()

    private val settings = object : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
    }

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun repo(readTimeoutMs: Long = 2_000) = SpeedCameraRepositoryImpl(
        OverpassClient(
            OkHttpClient.Builder().readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),
            json,
            OverpassConfig.of(listOf(server.url("/api/interpreter"))),
            Backoff(5, 10),
            maxRounds = 1,
        ),
        CacheStore(tmp.root, json),
        settings,
        TimeSource { now },
    ).also { it.tileBackoff = Backoff(30_000, 60_000) }

    @Test fun routeCamerasFromRealTile() = runTest {
        server.enqueue(MockResponse().setBody(fixture("overpass_cameras_kurucesme_tile.json")))
        val r = repo().camerasAlong(eastbound) as DataResult.Success
        assertEquals(listOf(RouteCameraKind.FIXED, RouteCameraKind.AVERAGE_START, RouteCameraKind.AVERAGE_END), r.data.map { it.kind })
        assertEquals("OpenStreetMap (Overpass)", r.provenance.sourceName)
        assertFalse(r.provenance.fromCache)
        val body = URLDecoder.decode(server.takeRequest().body.readUtf8().removePrefix("data="), "UTF-8")
        assertEquals(
            "[out:json][timeout:25][bbox:40.6000,29.8000,40.8000,30.0000];node[\"highway\"=\"speed_camera\"];out qt;" +
                "rel[\"type\"=\"enforcement\"][\"enforcement\"~\"^(maxspeed|average_speed|traffic_signals)$\"];out body qt;node(r);out qt;",
            body,
        )
        assertFalse(body.contains("40.7617")) // route never sent, only the tile box
    }

    @Test fun nearbyCamerasFromRealIstanbulTile() = runTest {
        server.enqueue(MockResponse().setBody(fixture("overpass_cameras_istanbul_tile.json")))
        val r = repo().camerasNear(GeoPoint(41.1, 28.9), 5_000.0) as DataResult.Success
        assertEquals(18, r.data.size)
        val first = r.data.first()
        assertEquals("osm:node/251330008", first.id)
        assertEquals(50, first.maxSpeedKmh)
        assertEquals(75f, first.directionDegrees!!, 0.01f)
        assertEquals(1_125.0, first.distanceMeters, 5.0)
    }

    @Test fun tileIsDownloadedOnceThenServedFromDisk() = runTest {
        server.enqueue(MockResponse().setBody(fixture("overpass_cameras_kurucesme_tile.json")))
        repo().camerasAlong(eastbound)
        val again = repo().camerasAlong(eastbound.reversed()) as DataResult.Success // new instance → disk cache
        assertTrue(again.provenance.fromCache)
        assertEquals(RouteCameraKind.AVERAGE_START, again.data.first().kind)
        assertEquals(1, server.requestCount)
    }

    @Test fun httpErrorIsReportedAndBackedOff() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        val repo = repo()
        val first = repo.camerasAlong(eastbound) as DataResult.Error
        assertTrue(first.error is AppError.RateLimited)
        assertNull(first.cached)
        now += 5_000
        assertTrue(repo.camerasAlong(eastbound) is DataResult.Error)
        assertEquals(1, server.requestCount) // still inside the tile backoff
        now += 120_000
        server.enqueue(MockResponse().setBody(fixture("overpass_cameras_kurucesme_tile.json")))
        assertTrue(repo.camerasAlong(eastbound) is DataResult.Success)
    }

    @Test fun timeoutIsReported() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val r = repo(readTimeoutMs = 200).camerasAlong(eastbound) as DataResult.Error
        assertEquals(AppError.Timeout, r.error)
        assertNull(r.cached)
    }

    @Test fun malformedJsonIsAnErrorNotAnEmptyRoute() = runTest {
        server.enqueue(MockResponse().setBody("""{"elements":[{"type":"node","id":"x"""))
        val r = repo().camerasAlong(eastbound) as DataResult.Error
        assertTrue(r.error.toString(), r.error is AppError.Parse || r.error is AppError.Unknown)
        assertNull(r.cached)
    }

    @Test fun offlineUsesExpiredTileWithError() = runTest {
        server.enqueue(MockResponse().setBody(fixture("overpass_cameras_kurucesme_tile.json")))
        repo().camerasAlong(eastbound)
        now += SpeedCameraRepositoryImpl.TTL_MS + 60_000
        server.shutdown() // offline
        val r = repo().camerasAlong(eastbound) as DataResult.Error
        assertEquals(3, r.cached!!.size)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test fun partlyLoadedRouteReturnsWhatIsKnownAsError() = runTest {
        server.enqueue(MockResponse().setBody(fixture("overpass_cameras_kurucesme_tile.json")))
        val repo = repo()
        repo.camerasAlong(eastbound)
        server.enqueue(MockResponse().setResponseCode(504))
        // Continues east into the next tile (30.0–30.2 E), which fails.
        val longer = eastbound + GeoPoint(40.7617, 30.05)
        val r = repo.camerasAlong(longer) as DataResult.Error
        assertEquals(AppError.Http(504), r.error)
        assertEquals(3, r.cached!!.size)
    }

    @Test fun degeneratePathIsNoData() = runTest {
        assertEquals(AppError.NoData, (repo().camerasAlong(listOf(eastbound[0])) as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }
}
