package com.innova.drive.data.traffic.search

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimConfig
import com.innova.drive.core.network.toAppError
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class PlaceSourcesTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private val http = OkHttpClient.Builder().readTimeout(500, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build()
    private val ankara = GeoPoint(39.95, 32.75)
    private var now = 0L
    private val yandexKey = "yandex-test-key-123456"

    private val secrets = object : SecretStore {
        var value: String? = yandexKey
        override suspend fun get(key: SecretKey) = if (key == SecretKey.YANDEX_API_KEY) value else null
        override suspend fun put(key: SecretKey, value: String?) { this.value = value }
        override fun observeConfigured() = flowOf(emptySet<SecretKey>())
    }

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun nominatim() = NominatimPlaceSource(NominatimClient(http, json, { now }, NominatimConfig(server.url("/"), minIntervalMs = 0)))
    private fun yandex() = YandexPlaceSource(YandexGeocoderClient(http, json, YandexConfig(server.url("/"))), secrets, TimeSource { now })

    // ---- Nominatim (real fixtures, nominatim.openstreetmap.org 2026-12-16) ----

    @Test fun nominatim_sitesiRetriedWithoutGenericWord_realAnswer() = runTest {
        server.enqueue(MockResponse().setBody("[]")) // real answer for "Şenser Sitesi"
        server.enqueue(MockResponse().setBody(fixture("nominatim_senser_real.json")))
        val r = nominatim().search("Şenser Sitesi", ankara)
        assertEquals(1, r.size)
        assertEquals("Şenser Konutları", r[0].name)
        assertEquals("Ata Mahallesi, Yenimahalle, Ankara", r[0].address)
        assertEquals("osm:way:494859078", r[0].id)
        assertEquals(ankara.distanceTo(GeoPoint(39.9998302, 32.6040428)), r[0].distanceMeters!!, 0.5)
        assertEquals("Şenser Sitesi", server.takeRequest().requestUrl!!.queryParameter("q"))
        assertEquals("Şenser", server.takeRequest().requestUrl!!.queryParameter("q"))
    }

    @Test fun nominatim_realMultiResultAnswer() = runTest {
        server.enqueue(MockResponse().setBody(fixture("nominatim_atakule_real.json")))
        val r = nominatim().search("Atakule", ankara)
        assertEquals(3, r.size)
        assertEquals("Cinnah Caddesi, Çankaya Mahallesi, Çankaya, Ankara", r[0].address)
        assertTrue(r[0].isPoi) // man_made tower
        assertFalse(r[2].isPoi) // bus stop
        assertEquals(1, server.requestCount)
    }

    @Test fun nominatim_shortQueryMakesNoRequest() = runTest {
        assertEquals(emptyList<Any>(), nominatim().search("ab", ankara))
        assertEquals(0, server.requestCount)
    }

    @Test fun nominatim_errorsThrow() = runTest {
        val src = nominatim()
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(AppError.Http(500), failure { src.search("birinci", ankara) })
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppError.Timeout, failure { src.search("ikinci", ankara) })
        server.enqueue(MockResponse().setBody("[{\"lat\":"))
        assertTrue(failure { src.search("üçüncü", ankara) } is AppError.Parse)
    }

    @Test fun nominatim_offlineServedFromMemory() = runTest {
        server.enqueue(MockResponse().setBody(fixture("nominatim_senser_real.json")))
        val src = nominatim()
        src.search("Şenser", ankara)
        server.shutdown()
        assertEquals("Şenser Konutları", src.search("Şenser", ankara).single().name)
    }

    // ---- Yandex (documented shape; not yet verified with a real key) ----

    @Test fun yandex_parsesDocumentedShape_andRequestShape() = runTest {
        server.enqueue(MockResponse().setBody(fixture("yandex_geocode_doc_shape.json")))
        val r = yandex().search("Şenser Sitesi", ankara)!!
        assertEquals(2, r.size)
        assertEquals("Şenser Sitesi", r[0].name)
        assertEquals("Ata Mahallesi, Yenimahalle, Ankara", r[0].address)
        assertEquals(39.99983, r[0].location.latitude, 1e-6)
        assertEquals(32.604043, r[0].location.longitude, 1e-6)
        assertTrue(r[0].isPoi)
        assertFalse(r[1].isPoi)
        val u = server.takeRequest().requestUrl!!
        assertEquals("/1.x/", u.encodedPath)
        assertEquals("json", u.queryParameter("format"))
        assertEquals("Şenser Sitesi", u.queryParameter("geocode"))
        assertEquals("tr_TR", u.queryParameter("lang"))
        assertEquals("32.75000,39.95000", u.queryParameter("ll"))
        assertEquals(yandexKey, u.queryParameter("apikey"))
    }

    @Test fun yandex_withoutKeyIsNotConfigured_noRequest() = runTest {
        secrets.value = null
        assertNull(yandex().search("Şenser", ankara))
        assertEquals(0, server.requestCount)
    }

    @Test fun yandex_errorsThrow_withoutKeyInError() = runTest {
        val src = yandex()
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"statusCode":403,"error":"Forbidden","message":"Invalid key"}"""))
        val e = failure { src.search("birinci", ankara) }
        assertEquals(AppError.Http(403), e)
        assertFalse(e.toString().contains(yandexKey))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(AppError.Timeout, failure { src.search("ikinci", ankara) })
        server.enqueue(MockResponse().setBody("""{"statusCode":400,"error":"Bad Request","message":"Missing apikey"}"""))
        assertTrue(failure { src.search("üçüncü", ankara) } is AppError.Parse)
    }

    @Test fun yandex_memoisedTenMinutes_offline() = runTest {
        server.enqueue(MockResponse().setBody(fixture("yandex_geocode_doc_shape.json")))
        val src = yandex()
        src.search("Şenser Sitesi", ankara)
        server.shutdown()
        now = 5 * 60_000L
        assertEquals(2, src.search("şenser sitesi", ankara)!!.size)
    }

    private suspend fun failure(block: suspend () -> Unit): AppError {
        try {
            block()
        } catch (e: Exception) {
            return e.toAppError()
        }
        fail("expected failure")
        error("unreachable")
    }
}
