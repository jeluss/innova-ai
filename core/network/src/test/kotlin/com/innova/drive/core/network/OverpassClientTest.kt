package com.innova.drive.core.network

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import com.innova.drive.core.network.overpass.OverpassQueryBuilder
import com.innova.drive.core.network.overpass.TagSelector
import java.net.URLDecoder
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OverpassClientTest {
    private val primary = MockWebServer()
    private val mirror = MockWebServer()

    @Before fun start() { primary.start(); mirror.start() }
    @After fun stop() { primary.shutdown(); mirror.shutdown() }

    private fun client(readTimeoutMs: Long = 2_000) = OverpassClient(
        TestSupport.client(readTimeoutMs),
        TestSupport.json,
        OverpassConfig.of(listOf(primary.url("/api/interpreter"), mirror.url("/api/interpreter"))),
        Backoff(baseDelayMs = 10, maxDelayMs = 20),
        maxRounds = 2,
    )

    private val ql = OverpassQueryBuilder.around(GeoPoint(40.9909, 29.0303), 3000, listOf(TagSelector("amenity", "fuel")))

    @Test fun queryBuilderProducesAroundQuery() {
        assertEquals(
            "[out:json][timeout:10];(nwr[\"amenity\"=\"fuel\"](around:3000,40.990900,29.030300););out center tags qt;",
            ql,
        )
        val multi = OverpassQueryBuilder.around(GeoPoint(1.0, 2.0), 10, listOf(TagSelector("highway", "services"), TagSelector("highway", "rest_area")), limit = 50)
        assertTrue(multi.contains("nwr[\"highway\"=\"services\"](around:100,") && multi.endsWith("out center tags qt 50;"))
    }

    @Test fun parsesRealFuelResponse() = runTest {
        primary.enqueue(MockResponse().setBody(TestSupport.fixture("overpass_fuel_kadikoy.json")))
        val r = client().query(ql)
        assertEquals(16, r.elements.size)
        val shell = r.elements.first()
        assertEquals("node/772439779", shell.key)
        assertEquals("Shell", shell.tags["brand"])
        assertNotNull(shell.point())
        val body = primary.takeRequest().body.readUtf8()
        assertEquals(ql, URLDecoder.decode(body.removePrefix("data="), "UTF-8"))
    }

    @Test fun wayCenterIsUsed() = runTest {
        primary.enqueue(MockResponse().setBody("""{"elements":[{"type":"way","id":5,"center":{"lat":39.9,"lon":32.8},"tags":{"amenity":"parking"}}]}"""))
        val e = client().query(ql).elements.single()
        assertEquals(39.9, e.point()!!.latitude, 1e-9)
    }

    @Test fun htmlErrorPageWith200FailsOverToMirror() = runTest {
        primary.enqueue(MockResponse().setBody("<?xml version=\"1.0\"?><html><body>runtime error: open64</body></html>"))
        mirror.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        assertEquals(0, client().query(ql).elements.size)
        assertEquals(1, mirror.requestCount)
    }

    @Test fun rateLimitedThenSucceedsOnMirror() = runTest {
        primary.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "1"))
        mirror.enqueue(MockResponse().setBody("""{"elements":[{"type":"node","id":1,"lat":1.0,"lon":2.0}]}"""))
        assertEquals(1, client().query(ql).elements.size)
    }

    @Test fun gatewayTimeoutEverywhereIsReportedAfterRetries() = runTest {
        repeat(2) {
            primary.enqueue(MockResponse().setResponseCode(504))
            mirror.enqueue(MockResponse().setResponseCode(504))
        }
        try {
            client().query(ql)
            fail()
        } catch (e: Exception) {
            assertEquals(AppError.Http(504), e.toAppError())
        }
        assertEquals(2, primary.requestCount)
        assertEquals(2, mirror.requestCount)
    }

    @Test fun badRequestIsNotRetried() = runTest {
        primary.enqueue(MockResponse().setResponseCode(400))
        try {
            client().query(ql)
            fail()
        } catch (e: Exception) {
            assertEquals(AppError.Http(400), e.toAppError())
        }
        assertEquals(0, mirror.requestCount)
    }

    @Test fun malformedJsonEverywhereIsParseError() = runTest {
        repeat(2) {
            primary.enqueue(MockResponse().setBody("{\"elements\": [ {\"type\": "))
            mirror.enqueue(MockResponse().setBody("{\"elements\": 5}"))
        }
        try {
            client().query(ql)
            fail()
        } catch (e: Exception) {
            assertTrue(e.toAppError() is AppError.Parse)
        }
    }

    @Test fun timeoutIsReported() = runTest {
        repeat(2) {
            primary.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            mirror.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        }
        try {
            client(readTimeoutMs = 200).query(ql)
            fail()
        } catch (e: Exception) {
            // Message carries the full exception chain so CI-only differences are diagnosable.
            assertEquals(e.chainDescription(), AppError.Timeout, e.toAppError())
        }
    }

    private fun Throwable.chainDescription(): String = buildString {
        var t: Throwable? = this@chainDescription
        while (t != null) {
            append(t.javaClass.name).append(": ").append(t.message).append(" | suppressed=")
            append(t.suppressed.joinToString { it.javaClass.name + ": " + it.message }).append(" <- ")
            t = t.cause
        }
    }
}
