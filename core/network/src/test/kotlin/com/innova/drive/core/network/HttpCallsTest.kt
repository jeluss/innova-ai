package com.innova.drive.core.network

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.AppError
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HttpCallsTest {
    private val server = MockWebServer()
    @get:Rule val tmp = TemporaryFolder()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    @Serializable data class Item(val a: Int)

    private fun req() = Request.Builder().url(server.url("/x")).build()

    @Test fun decodesJson() = runTest {
        server.enqueue(MockResponse().setBody("""{"a":3,"extra":true}"""))
        assertEquals(Item(3), TestSupport.client().fetchJson(req(), TestSupport.json, Item.serializer()))
    }

    @Test fun statusCodesMap() = runTest {
        val cases = mapOf(401 to AppError.Http(401), 403 to AppError.Http(403), 404 to AppError.NoData, 500 to AppError.Http(500), 429 to AppError.RateLimited(null))
        for ((code, expected) in cases) {
            server.enqueue(MockResponse().setResponseCode(code))
            try {
                TestSupport.client().fetchText(req()); fail()
            } catch (e: Exception) {
                assertEquals(expected, e.toAppError())
                assertEquals(code >= 500 || code == 429, e.isTransient())
            }
        }
    }

    @Test fun htmlInsteadOfJsonIsParseError() = runTest {
        server.enqueue(MockResponse().setBody("<html>busy</html>"))
        try {
            TestSupport.client().fetchJson(req(), TestSupport.json, Item.serializer()); fail()
        } catch (e: Exception) {
            assertTrue(e.toAppError() is AppError.Parse)
        }
    }

    @Test fun retryTransientRetriesThenSucceeds() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody("""{"a":1}"""))
        val r = retryTransient(maxAttempts = 3, backoff = Backoff(10, 20)) { TestSupport.client().fetchJson(req(), TestSupport.json, Item.serializer()) }
        assertEquals(Item(1), r)
        assertEquals(3, server.requestCount)
    }

    @Test fun retryTransientDoesNotRetryClientErrors() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        try {
            retryTransient(backoff = Backoff(10, 20)) { TestSupport.client().fetchText(req()) }; fail()
        } catch (e: HttpStatusException) {
            assertEquals(403, e.code)
        }
        assertEquals(1, server.requestCount)
    }

    @Test fun exceptionMessagesNeverContainBody() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"key":"SECRET-123"}"""))
        try {
            TestSupport.client().fetchText(req()); fail()
        } catch (e: IOException) {
            assertTrue(!e.message.orEmpty().contains("SECRET"))
        }
    }

    @Test fun cacheStoreRoundTripsAndSurvivesNewInstance() = runTest {
        val dir = File(tmp.root, "c")
        val ser = ListSerializer(String.serializer())
        val a = CacheStore(dir, TestSupport.json)
        assertNull(a.read("k", ser))
        a.write("k", listOf("x", "y"), ser, savedAtMillis = 1_000)
        val e = CacheStore(dir, TestSupport.json).read("k", ser)!!
        assertEquals(listOf("x", "y"), e.value)
        assertEquals(1_000, e.savedAtMillis)
        assertTrue(e.isFresh(nowMillis = 1_500, ttlMillis = 1_000))
        assertTrue(!e.isFresh(nowMillis = 2_500, ttlMillis = 1_000))
        a.remove("k")
        assertNull(CacheStore(dir, TestSupport.json).read("k", ser))
    }

    @Test fun cacheStoreIgnoresCorruptFiles() = runTest {
        val dir = File(tmp.root, "c2").apply { mkdirs() }
        val store = CacheStore(dir, TestSupport.json)
        store.write("k", "v", String.serializer(), 1)
        dir.listFiles()!!.forEach { it.writeText("{not json") }
        assertNull(CacheStore(dir, TestSupport.json).read("k", String.serializer()))
    }

    @Test fun redactorHidesKeys() {
        assertEquals("GET /x?point=███&key=███&unit=KMPH", RedactingLoggingInterceptor.redact("GET /x?point=1,2&key=abc123&unit=KMPH"))
        assertEquals(
            "GET https://api.open-meteo.com/v1/forecast?latitude=███&longitude=███&current=temperature_2m",
            RedactingLoggingInterceptor.redact("GET https://api.open-meteo.com/v1/forecast?latitude=40.9909&longitude=29.0303&current=temperature_2m"),
        )
        assertEquals("POST /path/███/x", RedactingLoggingInterceptor.redact("POST /path/40.990900,29.030300/x"))
    }
}
