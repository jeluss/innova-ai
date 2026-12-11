package com.innova.drive.data.pharmacy

import app.cash.turbine.test
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimConfig
import com.innova.drive.core.network.geocode.ReverseGeocode
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PharmacyRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    /** 2026-12-09 21:00 Europe/Istanbul — same day as the recorded rosters. */
    private var now = Instant.parse("2026-12-09T18:00:00Z").toEpochMilli()
    private val izmirKonak = GeoPoint(38.4189, 27.1287)
    private val ankaraKizilay = GeoPoint(39.9208, 32.8541)

    private var izmir: () -> MockResponse = { MockResponse().setBody(fixture("izmir_nobetci.json")) }
    private var ankara: () -> MockResponse = { MockResponse().setBody(fixture("ankara_getPharmacies.json")) }
    private var overpass: () -> MockResponse = { MockResponse().setBody(fixture("overpass_pharmacy_ankara.json")) }
    private var nominatim: () -> MockResponse = { MockResponse().setBody(fixture("nominatim_kadikoy.json")) }
    private val requests = mutableListOf<RecordedRequest>()

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/izmir") -> izmir()
                    p.startsWith("/aeo") -> ankara()
                    p.startsWith("/overpass") -> overpass()
                    p.startsWith("/nominatim") -> nominatim()
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private val settings = object : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
    }

    private fun http(readTimeoutMs: Long = 2_000) = OkHttpClient.Builder()
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build()

    /** Test double standing in for Nominatim (the real client is exercised in [istanbulViaRealNominatimFixtureIsUnsupported]). */
    private fun geocoderFor(plate: Int?, country: String? = "tr") = ReverseGeocoder {
        ReverseGeocode(province = null, district = null, locality = null, countryCode = country, plateCode = plate, displayName = null)
    }

    private fun repo(geocoder: ReverseGeocoder = geocoderFor(35), readTimeoutMs: Long = 2_000): PharmacyRepositoryImpl {
        val client = http(readTimeoutMs)
        return PharmacyRepositoryImpl(
            setOf(
                IzmirOnDutySource(client, json, server.url("/izmir/api/ibb/nobetcieczaneler")),
                AnkaraOnDutySource(client, json, server.url("/aeo/")),
            ),
            geocoder,
            OverpassClient(client, json, OverpassConfig.of(listOf(server.url("/overpass/api/interpreter"))), Backoff(5, 10), maxRounds = 1),
            CacheStore(tmp.root, json),
            settings,
            TimeSource { now },
        )
    }

    @Test fun coverageListsOnlyVerifiedProvinces() {
        assertEquals(listOf(6, 35), repo().coverage.map { it.plateCode })
        assertEquals(listOf("Ankara", "İzmir"), repo().coverage.map { it.provinceName })
    }

    @Test fun izmirRealFixtureMapsAndSortsByDistance() = runTest {
        val r = repo().onDutyNear(izmirKonak) as DataResult.Success
        val list = r.data
        assertEquals(35, list.coverage.plateCode)
        assertEquals(LocalDate.of(2026, 12, 9), list.dutyDate)
        assertEquals(6, list.pharmacies.size)
        assertTrue(list.pharmacies.all { it.dutyStatus == PharmacyDutyStatus.ON_DUTY && it.location != null })
        assertTrue(list.pharmacies.zipWithNext().all { (a, b) -> a.distanceMeters!! <= b.distanceMeters!! })
        val evren = list.pharmacies.single { it.name == "ECZANE EVREN ECZANESİ" }
        assertEquals("02324691762", evren.phone)
        assertEquals("SERİNTEPE MH. 4321 SK. NO:2/C", evren.address)
        assertEquals("ALTINDAĞ", evren.district)
        assertEquals("24:00DEN SONRA- ÇAMDİBİ", evren.note)
        assertEquals(LocalDateTime.of(2026, 12, 9, 8, 0), evren.duty!!.startsAt)
        assertEquals("2026-12-09T08:00:00", evren.duty!!.sourceText)
        assertEquals(38.422834, evren.location!!.latitude, 1e-9) // LokasyonX = latitude
        assertEquals("İzmir Büyükşehir Belediyesi Açık Veri Portalı", r.provenance.sourceName)
    }

    @Test fun ankaraRealFixtureParsesHtmlFragment() = runTest {
        val r = repo(geocoderFor(6)).onDutyNear(ankaraKizilay) as DataResult.Success
        val list = r.data.pharmacies
        assertEquals(4, list.size)
        val doruk = list.single { it.name == "ÖZGÜR DORUK ECZANESİ" }
        assertEquals("Kazakistan Cad. No:3/A Emek/Çankaya/ANKARA", doruk.address)
        assertEquals("Gazi Tıp Fakültesi karşısı", doruk.note)
        assertEquals("03122154509", doruk.phone)
        assertEquals("Çankaya", doruk.district)
        assertEquals(39.93230224791, doruk.location!!.latitude, 1e-9)
        assertNull(doruk.duty!!.startsAt) // the chamber gives no hours → none invented
        assertEquals(LocalDate.of(2026, 12, 9), doruk.duty!!.date)
        val path = synchronized(requests) { requests.single { it.path!!.startsWith("/aeo") }.path }
        assertEquals("/aeo/getPharmacies/2026-12-09", path)
    }

    @Test fun ankaraEmptyRosterAndUnknownLayout() {
        val none = AnkaraOnDutySource.parse("<div class=\"petition-list\"></div><div class=\"petition-list-not-found\"><h4>Nöbetçi Eczane Bulunamadı</h4></div>", LocalDate.of(2026, 12, 9))
        assertTrue(none.isEmpty())
        val failed = runCatching { AnkaraOnDutySource.parse("<html>Bakımdayız</html>", LocalDate.of(2026, 12, 9)) }
        assertTrue(failed.isFailure)
    }

    @Test fun unsupportedProvinceIsTypedErrorWithoutNetwork() = runTest {
        val r = repo(geocoderFor(34)).onDutyNear(GeoPoint(40.99, 29.03)) as DataResult.Error
        assertEquals(AppError.Unsupported("pharmacy-duty:34"), r.error)
        assertTrue(synchronized(requests) { requests.isEmpty() })
        val abroad = repo(geocoderFor(null, country = "gr")).onDutyNear(GeoPoint(37.98, 23.72)) as DataResult.Error
        assertTrue(abroad.error is AppError.Unsupported)
    }

    @Test fun istanbulViaRealNominatimFixtureIsUnsupported() = runTest {
        val nominatimClient = NominatimClient(http(), json, TimeSource { now }, NominatimConfig(server.url("/nominatim/"), minIntervalMs = 0))
        val r = repo(nominatimClient).onDutyNear(GeoPoint(40.9909, 29.0303)) as DataResult.Error
        assertEquals(AppError.Unsupported("pharmacy-duty:34"), r.error)
    }

    @Test fun geocoderFailureIsTypedError() = runTest {
        val r = repo(ReverseGeocoder { throw java.net.UnknownHostException("x") }).onDutyNear(izmirKonak) as DataResult.Error
        assertEquals(AppError.NoNetwork, r.error)
        val sea = repo(ReverseGeocoder { null }).onDutyNear(izmirKonak) as DataResult.Error
        assertEquals(AppError.LocationUnavailable, sea.error)
    }

    @Test fun cachedPerProvinceAndDay() = runTest {
        val repo = repo()
        repo.onDutyInProvince(35, izmirKonak)
        now += 10 * 60_000L
        val cached = repo.onDutyInProvince(35, null) as DataResult.Success
        assertTrue(cached.provenance.fromCache)
        assertEquals(1, synchronized(requests) { requests.size })
        // Next calendar day (Europe/Istanbul): new key → network again, never yesterday's roster as fresh.
        now = Instant.parse("2026-12-10T06:00:00Z").toEpochMilli()
        repo.onDutyInProvince(35, null)
        assertEquals(2, synchronized(requests) { requests.size })
    }

    @Test fun httpErrorWithSameDayCacheReturnsStale() = runTest {
        val repo = repo()
        repo.onDutyInProvince(35, izmirKonak)
        now += 60 * 60_000L
        izmir = { MockResponse().setResponseCode(500) }
        val r = repo.onDutyInProvince(35, izmirKonak) as DataResult.Error
        assertEquals(AppError.Http(500), r.error)
        assertEquals(6, r.cached!!.pharmacies.size)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test fun timeoutAndOffline() = runTest {
        izmir = { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }
        assertEquals(AppError.Timeout, (repo(readTimeoutMs = 200).onDutyInProvince(35, null) as DataResult.Error).error)
        izmir = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        val offline = repo().onDutyInProvince(35, null) as DataResult.Error
        assertEquals(AppError.NoNetwork, offline.error)
        assertNull(offline.cached)
    }

    @Test fun malformedJsonIsParseError() = runTest {
        izmir = { MockResponse().setBody("""[{"Adi":"X","Tarih":""") }
        assertTrue((repo().onDutyInProvince(35, null) as DataResult.Error).error is AppError.Parse)
        ankara = { MockResponse().setBody("""{"status":"error"}""") }
        assertTrue((repo().onDutyInProvince(6, null) as DataResult.Error).error is AppError.Parse)
    }

    @Test fun outdatedRosterIsNotPresentedAsOnDuty() = runTest {
        now = Instant.parse("2026-12-12T09:00:00Z").toEpochMilli() // fixture says 2026-12-09
        assertEquals(AppError.NoData, (repo().onDutyInProvince(35, null) as DataResult.Error).error)
    }

    @Test fun osmFallbackIsNeverOnDuty() = runTest {
        val r = repo().nearbyDutyUnknown(ankaraKizilay, 3_000) as DataResult.Success
        val list = r.data
        assertEquals(4, list.size) // the tyre shop in the recorded response is filtered out
        assertTrue(list.all { it.dutyStatus == PharmacyDutyStatus.UNKNOWN && it.duty == null })
        assertEquals("Altınay Eczanesi", list.single { it.phone == "+903124352727" }.name)
        assertTrue(list.zipWithNext().all { (a, b) -> a.distanceMeters!! <= b.distanceMeters!! })
        val q = URLDecoder.decode(synchronized(requests) { requests.single() }.body.readUtf8().removePrefix("data="), "UTF-8")
        assertTrue(q.contains("nwr[\"amenity\"=\"pharmacy\"](around:3000,"))
        assertEquals(PharmacyRepositoryImpl.OSM_SOURCE, r.provenance.sourceName)
    }

    @Test fun osmFallbackErrors() = runTest {
        overpass = { MockResponse().setResponseCode(429) }
        assertTrue((repo().nearbyDutyUnknown(ankaraKizilay) as DataResult.Error).error is AppError.RateLimited)
        overpass = { MockResponse().setBody("<html>runtime error</html>") }
        val r = repo().nearbyDutyUnknown(ankaraKizilay, forceRefresh = true) as DataResult.Error
        assertTrue(r.error is AppError.Parse)
        assertFalse(r.cached != null)
    }

    @Test fun phoneNormalisation() {
        assertEquals("02324691762", normalizePhone("0232 469 17 62"))
        assertEquals("+903124352727", normalizePhone("+90 312 435 27 27"))
        assertNull(normalizePhone("-"))
        assertNotNull(normalizePhone("05559893544"))
    }

    private fun requestsTo(prefix: String) = synchronized(requests) { requests.count { it.path.orEmpty().startsWith(prefix) } }

    @Test fun prefetchWarmsDutyListOfCoveredProvince() = runTest {
        val repo = repo()
        repo.prefetch(izmirKonak)
        assertEquals(1, requestsTo("/izmir"))
        assertEquals(0, requestsTo("/overpass"))
        val r = repo.onDutyNear(izmirKonak) as DataResult.Success
        assertTrue(r.provenance.fromCache)
        assertEquals(1, requestsTo("/izmir"))
    }

    @Test fun prefetchWarmsOsmListWhereNoDutySourceExists() = runTest {
        val repo = repo(geocoderFor(34))
        repo.prefetch(izmirKonak)
        assertEquals(0, requestsTo("/izmir") + requestsTo("/aeo"))
        assertEquals(1, requestsTo("/overpass"))
        assertTrue((repo.nearbyDutyUnknown(izmirKonak) as DataResult.Success).provenance.fromCache)
        assertEquals(1, requestsTo("/overpass"))
    }

    @Test fun observeOnDutyEmitsSameDayCopyThenRefresh() = runTest {
        val repo = repo()
        repo.onDutyNear(izmirKonak)
        now += 45 * 60_000L // past the 30 min TTL, inside the 2 h serve-stale window
        repo.observeOnDutyNear(izmirKonak).test {
            assertTrue((awaitItem() as DataResult.Success).provenance.fromCache)
            assertTrue(!(awaitItem() as DataResult.Success).provenance.fromCache)
            awaitComplete()
        }
        assertEquals(2, requestsTo("/izmir"))
    }
}
