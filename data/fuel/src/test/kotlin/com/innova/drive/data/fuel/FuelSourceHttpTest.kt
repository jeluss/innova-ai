package com.innova.drive.data.fuel

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.network.toAppError
import com.innova.drive.data.fuel.FuelTestSupport.KADIKOY
import com.innova.drive.data.fuel.FuelTestSupport.client
import com.innova.drive.data.fuel.FuelTestSupport.fixture
import com.innova.drive.data.fuel.FuelTestSupport.json
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.source.AytemizSource
import com.innova.drive.data.fuel.source.EpdkLpgSource
import com.innova.drive.data.fuel.source.EpdkPetrolSource
import com.innova.drive.data.fuel.source.FuelPriceSource
import com.innova.drive.data.fuel.source.PetrolOfisiSource
import com.innova.drive.data.fuel.source.ShellSource
import com.innova.drive.data.fuel.source.TpSource
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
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
import org.junit.Test

/** Every price client against MockWebServer: success, 4xx, 429, 5xx, timeout, malformed body. */
class FuelSourceHttpTest {
    private val server = MockWebServer()
    private val now = Instant.parse("2026-12-08T09:00:00Z").toEpochMilli()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun base(): HttpUrl = server.url("/")

    private val htmlSources: List<Pair<(HttpUrl) -> FuelPriceSource, String>> = listOf(
        { u: HttpUrl -> PetrolOfisiSource(client(), u) } to "po_istanbul.html",
        { u: HttpUrl -> TpSource(client(), u) } to "tp_istanbul.html",
        { u: HttpUrl -> AytemizSource(client(), u) } to "aytemiz_benzin.html",
    )

    private suspend fun errorOf(block: suspend () -> Unit): AppError {
        try {
            block()
        } catch (e: Exception) {
            return e.toAppError()
        }
        fail("expected failure")
        throw AssertionError()
    }

    @Test fun htmlSourcesSuccessAndRequestPaths() = runTest {
        val paths = mutableListOf<String>()
        for ((make, fx) in htmlSources) {
            server.enqueue(MockResponse().setBody(fixture(fx)))
            val m = make(base()).fetch(KADIKOY, now)
            assertTrue("$fx → $m", m.values.single().any { it.fuelType == FuelType.GASOLINE })
            paths += server.takeRequest().path!!
        }
        assertEquals(listOf("/akaryakit-fiyatlari/istanbul-akaryakit-fiyatlari", "/istanbul-akaryakit-fiyatlari", "/akaryakit-fiyatlari/benzin-fiyatlari"), paths)
    }

    @Test fun poSlugException() = runTest {
        server.enqueue(MockResponse().setBody("<html></html>"))
        val afyon = FuelRegion("Afyonkarahisar", "AFYONKARAHISAR", 3, null, null, null)
        assertTrue(PetrolOfisiSource(client(), base()).fetch(afyon, now).isEmpty())
        assertEquals("/akaryakit-fiyatlari/afyon-akaryakit-fiyatlari", server.takeRequest().path)
    }

    @Test fun htmlSourcesHttpErrors() = runTest {
        for ((make, _) in htmlSources) {
            server.enqueue(MockResponse().setResponseCode(403))
            assertEquals(AppError.Http(403), errorOf { make(base()).fetch(KADIKOY, now) })
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30"))
            assertEquals(AppError.RateLimited(30), errorOf { make(base()).fetch(KADIKOY, now) })
            server.enqueue(MockResponse().setResponseCode(503))
            assertEquals(AppError.Http(503), errorOf { make(base()).fetch(KADIKOY, now) })
        }
    }

    @Test fun htmlSourcesTimeout() = runTest {
        for ((make, _) in htmlSources) {
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            assertEquals(AppError.Timeout, errorOf { make(base()).fetch(KADIKOY, now) })
        }
    }

    @Test fun htmlSourcesMalformedPageGivesNoPrice() = runTest {
        for ((make, _) in htmlSources) {
            server.enqueue(MockResponse().setBody("<html><body><p>Bakım çalışması</p></body></html>"))
            assertTrue(make(base()).fetch(KADIKOY, now).isEmpty())
        }
    }

    private fun shellDispatcher(prices: MockResponse, sources: MockResponse = MockResponse().setBody(fixture("shell_sources.json"))) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl!!.encodedPath) {
            "/api/Public/counties" -> MockResponse().setBody(fixture("shell_counties_034.json"))
            "/api/Public/prices" -> prices
            "/api/Public/sources" -> sources
            else -> MockResponse().setResponseCode(404)
        }
    }

    @Test fun shellSuccessUsesCountyCodeAndEffectiveDate() = runTest {
        server.dispatcher = shellDispatcher(MockResponse().setBody(fixture("shell_prices_034022.json")))
        val m = ShellSource(client(), json, server.url("/api/")).fetch(KADIKOY, now)
        val prices = m.getValue("shell")
        assertEquals(3, prices.size)
        assertTrue(prices.all { it.updatedAt == Instant.parse("2026-12-07T21:00:00Z") })
        val urls = (1..server.requestCount).map { server.takeRequest().requestUrl!! }
        val priceReq = urls.single { it.encodedPath == "/api/Public/prices" }
        assertEquals("034", priceReq.queryParameter("citycode"))
        assertEquals("034022", priceReq.queryParameter("countycode"))
    }

    @Test fun shellWithoutDistrictMakesNoRequest() = runTest {
        val noDistrict = KADIKOY.copy(districtKey = null, districtName = null)
        assertTrue(ShellSource(client(), json, server.url("/api/")).fetch(noDistrict, now).isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test fun shellSourcesFailureFallsBackToFetchTime() = runTest {
        server.dispatcher = shellDispatcher(MockResponse().setBody(fixture("shell_prices_034022.json")), MockResponse().setResponseCode(500))
        val prices = ShellSource(client(), json, server.url("/api/")).fetch(KADIKOY, now).getValue("shell")
        assertTrue(prices.all { it.updatedAt == Instant.ofEpochMilli(now) })
    }

    @Test fun shellErrors() = runTest {
        val src = ShellSource(client(), json, server.url("/api/"))
        server.dispatcher = shellDispatcher(MockResponse().setResponseCode(401))
        assertEquals(AppError.Http(401), errorOf { src.fetch(KADIKOY, now) })
        server.dispatcher = shellDispatcher(MockResponse().setResponseCode(429))
        assertEquals(AppError.RateLimited(null), errorOf { src.fetch(KADIKOY, now) })
        server.dispatcher = shellDispatcher(MockResponse().setResponseCode(502))
        assertEquals(AppError.Http(502), errorOf { src.fetch(KADIKOY, now) })
        server.dispatcher = shellDispatcher(MockResponse().setBody("{\"products\": [ broken"))
        assertTrue(errorOf { src.fetch(KADIKOY, now) } is AppError.Parse)
        server.dispatcher = shellDispatcher(MockResponse().setBody("<html>error</html>"))
        assertTrue(errorOf { src.fetch(KADIKOY, now) } is AppError.Parse)
        server.dispatcher = shellDispatcher(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppError.Timeout, errorOf { src.fetch(KADIKOY, now) })
    }

    @Test fun epdkPetrolSoapRequest() = runTest {
        server.enqueue(MockResponse().setBody(fixture("epdk_petrol_342.xml")))
        val m = EpdkPetrolSource(client(), server.url("/soap")).fetch(KADIKOY, now)
        assertEquals(6, m.size)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("genelSorgu", req.getHeader("SOAPAction"))
        assertTrue(req.getHeader("Content-Type")!!.startsWith("text/xml"))
        val body = req.body.readUtf8()
        assertTrue(body, body.contains("<sorguNo>72</sorguNo><parametreler>341</parametreler>"))
    }

    @Test fun epdkLpgSoapRequestUsesIstanbulDate() = runTest {
        server.enqueue(MockResponse().setBody(fixture("epdk_lpg_06.xml")))
        val ankara = FuelRegion("Ankara", "ANKARA", 6, null, null, null)
        // 2026-12-08T22:30Z is already 9 December in Türkiye.
        val late = Instant.parse("2026-12-08T22:30:00Z").toEpochMilli()
        EpdkLpgSource(client(), server.url("/soap")).fetch(ankara, late)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("<sorguNo>54</sorguNo><parametreler>09/12/2026</parametreler><parametreler>6</parametreler>"))
    }

    @Test fun epdkUnknownIstanbulSideMakesNoRequest() = runTest {
        val unknown = FuelRegion("İstanbul", "ISTANBUL", 34, null, null, null)
        assertTrue(EpdkPetrolSource(client(), server.url("/soap")).fetch(unknown, now).isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test fun epdkErrors() = runTest {
        val src = EpdkPetrolSource(client(), server.url("/soap"))
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(AppError.NoData, errorOf { src.fetch(KADIKOY, now) })
        server.enqueue(MockResponse().setResponseCode(429))
        assertEquals(AppError.RateLimited(null), errorOf { src.fetch(KADIKOY, now) })
        server.enqueue(MockResponse().setResponseCode(500).setBody("<soap:Fault/>"))
        assertEquals(AppError.Http(500), errorOf { src.fetch(KADIKOY, now) })
        server.enqueue(MockResponse().setBody("<html>Bakım</html>"))
        assertTrue(errorOf { src.fetch(KADIKOY, now) } is AppError.Parse)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppError.Timeout, errorOf { src.fetch(KADIKOY, now) })
    }
}
