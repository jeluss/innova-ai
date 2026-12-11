package com.innova.drive.data.speedlimit

import app.cash.turbine.test
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationPermission
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpeedCameraKind
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitStatus
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import java.net.URLDecoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeedLimitRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private var now = Instant.parse("2026-12-09T18:00:00Z").toEpochMilli()

    /** Midpoint of a segment of OSM way 985644285 (Davutpaşa Caddesi, primary, maxspeed=30, oneway) in the recorded tile. */
    private val davutpasa = GeoPoint(41.02246495, 28.9176144)
    private val davutpasaBearing = 75.8f

    /** Midpoint on way 215267451 (living_street, maxspeed=20), ~110 m from speed camera node 251296313. */
    private val livingStreet = GeoPoint(41.02070215, 28.91988445)

    private fun fixture() = javaClass.classLoader!!.getResource("fixtures/overpass_roads_istanbul_tile.json")!!.readText()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private val settings = object : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
    }

    private class FakeLocation(private val updates: Flow<DataResult<LocationFix>>) : LocationProvider {
        override val permission: StateFlow<LocationPermission> = MutableStateFlow(LocationPermission.PRECISE)
        override fun refreshPermission() = Unit
        override suspend fun currentLocation(maxAgeMs: Long, timeoutMs: Long): DataResult<LocationFix> = DataResult.Error(AppError.LocationUnavailable)
        override fun locationUpdates(intervalMs: Long, highAccuracy: Boolean): Flow<DataResult<LocationFix>> = updates
    }

    private fun repo(
        readTimeoutMs: Long = 2_000,
        location: LocationProvider = FakeLocation(flowOf()),
        timeSource: TimeSource = TimeSource { now },
    ) = SpeedLimitRepositoryImpl(
        OverpassClient(
            OkHttpClient.Builder().readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),
            json,
            OverpassConfig.of(listOf(server.url("/api/interpreter"))),
            Backoff(5, 10),
            maxRounds = 1,
        ),
        CacheStore(tmp.root, json),
        settings,
        location,
        timeSource,
    ).also {
        it.tileBackoff = Backoff(30_000, 60_000)
        it.prefetchAhead = false
    }

    private fun q(p: GeoPoint, bearing: Float? = null, speed: Float? = 40f, accuracy: Float? = 5f) = SpeedLimitQuery(p, bearing, speed, accuracy)

    @Test fun matchesRealTileWithHeading() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val r = repo().lookup(q(davutpasa, davutpasaBearing)) as DataResult.Success
        val reading = r.data
        assertEquals(SpeedLimitStatus.OK, reading.status)
        assertEquals(985644285L, reading.road!!.osmWayId)
        assertEquals("Davutpaşa Caddesi", reading.road!!.name)
        assertEquals("primary", reading.road!!.highwayClass)
        assertTrue(reading.road!!.headingUsed)
        assertEquals(30, reading.limit!!.kmh)
        assertEquals(SpeedLimitKind.OSM_TAGGED, reading.limit!!.kind)
        assertEquals("OpenStreetMap (Overpass)", r.provenance.sourceName)
        val body = URLDecoder.decode(server.takeRequest().body.readUtf8().removePrefix("data="), "UTF-8")
        assertTrue(body, body.startsWith("[out:json][timeout:15][bbox:41.0195,28.9095,41.0305,28.9205];"))
        assertTrue(body.contains("out tags geom qt;") && body.contains("\"highway\"=\"speed_camera\""))
        assertTrue(!body.contains("41.02246")) // precise position never sent
    }

    @Test fun wrongWayOnOnewayIsNotMatchedToThatWay() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val r = repo().lookup(q(davutpasa, (davutpasaBearing + 180f) % 360f)) as DataResult.Success
        assertNotEquals(985644285L, r.data.road?.osmWayId)
    }

    @Test fun camerasNearbyAreReportedWithOsmFields() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val reading = (repo().lookup(q(livingStreet, bearing = null, speed = 0f)) as DataResult.Success).data
        val cam = reading.cameras.single { it.id == "osm:node/251296313" }
        assertEquals(SpeedCameraKind.SPEED_CAMERA, cam.kind)
        assertEquals(80, cam.maxSpeedKmh)
        assertEquals("230", cam.direction)
        assertNull(cam.ahead) // no heading
        assertTrue(cam.distanceMeters in 50.0..200.0)
    }

    @Test fun farFromAnyRoadIsNoRoadNotAGuess() = runTest {
        server.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        val reading = (repo().lookup(q(GeoPoint(41.025, 28.915))) as DataResult.Success).data
        assertEquals(SpeedLimitStatus.NO_ROAD_NEARBY, reading.status)
        assertNull(reading.limit)
        assertNull(reading.road)
    }

    @Test fun roadWithoutMaxspeedIsNoLimitData() = runTest {
        val body = """{"elements":[{"type":"way","id":1,"geometry":[{"lat":41.0200,"lon":28.9100},{"lat":41.0200,"lon":28.9150}],
            "tags":{"highway":"motorway","ref":"O-1"}}]}"""
        server.enqueue(MockResponse().setBody(body))
        val reading = (repo().lookup(q(GeoPoint(41.02005, 28.912), bearing = 90f)) as DataResult.Success).data
        assertEquals(SpeedLimitStatus.NO_LIMIT_DATA, reading.status) // motorway class alone never implies 120
        assertNull(reading.limit)
        assertEquals("O-1", reading.road!!.ref)
    }

    @Test fun parallelWaysWithDifferentLimitsAreAmbiguousWithoutHeading() = runTest {
        val body = """{"elements":[
            {"type":"way","id":1,"geometry":[{"lat":41.02000,"lon":28.9100},{"lat":41.02000,"lon":28.9150}],"tags":{"highway":"primary","maxspeed":"70"}},
            {"type":"way","id":2,"geometry":[{"lat":41.02003,"lon":28.9100},{"lat":41.02003,"lon":28.9150}],"tags":{"highway":"service","maxspeed":"20"}}]}"""
        server.enqueue(MockResponse().setBody(body))
        val reading = (repo().lookup(q(GeoPoint(41.020015, 28.912), bearing = null)) as DataResult.Success).data
        assertEquals(SpeedLimitStatus.AMBIGUOUS, reading.status)
        assertNull(reading.limit)
    }

    @Test fun tileIsFetchedOnceThenServedFromMemoryAndDisk() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val repo = repo()
        repo.lookup(q(davutpasa, davutpasaBearing))
        val again = repo.lookup(q(livingStreet)) as DataResult.Success // same tile
        assertTrue(again.provenance.fromCache)
        val fresh = repo().lookup(q(davutpasa, davutpasaBearing)) as DataResult.Success // new instance → disk
        assertTrue(fresh.provenance.fromCache)
        assertEquals(1, server.requestCount)
        server.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        repo.lookup(q(GeoPoint(41.0350, 28.9176))) // next tile north
        assertEquals(2, server.requestCount)
    }

    @Test fun rateLimitedTileIsNotHammered() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))
        val repo = repo()
        val first = repo.lookup(q(davutpasa)) as DataResult.Error
        assertTrue(first.error is AppError.RateLimited)
        assertNull(first.cached)
        now += 5_000
        val second = repo.lookup(q(davutpasa)) as DataResult.Error
        assertTrue(second.error is AppError.RateLimited)
        assertEquals(1, server.requestCount) // still inside the tile backoff
        now += 120_000
        server.enqueue(MockResponse().setBody(fixture()))
        assertTrue(repo.lookup(q(davutpasa, davutpasaBearing)) is DataResult.Success)
    }

    @Test fun expiredTileServedStaleWhenOverpassFails() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        repo().lookup(q(davutpasa, davutpasaBearing))
        now += SpeedLimitRepositoryImpl.TTL_MS + 60_000
        server.enqueue(MockResponse().setResponseCode(504))
        val r = repo().lookup(q(davutpasa, davutpasaBearing)) as DataResult.Error
        assertEquals(AppError.Http(504), r.error)
        assertEquals(30, r.cached!!.limit!!.kmh)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test fun timeoutMalformedAndRuntimeRemark() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppError.Timeout, (repo(readTimeoutMs = 200).lookup(q(davutpasa)) as DataResult.Error).error)
        server.enqueue(MockResponse().setBody("""{"elements":[{"type":"way","""))
        assertTrue((repo().lookup(q(GeoPoint(40.5, 29.5))) as DataResult.Error).error is AppError.Parse)
        server.enqueue(MockResponse().setBody("""{"elements":[],"remark":"runtime error: Query timed out in \"query\" at line 1 after 26 seconds."}"""))
        assertTrue((repo().lookup(q(GeoPoint(40.6, 29.6))) as DataResult.Error).error is AppError.Parse)
    }

    @Test fun observeThrottlesToNewestSample() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val repo = repo(timeSource = TimeSource { testScheduler.currentTime })
        repo.lookup(q(davutpasa, davutpasaBearing)) // warm the tile so later lookups need no I/O
        val positions = flow {
            repeat(10) {
                emit(q(davutpasa, davutpasaBearing))
                delay(500)
            }
        }
        val results = repo.observe(positions).toList()
        // t=0, t=3000 (newest sample), t=6000 (last sample) — not 10 lookups.
        assertEquals(3, results.size)
        assertTrue(results.all { it is DataResult.Success && it.data.limit?.kmh == 30 })
        assertEquals(1, server.requestCount)
    }

    @Test fun observeCurrentLocationPassesLocationErrorsThrough() = runTest {
        val loc = FakeLocation(flowOf(DataResult.Error(AppError.PermissionDenied("android.permission.ACCESS_FINE_LOCATION"))))
        repo(location = loc).observeCurrentLocation().test {
            assertEquals(AppError.PermissionDenied("android.permission.ACCESS_FINE_LOCATION"), (awaitItem() as DataResult.Error).error)
            awaitComplete()
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun tileKeysAndQuery() {
        assertEquals("4102:2891", SpeedLimitRepositoryImpl.tileKey(41.02246495, 28.9176144))
        assertEquals("-1:-1", SpeedLimitRepositoryImpl.tileKey(-0.001, -0.001))
        assertNotNull(SpeedLimitRepositoryImpl.tileQuery("4102:2891"))
    }

    @Test fun tileAheadIsLoadedInTheBackgroundWhileMoving() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        server.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        val repo = repo().also { it.prefetchAhead = true }
        // Heading north at 90 km/h near the tile's northern edge → the next tile north is fetched ahead of time.
        repo.lookup(q(GeoPoint(41.0295, 28.9150), bearing = 0f, speed = 90f))
        val requests = listOf(server.takeRequest(5, TimeUnit.SECONDS)!!, server.takeRequest(5, TimeUnit.SECONDS)!!)
            .map { URLDecoder.decode(it.body.readUtf8().removePrefix("data="), "UTF-8") }
        assertTrue(requests.any { it.contains("[bbox:41.0295,28.9095,41.0405,28.9205]") })
        // Standing still: nothing ahead.
        repo.lookup(q(GeoPoint(41.0295, 28.9150), bearing = 0f, speed = 0f))
        assertEquals(2, server.requestCount)
    }

    @Test fun expiredTileIsUsedWhileSlowRefreshRuns() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        repo().lookup(q(davutpasa, davutpasaBearing))
        now += SpeedLimitRepositoryImpl.TTL_MS + 60_000
        server.enqueue(MockResponse().setBody(fixture()).setHeadersDelay(1_500, TimeUnit.MILLISECONDS))
        val repo = repo(readTimeoutMs = 5_000).also { it.graceMs = 200 }
        val r = repo.lookup(q(davutpasa, davutpasaBearing)) as DataResult.Success
        assertEquals(30, r.data.limit!!.kmh)
        assertTrue(r.provenance.fromCache)
    }

    @Test fun prefetchLoadsTheCurrentTileOnce() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val repo = repo()
        repo.prefetch(davutpasa)
        repo.prefetch(livingStreet) // same tile, now cached
        assertEquals(1, server.requestCount)
        assertTrue((repo.lookup(q(davutpasa, davutpasaBearing)) as DataResult.Success).provenance.fromCache)
    }
}
