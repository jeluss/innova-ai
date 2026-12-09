package com.innova.drive.data.earthquake

import app.cash.turbine.test
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.EarthquakeAlertThreshold
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.CacheStore
import com.innova.drive.data.earthquake.EarthquakeTestSupport.Router
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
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

class EarthquakeAlertPollerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val router = Router()

    /** 22 min after the real AFAD M3.2 Göksun event (2026-12-09T16:38:05Z). */
    private var now = Instant.parse("2026-12-09T17:00:00Z").toEpochMilli()
    private val kahramanmaras = GeoPoint(37.5753, 36.9228)
    private val threshold = EarthquakeAlertThreshold(minMagnitude = 3.0, maxDistanceKm = 200.0, maxEventAgeMinutes = 60)

    @Before fun start() { server.dispatcher = router; server.start() }
    @After fun stop() = server.shutdown()

    private fun poller(): EarthquakeAlertPollerImpl {
        val cache = CacheStore(tmp.root, EarthquakeTestSupport.json)
        val time = TimeSource { now }
        val repo = EarthquakeRepositoryImpl(
            AfadClient(EarthquakeTestSupport.client(), EarthquakeTestSupport.json, server.url("/afad/filter")),
            KandilliClient(EarthquakeTestSupport.client(), server.url("/kandilli/lst0.asp")),
            cache,
            EarthquakeTestSupport.FakeSettings(),
            time,
            EarthquakeSourcesConfig(),
        )
        return EarthquakeAlertPollerImpl(repo, cache, time).also { it.backoff = Backoff(1_000, 4_000) }
    }

    @Test fun defaultsAreDocumentedValues() {
        val d = EarthquakeAlertThreshold.DEFAULT
        assertEquals(4.5, d.minMagnitude, 0.0)
        assertEquals(200.0, d.maxDistanceKm, 0.0)
        assertEquals(60L, d.maxEventAgeMinutes)
    }

    @Test fun alertsOnceForSignificantNearbyEvent() = runTest {
        val poller = poller()
        val first = poller.pollOnce(kahramanmaras, threshold)
        assertNull(first.error)
        assertFalse(first.shouldRetry)
        assertEquals(listOf("AFAD:736719"), first.newAlerts.map { it.event.id })
        assertEquals(2, first.newAlerts.single().event.reports.size) // AFAD + Kandilli
        now += 5 * 60_000L
        assertTrue(poller.pollOnce(kahramanmaras, threshold).newAlerts.isEmpty())
    }

    @Test fun alertedSetSurvivesNewInstance() = runTest {
        poller().pollOnce(kahramanmaras, threshold)
        now += 5 * 60_000L
        assertTrue(poller().pollOnce(kahramanmaras, threshold).newAlerts.isEmpty())
    }

    @Test fun sameEventFromSecondAgencyLaterIsNotAlertedAgain() = runTest {
        router.afad = { MockResponse().setResponseCode(503) }
        val poller = poller()
        val viaKandilli = poller.pollOnce(kahramanmaras, threshold)
        assertEquals(EarthquakeSource.KANDILLI, viaKandilli.newAlerts.single().event.primary)
        // One agency answered → the poll counts as done (no retry); the outage is visible in the repository feed.
        assertNull(viaKandilli.error)
        assertFalse(viaKandilli.shouldRetry)
        router.afad = { EarthquakeTestSupport.afadResponse() }
        now += 5 * 60_000L
        assertTrue(poller.pollOnce(kahramanmaras, threshold).newAlerts.isEmpty())
    }

    @Test fun farOrSmallOrOldEventsDoNotAlert() = runTest {
        val ankara = GeoPoint(39.93, 32.85) // Göksun is > 300 km away
        assertTrue(poller().pollOnce(ankara, threshold).newAlerts.isEmpty())
        tmp.root.listFiles()?.forEach { it.delete() }
        assertTrue(poller().pollOnce(kahramanmaras, threshold.copy(minMagnitude = 4.5)).newAlerts.isEmpty())
        now = Instant.parse("2026-12-09T18:30:00Z").toEpochMilli() // event now 112 min old
        tmp.root.listFiles()?.forEach { it.delete() }
        assertTrue(poller().pollOnce(kahramanmaras, threshold).newAlerts.isEmpty())
    }

    @Test fun noLocationMeansNoAlertAndNoRetry() = runTest {
        val r = poller().pollOnce(null, threshold)
        assertEquals(AppError.LocationUnavailable, r.error)
        assertFalse(r.shouldRetry)
        assertEquals(0, router.requests.size)
    }

    @Test fun offlineWithoutCacheAsksForRetry() = runTest {
        router.afad = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        router.kandilli = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        val r = poller().pollOnce(kahramanmaras, threshold)
        assertEquals(AppError.NoNetwork, r.error)
        assertTrue(r.shouldRetry)
        assertTrue(r.newAlerts.isEmpty())
    }

    @Test fun alertsFlowEmitsThenWaitsForInterval() = runTest {
        val poller = poller()
        val thresholds = MutableStateFlow(threshold)
        poller.alerts({ kahramanmaras }, thresholds, Duration.ofMinutes(1)).test {
            assertEquals("AFAD:736719", awaitItem().event.id)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
