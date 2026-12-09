package com.innova.drive.data.earthquake

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.CacheStore
import com.innova.drive.data.earthquake.EarthquakeTestSupport.Router
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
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

class EarthquakeRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val router = Router()
    private var now = Instant.parse("2026-12-09T18:30:00Z").toEpochMilli()
    private val ankara = GeoPoint(39.93, 32.85)

    @Before fun start() { server.dispatcher = router; server.start() }
    @After fun stop() = server.shutdown()

    private fun repo(readTimeoutMs: Long = 2_000, config: EarthquakeSourcesConfig = EarthquakeSourcesConfig()) = EarthquakeRepositoryImpl(
        AfadClient(EarthquakeTestSupport.client(readTimeoutMs), EarthquakeTestSupport.json, server.url("/afad/apiv2/event/filter")),
        KandilliClient(EarthquakeTestSupport.client(readTimeoutMs), server.url("/kandilli/scripts/lst0.asp")),
        CacheStore(tmp.root, EarthquakeTestSupport.json),
        EarthquakeTestSupport.FakeSettings(),
        TimeSource { now },
        config,
    )

    @Test fun mergesBothSourcesNewestFirst() = runTest {
        val r = repo().recent(ankara, Duration.ofHours(24))
        r as DataResult.Success
        val feed = r.data
        assertTrue(feed.failedSources.isEmpty())
        assertTrue(feed.events.zipWithNext().all { (a, b) -> !a.time.isBefore(b.time) })
        assertTrue(feed.events.all { it.distanceKm != null })
        // 20 AFAD rows + 25 Kandilli rows, several matched pairs → fewer than 45 events.
        assertTrue(feed.events.size < 45)
        assertTrue(feed.events.any { it.reports.size == 2 })
        assertEquals("AFAD Deprem Dairesi Başkanlığı + Boğaziçi Ü. Kandilli Rasathanesi ve DAE", r.provenance.sourceName)
        assertFalse(r.provenance.fromCache)
    }

    @Test fun afadRequestCarriesTimeWindowButNeverTheUserPosition() = runTest {
        repo().recent(ankara, Duration.ofHours(6), minMagnitude = 2.5)
        val afadReq = router.requests.first { it.path!!.startsWith("/afad") }
        val url = afadReq.requestUrl!!
        assertEquals("2026-12-09T12:30:00", url.queryParameter("start"))
        assertEquals("2026-12-09T18:40:00", url.queryParameter("end"))
        assertEquals("timedesc", url.queryParameter("orderby"))
        assertEquals("json", url.queryParameter("format"))
        assertEquals("2.5", url.queryParameter("minmag"))
        assertNull(url.queryParameter("lat"))
        assertNull(url.queryParameter("lon"))
        router.requests.forEach { assertFalse(it.path!!.contains("39.93")) }
    }

    @Test fun windowAndMagnitudeFilterAppliedLocally() = runTest {
        val r = repo().recent(null, Duration.ofHours(3), minMagnitude = 2.0) as DataResult.Success
        val since = Instant.ofEpochMilli(now).minus(Duration.ofHours(3))
        assertTrue(r.data.events.isNotEmpty())
        assertTrue(r.data.events.all { !it.time.isBefore(since) && it.magnitude >= 2.0 })
        assertTrue(r.data.events.all { it.distanceKm == null })
    }

    @Test fun oneSourceDownStillSucceedsAndReportsIt() = runTest {
        router.afad = { MockResponse().setResponseCode(503) }
        val r = repo().recent(ankara) as DataResult.Success
        assertEquals(AppError.Http(503), r.data.failedSources[EarthquakeSource.AFAD])
        assertTrue(r.data.events.isNotEmpty())
        assertTrue(r.data.events.all { it.primary == EarthquakeSource.KANDILLI })
    }

    @Test fun bothDownWithoutCacheIsError() = runTest {
        router.afad = { MockResponse().setResponseCode(500) }
        router.kandilli = { MockResponse().setResponseCode(502) }
        val r = repo().recent(ankara) as DataResult.Error
        assertEquals(AppError.Http(500), r.error)
        assertNull(r.cached)
    }

    @Test fun timeoutMapsToTimeout() = runTest {
        router.afad = { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }
        val r = repo(readTimeoutMs = 200, config = EarthquakeSourcesConfig(kandilliEnabled = false)).recent(ankara) as DataResult.Error
        assertEquals(AppError.Timeout, r.error)
    }

    @Test fun malformedPayloadsAreParseErrors() = runTest {
        router.afad = { MockResponse().setBody("""[{"eventID":"1","latitude":"""") }
        router.kandilli = { MockResponse().setBody("<html>Sayfa bulunamadı</html>") }
        val r = repo().recent(ankara) as DataResult.Error
        assertTrue(r.error is AppError.Parse)
        val htmlInsteadOfJson = run {
            router.afad = { MockResponse().setBody("<html>Request Rejected</html>") }
            repo(config = EarthquakeSourcesConfig(kandilliEnabled = false)).recent(ankara, forceRefresh = true) as DataResult.Error
        }
        assertTrue(htmlInsteadOfJson.error is AppError.Parse)
    }

    @Test fun cachedWithinTtlThenStaleCacheWhenOffline() = runTest {
        val repo = repo()
        val first = repo.recent(ankara) as DataResult.Success
        val requestsAfterFirst = router.requests.size
        now += 60_000
        val second = repo.recent(ankara) as DataResult.Success
        assertTrue(second.provenance.fromCache)
        assertEquals(requestsAfterFirst, router.requests.size)

        now += 10 * 60_000L
        router.afad = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        router.kandilli = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        val offline = repo.recent(ankara) as DataResult.Error
        assertEquals(AppError.NoNetwork, offline.error)
        assertNotNull(offline.cached)
        assertEquals(first.data.events.map { it.id }, offline.cached!!.events.map { it.id })
        assertEquals(setOf(EarthquakeSource.AFAD, EarthquakeSource.KANDILLI), offline.cached!!.cachedSources)
        assertTrue(offline.cachedProvenance!!.fromCache)
    }

    @Test fun noSourceEnabledIsUnsupported() = runTest {
        val r = repo(config = EarthquakeSourcesConfig(afadEnabled = false, kandilliEnabled = false)).recent(ankara) as DataResult.Error
        assertTrue(r.error is AppError.Unsupported)
    }
}
