package com.innova.drive.data.fuel

import app.cash.turbine.test
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.geocode.ReverseGeocode
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import com.innova.drive.data.fuel.FuelTestSupport.client
import com.innova.drive.data.fuel.FuelTestSupport.json
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.source.FuelPriceSource
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FuelRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private var now = Instant.parse("2026-12-08T09:00:00Z").toEpochMilli()
    private val center = GeoPoint(40.9909, 29.0303)

    private val settings = object : SettingsRepository {
        val state = MutableStateFlow(AppSettings())
        override val settings = state
        override suspend fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    private var geocodeCalls = 0
    private var geocoderOnline = true
    private val geocoder = ReverseGeocoder {
        geocodeCalls++
        if (!geocoderOnline) throw IOException("offline")
        ReverseGeocode("İstanbul", "Kadıköy", "Moda", "tr", 34, null)
    }

    /** In-memory source; counts calls and can be switched to fail. */
    private class FakeSource(
        override val id: String,
        override val brands: Set<String>,
        override val fuelTypes: Set<FuelType>,
        override val kind: PriceKind,
        private val prices: Map<String, Map<FuelType, String>>,
    ) : FuelPriceSource {
        override val displayName = id
        var calls = 0
        var fail = false
        var delayMs = 0L
        val regions = mutableListOf<FuelRegion>()
        override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
            calls++
            if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
            regions += region
            if (fail) throw IOException("down")
            return prices.mapValues { (_, m) -> m.map { (t, p) -> FuelPrice(t, BigDecimal(p), kind, Instant.ofEpochMilli(nowMillis), id) } }
        }
    }

    private val shell = FakeSource("shell", setOf("shell"), setOf(FuelType.GASOLINE, FuelType.DIESEL, FuelType.LPG), PriceKind.BRAND_DISTRICT,
        mapOf("shell" to mapOf(FuelType.GASOLINE to "72.50", FuelType.DIESEL to "85.60")))
    private val epdk = FakeSource("epdk", setOf("shell", "opet", "po"), setOf(FuelType.GASOLINE, FuelType.DIESEL), PriceKind.REGIONAL_AVERAGE,
        mapOf("shell" to mapOf(FuelType.GASOLINE to "72.70"), "opet" to mapOf(FuelType.GASOLINE to "72.74", FuelType.DIESEL to "85.85")))

    private lateinit var cache: CacheStore
    private lateinit var memory: FuelPriceMemory

    @Before fun start() {
        server.start()
        cache = CacheStore(tmp.root, json)
        memory = FuelPriceMemory(cache)
    }
    @After fun stop() = server.shutdown()

    private fun repo() = FuelRepositoryImpl(
        OverpassClient(client(), json, OverpassConfig.of(listOf(server.url("/api/interpreter"))), Backoff(5, 10), maxRounds = 1),
        cache,
        FuelPriceService(geocoder, cache, listOf(shell, epdk), TimeSource { now }),
        memory,
        settings,
        TimeSource { now },
    )

    private val overpass = """{"elements":[
      {"type":"node","id":1,"lat":40.9915,"lon":29.0303,"tags":{"amenity":"fuel","brand":"Shell","name":"Shell Moda"}},
      {"type":"node","id":2,"lat":40.9950,"lon":29.0303,"tags":{"amenity":"fuel","name":"Opet Kalamış","addr:street":"Fener Kalamış Cd.","addr:housenumber":"3"}},
      {"type":"way","id":3,"center":{"lat":41.0000,"lon":29.0303},"tags":{"amenity":"fuel","brand":"BP","opening_hours":"24/7"}},
      {"type":"node","id":4,"lat":40.9930,"lon":29.0303,"tags":{"amenity":"fuel","name":"Bağımsız Petrol","fuel:lpg":"no"}},
      {"type":"node","id":5,"lat":40.9925,"lon":29.0303,"tags":{"amenity":"fuel","brand":"Opet","addr:province":"Kocaeli"}},
      {"type":"node","id":6,"lat":41.5,"lon":29.0303,"tags":{"amenity":"fuel","brand":"Shell"}}
    ]}"""

    @Test fun mapsStationsAttachesBrandPricesAndSorts() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val r = repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000, sort = FuelSort.CHEAPEST))
        val list = (r as DataResult.Success).data
        // node 6 is 56 km away → outside radius. Priced stations first (cheapest), then the rest by distance.
        assertEquals(listOf("osm:node/1", "osm:node/2", "osm:node/5", "osm:node/4", "osm:way/3"), list.map { it.id })
        val shellSt = list[0]
        assertEquals("shell", shellSt.brand)
        assertEquals("Shell", shellSt.brandDisplayName)
        // Distributor price wins over EPDK for the same brand/fuel; EPDK fills nothing for Shell gasoline.
        assertEquals(PriceKind.BRAND_DISTRICT, shellSt.priceFor(FuelType.GASOLINE)!!.kind)
        assertEquals(BigDecimal("72.50"), shellSt.priceFor(FuelType.GASOLINE)!!.pricePerLiter)
        val opet = list[1]
        assertEquals("opet", opet.brand)
        assertEquals("Fener Kalamış Cd. 3", opet.address)
        assertEquals(PriceKind.REGIONAL_AVERAGE, opet.priceFor(FuelType.GASOLINE)!!.kind)
        assertTrue(list.first { it.id == "osm:way/3" }.prices.isEmpty()) // BP: no verified source → "Fiyat bilgisi yok"
        assertEquals("24/7", list.first { it.id == "osm:way/3" }.openingHours)
        assertTrue(list.first { it.id == "osm:node/4" }.prices.isEmpty()) // unknown brand
        assertTrue(list.first { it.id == "osm:node/5" }.prices.isEmpty()) // tagged in another province
        assertEquals(1, shell.calls)
        assertEquals(1, epdk.calls)
        assertEquals("KADIKOY", shell.regions.single().districtKey)
        assertEquals(BigDecimal("72.50"), memory.latest(FuelType.GASOLINE)!!.pricePerLiter)
        assertNull(memory.latest(FuelType.LPG))
    }

    @Test fun epdkSkippedWhenDistributorsCoverEverything() = runTest {
        server.enqueue(MockResponse().setBody("""{"elements":[{"type":"node","id":1,"lat":40.9915,"lon":29.0303,"tags":{"amenity":"fuel","brand":"Shell"}}]}"""))
        repo().nearbyStations(FuelQuery(center))
        assertEquals(1, shell.calls)
        assertEquals(0, epdk.calls)
    }

    @Test fun lpgQueryDropsStationsWithoutLpg() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val list = (repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000, fuelType = FuelType.LPG)) as DataResult.Success).data
        assertTrue(list.none { it.id == "osm:node/4" })
    }

    @Test fun stationsAndPricesAreCached() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val repo = repo()
        repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000))
        now += 5 * 60_000L
        val second = repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000)) as DataResult.Success
        assertTrue(second.provenance.fromCache)
        assertEquals(1, server.requestCount)
        assertEquals(1, shell.calls)
        assertEquals(1, geocodeCalls)
    }

    @Test fun overpassFailureReturnsStaleStationsWithCachedPrices() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val repo = repo()
        repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000))
        now += 60 * 60_000L // stations stale, prices still fresh
        server.enqueue(MockResponse().setResponseCode(504))
        server.enqueue(MockResponse().setResponseCode(504))
        geocoderOnline = false
        val r = repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000))
        r as DataResult.Error
        assertEquals(AppError.Http(504), r.error)
        val cached = assertNotNullAndGet(r.cached)
        assertEquals(5, cached.size)
        assertTrue(r.cachedProvenance!!.fromCache)
        // Region came from the region cache, prices from the price cache: nothing refetched.
        assertEquals(BigDecimal("72.50"), cached.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!.pricePerLiter)
        assertEquals(1, shell.calls)
    }

    @Test fun priceSourceFailureUsesStaleCopyThenNothing() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000))
        // 7 h later: price TTL (6 h) expired, source down → last copy (< 48 h) still attached.
        now += 7 * 60 * 60_000L
        shell.fail = true
        server.enqueue(MockResponse().setBody(overpass))
        val stale = (repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000)) as DataResult.Success).data
        assertEquals(BigDecimal("72.50"), stale.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!.pricePerLiter)
        assertEquals(2, shell.calls)
        // 3 days later: stale copy too old → Shell falls back to EPDK; never invented.
        now += 3 * 24 * 60 * 60_000L
        server.enqueue(MockResponse().setBody(overpass))
        val later = (repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000)) as DataResult.Success).data
        val p = later.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!
        assertEquals(PriceKind.REGIONAL_AVERAGE, p.kind)
        assertNull(later.first { it.brand == "shell" }.priceFor(FuelType.LPG))
    }

    @Test fun noRegionMeansNoPricesButStationsStillLoad() = runTest {
        geocoderOnline = false
        server.enqueue(MockResponse().setBody(overpass))
        val list = (repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000)) as DataResult.Success).data
        assertEquals(5, list.size)
        assertTrue(list.all { it.prices.isEmpty() })
        assertEquals(0, shell.calls)
    }

    @Test fun preferredBrandsFallBackToSettings() = runTest {
        settings.state.value = AppSettings(preferredBrands = setOf("opet"))
        server.enqueue(MockResponse().setBody(overpass))
        val list = (repo().nearbyStations(FuelQuery(center, radiusMeters = 3_000, sort = FuelSort.PREFERRED_BRAND)) as DataResult.Success).data
        assertEquals(listOf("opet", "opet"), list.take(2).map { it.brand })
    }

    private fun <T> assertNotNullAndGet(v: T?): T {
        assertNotNull(v)
        return v!!
    }

    @Test fun slowPriceSourceDoesNotHoldTheList() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        shell.delayMs = 2_000
        val service = FuelPriceService(geocoder, cache, listOf(shell, epdk), TimeSource { now }).also { it.waitMs = 300 }
        val repo = FuelRepositoryImpl(
            OverpassClient(client(), json, OverpassConfig.of(listOf(server.url("/api/interpreter"))), Backoff(5, 10), maxRounds = 1),
            cache, service, memory, settings, TimeSource { now },
        )
        val started = System.nanoTime()
        val list = (repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000)) as DataResult.Success).data
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1_500)
        // Shell's own page is late → only EPDK's labelled province average for now, never a guessed distributor price.
        assertEquals(PriceKind.REGIONAL_AVERAGE, list.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!.kind)
        assertEquals(PriceKind.REGIONAL_AVERAGE, list.first { it.id == "osm:node/2" }.priceFor(FuelType.GASOLINE)!!.kind)
        // The slow answer still lands in the cache and is used next time.
        Thread.sleep(2_500)
        val next = (repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000)) as DataResult.Success).data
        assertEquals(PriceKind.BRAND_DISTRICT, next.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!.kind)
        assertEquals(BigDecimal("72.50"), next.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!.pricePerLiter)
        assertEquals(1, shell.calls)
    }

    @Test fun observeEmitsCachedStationsWithCachedPricesThenRefresh() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val repo = repo()
        repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000))
        now += 60 * 60_000L // stations expired (10 min TTL), prices still fresh (6 h)
        server.enqueue(MockResponse().setBody(overpass))
        repo.observeNearbyStations(FuelQuery(center, radiusMeters = 3_000)).test {
            val cached = awaitItem() as DataResult.Success
            assertTrue(cached.provenance.fromCache)
            assertEquals(BigDecimal("72.50"), cached.data.first { it.brand == "shell" }.priceFor(FuelType.GASOLINE)!!.pricePerLiter)
            val fresh = awaitItem() as DataResult.Success
            assertTrue(!fresh.provenance.fromCache)
            awaitComplete()
        }
        assertEquals(2, server.requestCount)
        assertEquals(1, shell.calls)
    }

    @Test fun observeWithEverythingFreshEmitsOnce() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val repo = repo()
        repo.nearbyStations(FuelQuery(center, radiusMeters = 3_000))
        repo.observeNearbyStations(FuelQuery(center, radiusMeters = 3_000)).test {
            assertTrue((awaitItem() as DataResult.Success).provenance.fromCache)
            awaitComplete()
        }
        assertEquals(1, server.requestCount)
    }

    @Test fun prefetchWarmsDefaultQuery() = runTest {
        server.enqueue(MockResponse().setBody(overpass))
        val repo = repo()
        repo.prefetch(center)
        val r = repo.nearbyStations(FuelQuery(center)) as DataResult.Success
        assertTrue(r.provenance.fromCache)
        assertEquals(1, server.requestCount)
    }
}
