package com.innova.drive.core.network

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import okhttp3.Request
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

/** Stale-while-revalidate behaviour of [cacheFirst] / [cacheFirstFlow] against a real HTTP server. */
class CacheFirstTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var cache: CacheStore
    private val client = TestSupport.client(readTimeoutMs = 3_000)

    private val t0 = 1_800_000_000_000L
    private val policy = CachePolicy(ttlMillis = 10 * 60_000L, serveStaleMillis = 60 * 60_000L, maxStaleMillis = 24 * 60 * 60_000L, graceMillis = 300)

    @Before fun start() {
        server.start()
        cache = CacheStore(tmp.root, TestSupport.json)
    }

    @After fun stop() = server.shutdown()

    private fun request(now: Long, force: Boolean = false, p: CachePolicy = policy) = CacheFirstRequest(
        cache = cache,
        key = "k",
        serializer = String.serializer(),
        nowMillis = now,
        policy = p,
        forceRefresh = force,
        sourceName = "test",
        fetch = { client.fetchText(Request.Builder().url(server.url("/data")).build()) },
        map = { it.uppercase() },
    )

    @Test fun freshCacheIsServedWithoutNetwork() = runTest {
        cache.write("k", "cached", String.serializer(), t0)
        val r = cacheFirst(request(t0 + 60_000)) as DataResult.Success
        assertEquals("CACHED", r.data)
        assertTrue(r.provenance.fromCache)
        assertEquals(0, server.requestCount)
    }

    @Test fun staleCopyIsReturnedWithinGraceWhileSlowRefreshCompletesInBackground() = runTest {
        cache.write("k", "old", String.serializer(), t0)
        server.enqueue(MockResponse().setBody("new").setHeadersDelay(1_200, TimeUnit.MILLISECONDS))
        val started = System.nanoTime()
        val r = cacheFirst(request(t0 + 20 * 60_000L)) as DataResult.Success
        val waitedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals("OLD", r.data)
        assertTrue(r.provenance.fromCache)
        assertEquals(Instant.ofEpochMilli(t0), r.provenance.fetchedAt) // real age, never "now"
        assertTrue("waited $waitedMs ms", waitedMs < 1_100)
        // The refresh keeps running after the caller returned and fills the cache.
        while (cache.isRefreshing("k")) Thread.sleep(20)
        assertEquals("new", cache.read("k", String.serializer())!!.value)
    }

    @Test fun fastNetworkBeatsTheStaleCopy() = runTest {
        cache.write("k", "old", String.serializer(), t0)
        server.enqueue(MockResponse().setBody("new"))
        val r = cacheFirst(request(t0 + 20 * 60_000L, p = policy.copy(graceMillis = 3_000))) as DataResult.Success
        assertEquals("NEW", r.data)
        assertFalse(r.provenance.fromCache)
    }

    @Test fun failureReturnsLastGoodCopyAsErrorCached() = runTest {
        cache.write("k", "old", String.serializer(), t0)
        server.enqueue(MockResponse().setResponseCode(503))
        val r = cacheFirst(request(t0 + 2 * 60 * 60_000L)) as DataResult.Error // older than serveStale → network first
        assertEquals(AppError.Http(503), r.error)
        assertEquals("OLD", r.cached)
        assertEquals(Instant.ofEpochMilli(t0), r.cachedProvenance!!.fetchedAt)
    }

    @Test fun tooOldCopyIsNotReturned() = runTest {
        cache.write("k", "old", String.serializer(), t0)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val r = cacheFirst(request(t0 + 2 * 24 * 60 * 60_000L)) as DataResult.Error
        assertEquals(null, r.cached)
    }

    @Test fun flowEmitsStaleThenFresh() = runTest {
        cache.write("k", "old", String.serializer(), t0)
        server.enqueue(MockResponse().setBody("new").setHeadersDelay(300, TimeUnit.MILLISECONDS))
        cacheFirstFlow(request(t0 + 20 * 60_000L)).test {
            val first = awaitItem() as DataResult.Success
            assertEquals("OLD", first.data)
            assertTrue(first.provenance.fromCache)
            val second = awaitItem() as DataResult.Success
            assertEquals("NEW", second.data)
            assertFalse(second.provenance.fromCache)
            awaitComplete()
        }
    }

    @Test fun flowWithFreshCacheEmitsOnceWithoutNetwork() = runTest {
        cache.write("k", "cached", String.serializer(), t0)
        cacheFirstFlow(request(t0 + 1_000)).test {
            assertEquals("CACHED", (awaitItem() as DataResult.Success).data)
            awaitComplete()
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun flowFailureAfterStaleEmitsErrorWithCachedCopy() = runTest {
        cache.write("k", "old", String.serializer(), t0)
        server.enqueue(MockResponse().setResponseCode(500))
        cacheFirstFlow(request(t0 + 20 * 60_000L)).test {
            assertEquals("OLD", (awaitItem() as DataResult.Success).data)
            val err = awaitItem() as DataResult.Error
            assertEquals(AppError.Http(500), err.error)
            assertEquals("OLD", err.cached)
            awaitComplete()
        }
    }

    @Test fun concurrentIdenticalRefreshesShareOneRequest() = runTest {
        server.enqueue(MockResponse().setBody("one").setHeadersDelay(300, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("two"))
        val results = (1..5).map { async { cacheFirst(request(t0)) } }.awaitAll()
        assertTrue(results.all { (it as DataResult.Success).data == "ONE" })
        assertEquals(1, server.requestCount)
    }

    @Test fun forceRefreshIgnoresFreshCache() = runTest {
        cache.write("k", "cached", String.serializer(), t0)
        server.enqueue(MockResponse().setBody("forced"))
        val r = cacheFirst(request(t0 + 1_000, force = true)) as DataResult.Success
        assertEquals("FORCED", r.data)
        assertEquals(1, server.requestCount)
    }

    @Test fun unmappablePayloadIsNotStored() = runTest {
        server.enqueue(MockResponse().setBody("bad"))
        val r = cacheFirst(
            CacheFirstRequest(cache, "k", String.serializer(), t0, policy, false, "test",
                fetch = { client.fetchText(Request.Builder().url(server.url("/data")).build()) },
                map = { require(it != "bad") { "missing field" }; it }),
        ) as DataResult.Error
        assertTrue(r.error is AppError.Parse)
        assertEquals(null, cache.read("k", String.serializer()))
    }
}
