package com.innova.drive.core.network

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.geocode.MinIntervalGate
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class NominatimSearchTest {
    private val server = MockWebServer()
    private val ankara = GeoPoint(39.95, 32.75)

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client(time: TimeSource = TimeSource { 0L }, ua: String? = "INNOVA-Drive/9.9 (Android)") =
        NominatimClient(TestSupport.client(readTimeoutMs = 500), TestSupport.json, time, NominatimConfig(server.url("/"), userAgent = ua))

    /** Real answer for q=Şenser near Ankara (nominatim.openstreetmap.org, 2026-12-16). */
    @Test fun parsesRealSearchAnswer_andSendsPolicyParameters() = runTest {
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_senser_real.json")))
        val r = client().search("Şenser", ankara)
        assertEquals(1, r.size)
        assertEquals("Şenser Konutları", r[0].name)
        assertEquals("39.9998302", r[0].lat)
        assertEquals("Yenimahalle", r[0].address?.town)
        assertEquals("Ata Mahallesi", r[0].address?.suburb)
        val req = server.takeRequest()
        val u = req.requestUrl!!
        assertEquals(listOf("search"), u.pathSegments)
        assertEquals("Şenser", u.queryParameter("q"))
        assertEquals("jsonv2", u.queryParameter("format"))
        assertEquals("tr", u.queryParameter("countrycodes"))
        assertEquals("0", u.queryParameter("bounded"))
        assertEquals("32.5000,40.2000,33.0000,39.7000", u.queryParameter("viewbox"))
        assertEquals("INNOVA-Drive/9.9 (Android)", req.getHeader("User-Agent"))
    }

    @Test fun sameQueryWithinTenMinutesIsMemoised_evenOffline() = runTest {
        var now = 0L
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_senser_real.json")))
        val c = client(TimeSource { now })
        c.search("Şenser", ankara)
        now = 9 * 60_000L
        server.shutdown() // offline
        // Same text (case, spaces) in the same ~10 km area.
        assertEquals("Şenser Konutları", c.search("şenser ", GeoPoint(39.951, 32.751)).single().name)
        assertEquals(1, server.requestCount)
    }

    @Test fun memoExpiresAfterTtl() = runTest {
        var now = 0L
        server.enqueue(MockResponse().setBody("[]"))
        server.enqueue(MockResponse().setBody("[]"))
        val c = client(TimeSource { now })
        c.search("abc", null)
        now = 11 * 60_000L
        c.search("abc", null)
        assertEquals(2, server.requestCount)
    }

    @Test fun searchAndReverseShareTheOnePerSecondSpacing() = runTest {
        server.enqueue(MockResponse().setBody("[]"))
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_kadikoy.json")))
        server.enqueue(MockResponse().setBody("[]"))
        val c = client(TimeSource { currentTime })
        val t0 = currentTime
        c.search("birinci", null)
        c.reverse(GeoPoint(40.99, 29.03))
        c.search("ikinci", null)
        assertEquals(3, server.requestCount)
        assertTrue("three requests need ≥ 2 × 1.1 s", currentTime - t0 >= 2_200)
    }

    @Test fun httpErrorTimeoutAndMalformedThrowTypedErrors() = runTest {
        val c = client()
        server.enqueue(MockResponse().setResponseCode(503))
        expect(AppError.Http(503)) { c.search("bir", null) }
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        expect(AppError.Timeout) { c.search("iki", null) }
        server.enqueue(MockResponse().setBody("<html>busy</html>"))
        try {
            c.search("üç", null); fail()
        } catch (e: Exception) {
            assertTrue(e.toAppError() is AppError.Parse)
        }
    }

    @Test fun gateSpacesConcurrentCallers() = runTest {
        val gate = MinIntervalGate(1_000, TimeSource { currentTime })
        val starts = mutableListOf<Long>()
        val jobs = (1..3).map { async { gate.run { starts += currentTime } } }
        jobs.forEach { it.await() }
        assertEquals(3, starts.size)
        assertTrue(starts[1] - starts[0] >= 1_000)
        assertTrue(starts[2] - starts[1] >= 1_000)
    }

    private suspend fun expect(error: AppError, block: suspend () -> Unit) {
        try {
            block(); fail("expected $error")
        } catch (e: Exception) {
            assertEquals(error, e.toAppError())
        }
    }
}
