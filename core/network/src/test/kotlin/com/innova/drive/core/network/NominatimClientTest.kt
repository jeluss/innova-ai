package com.innova.drive.core.network

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimConfig
import com.innova.drive.core.network.geocode.NominatimReverseResponse
import com.innova.drive.core.network.geocode.ReverseGeocode
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class NominatimClientTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    @Test fun parsesTurkishAddress() = runTest {
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_kadikoy.json")))
        val c = NominatimClient(TestSupport.client(), TestSupport.json, { 0L }, NominatimConfig(server.url("/")))
        val r = c.reverse(GeoPoint(40.9909, 29.0303))!!
        assertEquals("İstanbul", r.province)
        assertEquals("Kadıköy", r.district)
        assertEquals(34, r.plateCode)
        assertEquals("tr", r.countryCode)
        assertEquals("Kadıköy, İstanbul", r.shortLabel)
        val req = server.takeRequest()
        assertTrue(req.path!!.startsWith("/reverse?format=jsonv2&lat=40.99090&lon=29.03030"))
        assertTrue(req.path!!.contains("accept-language=tr"))
    }

    @Test fun ankaraTownIsDistrict() {
        val json = """{"display_name":"x","address":{"suburb":"Eti Mahallesi","city":"Ankara","town":"Çankaya","province":"Ankara","ISO3166-2-lvl4":"TR-06","country_code":"tr"}}"""
        val r = ReverseGeocode.from(TestSupport.json.decodeFromString(NominatimReverseResponse.serializer(), json))
        assertEquals("Çankaya", r.district)
        assertEquals("Ankara", r.province)
        assertEquals(6, r.plateCode)
    }

    @Test fun sameCellIsServedFromMemoryAndRequestsAreSpaced() = runTest {
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_kadikoy.json")))
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_kadikoy.json")))
        val c = NominatimClient(TestSupport.client(), TestSupport.json, TimeSource { currentTime }, NominatimConfig(server.url("/"), minIntervalMs = 1_100))
        c.reverse(GeoPoint(40.9909, 29.0303))
        c.reverse(GeoPoint(40.9911, 29.0301)) // same ~1 km cell
        assertEquals(1, server.requestCount)
        val before = currentTime
        c.reverse(GeoPoint(39.93, 32.85))
        assertEquals(2, server.requestCount)
        assertTrue("second request must wait ≥ 1.1 s", currentTime - before >= 1_000)
    }

    @Test fun errorBodyGivesNull() = runTest {
        server.enqueue(MockResponse().setBody("""{"error":"Unable to geocode"}"""))
        val c = NominatimClient(TestSupport.client(), TestSupport.json, { 0L }, NominatimConfig(server.url("/")))
        assertNull(c.reverse(GeoPoint(35.0, 30.0)))
    }

    @Test fun httpErrorsMapToTypedErrors() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30"))
        val c = NominatimClient(TestSupport.client(), TestSupport.json, { 0L }, NominatimConfig(server.url("/")))
        try {
            c.reverse(GeoPoint(35.0, 30.0)); fail()
        } catch (e: Exception) {
            assertEquals(AppError.RateLimited(30), e.toAppError())
        }
    }
}
