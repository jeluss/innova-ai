package com.innova.drive.data.radio

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.AppError
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.toAppError
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RadioBrowserClientTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private val a = MockWebServer()
    private val b = MockWebServer()
    private var now = 1_796_700_000_000L
    private val stationsBody by lazy { javaClass.classLoader!!.getResource("fixtures/radio_tr_top.json")!!.readText() }
    private val servers = """[{"ip":"10.0.0.1","name":"a.api.radio-browser.info"},{"ip":"10.0.0.2","name":"b.api.radio-browser.info"}]"""

    @Before fun start() { a.start(); b.start() }
    @After fun stop() { a.shutdown(); b.shutdown() }

    private fun client(discovered: List<String> = listOf("a.api.radio-browser.info"), cache: CacheStore = CacheStore(tmp.root, json)) = RadioBrowserClient(
        OkHttpClient.Builder().readTimeout(700, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),
        json,
        cache,
        { discovered },
        { now },
        RadioBrowserConfig(
            bootstrapHosts = listOf("b.api.radio-browser.info"),
            baseUrlFor = { host -> if (host.startsWith("a.")) a.url("/") else b.url("/") },
        ),
        Backoff(1, 2),
    )

    private val seen = mutableMapOf<MockWebServer, MutableList<String>>()

    private fun serve(server: MockWebServer, stations: () -> MockResponse) {
        val log = java.util.Collections.synchronizedList(mutableListOf<String>())
        seen[server] = log
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = log.also { it += request.path!! }.let { when {
                request.path == "/json/servers" -> MockResponse().setBody(servers)
                request.path!!.startsWith("/json/stations/") -> stations()
                request.path!!.startsWith("/json/url/") -> MockResponse().setBody("""{"ok":true,"message":"retrieved station url"}""")
                else -> MockResponse().setResponseCode(404)
            } }
        }
    }

    private fun paths(server: MockWebServer): List<String> = seen[server].orEmpty().toList()

    @Test fun categoryRequestsUseVerifiedEndpoints() = runTest {
        serve(a) { MockResponse().setBody(stationsBody) }
        val c = client()
        assertEquals(3, c.popularInCountry("TR", 40).size)
        c.byLanguage("turkish", 40)
        c.topVoted(40)
        c.byTag("jazz", 40)
        c.searchByName("kral fm", 10)
        c.click("fb1fd397-78fd-11ea-8a3b-52543be04c81")
        assertEquals(
            listOf(
                "/json/servers",
                "/json/stations/bycountrycodeexact/TR?order=clickcount&reverse=true&hidebroken=true&limit=40",
                "/json/stations/search?language=turkish&order=clickcount&reverse=true&hidebroken=true&limit=40",
                "/json/stations/topvote/40?hidebroken=true",
                "/json/stations/search?tag=jazz&tagExact=true&order=clickcount&reverse=true&hidebroken=true&limit=40",
                "/json/stations/search?name=kral%20fm&hidebroken=true&order=clickcount&reverse=true&limit=10",
                "/json/url/fb1fd397-78fd-11ea-8a3b-52543be04c81",
            ),
            paths(a),
        )
        val s = c.popularInCountry("TR", 1).first()
        assertEquals("fb1fd397-78fd-11ea-8a3b-52543be04c81", s.stationUuid)
        assertEquals(1, s.hls)
        assertEquals(1, s.lastCheckOk)
    }

    @Test fun serverListIsCachedForADay() = runTest {
        serve(a) { MockResponse().setBody("[]") }
        val cache = CacheStore(tmp.root, json)
        client(cache = cache).topVoted(5)
        client(cache = cache).topVoted(5)
        assertEquals(1, paths(a).count { it == "/json/servers" })
        now += 25 * 60 * 60_000L
        client(cache = cache).topVoted(5)
        assertEquals(2, paths(a).count { it == "/json/servers" })
    }

    private suspend fun failsOverOn(response: () -> MockResponse) {
        serve(a, response)
        serve(b) { MockResponse().setBody(stationsBody) }
        val c = client()
        assertEquals(3, c.popularInCountry("TR", 10).size)
        assertTrue(b.requestCount >= 1)
    }

    @Test fun failoverOn5xx() = runTest { failsOverOn { MockResponse().setResponseCode(503) } }
    @Test fun failoverOn429() = runTest { failsOverOn { MockResponse().setResponseCode(429) } }
    @Test fun failoverOnTimeout() = runTest { failsOverOn { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) } }
    @Test fun failoverOnHtmlErrorPage() = runTest { failsOverOn { MockResponse().setBody("<html>502 Bad Gateway</html>") } }
    @Test fun failoverOnMalformedJson() = runTest { failsOverOn { MockResponse().setBody("""[{"stationuuid": """) } }

    @Test fun rememberLastWorkingHost() = runTest {
        serve(a) { MockResponse().setResponseCode(500) }
        serve(b) { MockResponse().setBody("[]") }
        val c = client()
        c.topVoted(5)
        val aBefore = a.requestCount
        c.topVoted(5)
        assertEquals(aBefore, a.requestCount)
    }

    @Test fun clientErrorIsNotRetriedElsewhere() = runTest {
        serve(a) { MockResponse().setResponseCode(400) }
        serve(b) { MockResponse().setBody(stationsBody) }
        try {
            client().topVoted(5)
            fail()
        } catch (e: Exception) {
            assertEquals(AppError.Http(400), e.toAppError())
        }
        assertEquals(0, paths(b).count { it.startsWith("/json/stations") })
    }

    @Test fun allHostsDownGivesLastError() = runTest {
        serve(a) { MockResponse().setResponseCode(502) }
        serve(b) { MockResponse().setResponseCode(503) }
        try {
            client().topVoted(5)
            fail()
        } catch (e: Exception) {
            assertEquals(AppError.Http(503), e.toAppError())
        }
    }
}
