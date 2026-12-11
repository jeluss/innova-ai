package com.innova.drive.core.network

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.overpass.GeoBox
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import com.innova.drive.core.network.overpass.OverpassEndpoint
import com.innova.drive.core.network.overpass.OverpassQueryBuilder
import com.innova.drive.core.network.overpass.TagSelector
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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

/** Hedging, health ranking, in-flight dedupe and regional coverage of [OverpassClient]. */
class OverpassFailoverTest {
    private val primary = MockWebServer()
    private val mirror = MockWebServer()
    private val here = GeoPoint(40.9909, 29.0303)
    private val ql = OverpassQueryBuilder.around(here, 3000, listOf(TagSelector("amenity", "fuel")))
    private val one = """{"elements":[{"type":"node","id":1,"lat":1.0,"lon":2.0}]}"""

    @Before fun start() { primary.start(); mirror.start() }
    @After fun stop() { primary.shutdown(); mirror.shutdown() }

    private fun client(
        hedgeDelayMs: Long = 300,
        attemptTimeoutMs: Long = 3_000,
        maxRounds: Int = 1,
        config: OverpassConfig = OverpassConfig.of(listOf(primary.url("/i"), mirror.url("/i")), hedgeDelayMs, attemptTimeoutMs, cooldownMs = 60_000),
    ) = OverpassClient(TestSupport.client(readTimeoutMs = 5_000), TestSupport.json, config, Backoff(5, 10), maxRounds)

    @Test fun slowPrimaryIsHedgedToMirror() = runTest {
        primary.enqueue(MockResponse().setBody("""{"elements":[]}""").setHeadersDelay(3, TimeUnit.SECONDS))
        mirror.enqueue(MockResponse().setBody(one))
        val started = System.nanoTime()
        val r = client().query(ql)
        val ms = (System.nanoTime() - started) / 1_000_000
        assertEquals(1, r.elements.size)
        assertTrue("took $ms ms", ms < 2_000)
        assertEquals(1, primary.requestCount)
        assertEquals(1, mirror.requestCount)
    }

    @Test fun hungInstanceCountsAsTimeoutAfterAttemptDeadline() = runTest {
        primary.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val c = client(attemptTimeoutMs = 400, config = OverpassConfig.of(listOf(primary.url("/i")), 300, 400, 60_000))
        val started = System.nanoTime()
        try {
            c.query(ql)
            fail()
        } catch (e: Exception) {
            assertEquals(AppError.Timeout, e.toAppError())
        }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test fun failedInstanceCoolsDownAndMovesToTheBack() = runTest {
        primary.enqueue(MockResponse().setResponseCode(504))
        mirror.enqueue(MockResponse().setBody(one))
        mirror.enqueue(MockResponse().setBody(one))
        val c = client()
        c.query(ql)
        assertEquals(listOf(mirror.url("/i").host + ":" + mirror.port), c.ranked(null).take(1).map { it.host + ":" + it.url.port })
        c.query(ql.replace("3000", "3100"))
        assertEquals(1, primary.requestCount) // not asked again while cooling down
        assertEquals(2, mirror.requestCount)
    }

    @Test fun identicalConcurrentQueriesAreSentOnce() = runTest {
        primary.enqueue(MockResponse().setBody(one).setHeadersDelay(200, TimeUnit.MILLISECONDS))
        val c = client(hedgeDelayMs = 5_000)
        val results = (1..4).map { async { c.query(ql) } }.awaitAll()
        assertTrue(results.all { it.elements.size == 1 })
        assertEquals(1, primary.requestCount + mirror.requestCount)
    }

    @Test fun runtimeErrorRemarkFailsOver() = runTest {
        primary.enqueue(MockResponse().setBody("""{"elements":[{"type":"node","id":9,"lat":1.0,"lon":2.0}],"remark":"runtime error: Query timed out in \"query\" at line 1 after 10 seconds."}"""))
        mirror.enqueue(MockResponse().setBody(one))
        assertEquals(1L, client().query(ql).elements.single().id)
        assertEquals(1, mirror.requestCount)
    }

    @Test fun duplicateQueryHtmlFailsOver() = runTest {
        primary.enqueue(MockResponse().setBody("<html><body><p><strong>Error</strong>: runtime error: open64: 0 Success /osm3s_osm_base Dispatcher_Client::request_read_and_idx::duplicate_query</p></body></html>"))
        mirror.enqueue(MockResponse().setBody(one))
        assertEquals(1, client().query(ql).elements.size)
    }

    @Test fun regionalInstanceIsUsedOnlyInsideItsAreaAndItsEmptyAnswerIsDoubleChecked() = runTest {
        val config = OverpassConfig(
            listOf(
                OverpassEndpoint(primary.url("/i"), coverage = GeoBox(36.0, 26.0, 42.0, 45.0)),
                OverpassEndpoint(mirror.url("/i")),
            ),
            hedgeDelayMs = 2_000,
        )
        val c = client(config = config)
        // Inside: a non-empty regional answer is used directly.
        primary.enqueue(MockResponse().setBody(one))
        assertEquals(1, c.query(ql, near = here).elements.size)
        assertEquals(0, mirror.requestCount)
        // Empty regional answer → the global instance is asked too and its answer wins.
        primary.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        mirror.enqueue(MockResponse().setBody(one))
        assertEquals(1, c.query(ql.replace("3000", "3300"), near = here).elements.size)
        assertEquals(1, mirror.requestCount)
        // Outside the box (or unknown area): the regional instance is not asked at all.
        val regionalBefore = primary.requestCount
        mirror.enqueue(MockResponse().setBody(one))
        c.query(ql.replace("3000", "3500"), near = GeoPoint(52.5, 13.4))
        mirror.enqueue(MockResponse().setBody(one))
        c.query(ql.replace("3000", "3600"))
        assertEquals(regionalBefore, primary.requestCount)
        // Empty regional answer and failing global instance → the empty answer is all there is.
        primary.enqueue(MockResponse().setBody("""{"elements":[]}"""))
        mirror.enqueue(MockResponse().setResponseCode(503))
        assertEquals(0, c.query(ql.replace("3000", "3400"), near = here).elements.size)
    }

    @Test fun nonTransientErrorStopsImmediately() = runTest {
        primary.enqueue(MockResponse().setResponseCode(400))
        try {
            client(maxRounds = 2).query(ql)
            fail()
        } catch (e: Exception) {
            assertEquals(AppError.Http(400), e.toAppError())
        }
        assertEquals(0, mirror.requestCount)
    }
}
