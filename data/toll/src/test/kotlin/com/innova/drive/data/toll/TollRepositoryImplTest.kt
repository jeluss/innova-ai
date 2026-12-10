package com.innova.drive.data.toll

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollSavedRoute
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.network.CacheStore
import com.innova.drive.data.toll.TollTestSupport.fixture
import com.innova.drive.data.toll.TollTestSupport.tl
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TollRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private var now = Instant.parse("2026-12-10T12:00:00Z").toEpochMilli()

    @Volatile private var avrasya: () -> MockResponse = { ok(fixture("avrasya_priceHtml_tr.json")) }
    @Volatile private var index: () -> MockResponse = { ok(fixture("kgm_ucretler_yeni.html")) }
    private val requests = java.util.concurrent.CopyOnWriteArrayList<RecordedRequest>()

    private fun ok(body: String) = MockResponse().setHeader("Content-Type", "application/json; charset=utf-8").setBody(body)

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when {
                    request.path!!.startsWith("/api/toll/priceHtml") -> avrasya()
                    request.path!!.startsWith("/Sayfalar/") -> index()
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private val cacheDir by lazy { tmp.newFolder("cache") }
    private val routesFile by lazy { File(tmp.root, "routes/toll_routes.json") }

    private fun repo(readTimeoutMs: Long = 2_000, asset: TollAssetSource = TollAssetSource { TollTestSupport.assetFile.inputStream() }) =
        TollRepositoryImpl(
            asset = asset,
            avrasya = AvrasyaClient(TollTestSupport.client(readTimeoutMs), TollTestSupport.json, server.url("/api/toll/priceHtml")),
            kgmIndex = KgmTariffIndexClient(
                TollTestSupport.client(readTimeoutMs),
                server.url("/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerYeni.aspx"),
            ),
            routes = TollRouteStore(routesFile, TollTestSupport.json, Dispatchers.Unconfined),
            cache = CacheStore(cacheDir, TollTestSupport.json, Dispatchers.Unconfined),
            settings = TollTestSupport.FakeSettings(),
            time = { now },
        )

    private fun List<TollTariff>.avrasya() = single { it.id == "avrasya" }

    @Test fun avrasyaRefreshSuccess() = runTest {
        avrasya = { ok(fixture("avrasya_priceHtml_tr.json").replace("330,00 TL", "345,00 TL")) }
        val r = repo().crossings() as DataResult.Success
        assertFalse(r.provenance.fromCache)
        assertEquals(tl("345.00"), r.data.avrasya().class1PriceTry)
        assertEquals(tl("1170.00"), r.data.single { it.id == "osmangazi" }.class1PriceTry)
        assertEquals("TR", requests.single().getHeader("X-Bone-Language"))
    }

    @Test fun freshCacheIsNotRefetched() = runTest {
        val repo = repo()
        repo.crossings()
        now += 60 * 60_000L
        val r = repo.crossings() as DataResult.Success
        assertTrue(r.provenance.fromCache)
        assertEquals(1, requests.size)
    }

    @Test fun httpErrorFallsBackToBundledTable() = runTest {
        avrasya = { MockResponse().setResponseCode(500).setBody("{\"Message\":\"An error has occurred.\"}") }
        val r = repo().crossings() as DataResult.Error
        assertEquals(AppError.Http(500), r.error)
        assertEquals(tl("330.00"), r.cached!!.avrasya().class1PriceTry)
        assertEquals(LocalDate.of(2026, 12, 10), r.cachedProvenance!!.fetchedAt.atZone(java.time.ZoneId.of("Europe/Istanbul")).toLocalDate())
    }

    @Test fun timeoutFallsBackToBundledTable() = runTest {
        avrasya = { ok(fixture("avrasya_priceHtml_tr.json")).setSocketPolicy(SocketPolicy.NO_RESPONSE) }
        val r = repo(readTimeoutMs = 200).crossings() as DataResult.Error
        assertEquals(AppError.Timeout, r.error)
        assertEquals(6, r.cached!!.size)
    }

    @Test fun malformedResponseFallsBackToBundledTable() = runTest {
        avrasya = { ok("{\"EuropeToAsia\":\"<p>Bakım</p>\",\"IsTabForm\":false}") }
        val r = repo().crossings() as DataResult.Error
        assertNotNull(r.cached)
        avrasya = { MockResponse().setHeader("Content-Type", "text/html").setBody("<html>maintenance</html>") }
        val r2 = repo().crossings(forceRefresh = true) as DataResult.Error
        assertEquals(tl("330.00"), r2.cached!!.avrasya().class1PriceTry)
    }

    @Test fun offlineServesLastGoodValueOverBundled() = runTest {
        avrasya = { ok(fixture("avrasya_priceHtml_tr.json").replace("330,00 TL", "345,00 TL")) }
        repo().crossings()
        avrasya = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) }
        now += 3 * 24 * 60 * 60_000L
        val r = repo().crossings() as DataResult.Error
        assertEquals(tl("345.00"), r.cached!!.avrasya().class1PriceTry)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test fun corruptAssetIsParseErrorNotCrash() = runTest {
        val r = repo(asset = { "{\"schema\":1".byteInputStream() }).motorways()
        assertTrue((r as DataResult.Error).error is AppError.Parse)
    }

    @Test fun motorwayPickers() = runTest {
        val repo = repo()
        val motorways = (repo.motorways() as DataResult.Success).data
        assertEquals(17, motorways.size)
        val entries = (repo.entries("gebze-bursa") as DataResult.Success).data
        assertEquals("Osmangazi Köprüsü (İzmir Yönü)", entries.first())
        assertFalse(entries.contains("Osmangazi Köprüsü (İstanbul Yönü)")) // exit-only plaza
        val exits = (repo.exits("gebze-bursa", "Altınova") as DataResult.Success).data
        assertEquals(listOf("Osmangazi Köprüsü (İstanbul Yönü)", "Kılıç", "Orhangazi", "Gemlik", "Bursa Serbest Bölge", "Bursa Kuzey"), exits.map { it.exit })
        assertEquals(tl("1235.00"), exits.first().class1PriceTry)
        assertEquals(AppError.NoData, (repo.fare("gebze-bursa", "Altınova", "Altınova") as DataResult.Error).error)
        assertEquals(AppError.NoData, (repo.entries("nope") as DataResult.Error).error)
    }

    @Test fun estimateUsesRefreshedAvrasyaAndBundledFares() = runTest {
        avrasya = { ok(fixture("avrasya_priceHtml_tr.json").replace("330,00 TL", "345,00 TL")) }
        val r = repo().estimate(
            listOf(
                TollRouteItem.Crossing("avrasya"),
                TollRouteItem.Crossing("osmangazi"),
                TollRouteItem.Motorway("gebze-bursa", "Osmangazi Köprüsü (İzmir Yönü)", "Bursa Kuzey"),
            ),
        ) as DataResult.Success
        assertEquals(tl("1885.00"), r.data.totalTry) // 345 + 1.170 + 370
        assertEquals(LocalDate.of(2026, 7, 1), r.data.tariffDate)
    }

    @Test fun estimateWorksOfflineWithBundledPrices() = runTest {
        avrasya = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) }
        val r = repo().estimate(listOf(TollRouteItem.Crossing("avrasya"), TollRouteItem.Crossing("fsm"))) as DataResult.Success
        assertEquals(tl("389.00"), r.data.totalTry)
        assertTrue(r.provenance.fromCache)
    }

    @Test fun estimateOfNothingIsNoData() = runTest {
        assertEquals(AppError.NoData, (repo().estimate(emptyList()) as DataResult.Error).error)
        assertEquals(AppError.NoData, (repo().estimate(listOf(TollRouteItem.Crossing("nope"))) as DataResult.Error).error)
    }

    @Test fun savedRoutesPersist() = runTest {
        val route = TollSavedRoute(
            "home-work", "Ev → İş",
            listOf(TollRouteItem.Crossing("osmangazi"), TollRouteItem.Motorway("gebze-bursa", "Osmangazi Köprüsü (İzmir Yönü)", "Bursa Kuzey")),
        )
        val repo = repo()
        assertEquals(emptyList<TollSavedRoute>(), repo.savedRoutes.first())
        repo.saveRoute(route)
        repo.saveRoute(route.copy(name = "Ev → İş (köprü)"))
        repo.saveRoute(TollSavedRoute("x", "X", listOf(TollRouteItem.Crossing("fsm"))))
        assertEquals(listOf("Ev → İş (köprü)", "X"), repo.savedRoutes.first().map { it.name })
        // A new store instance reads the same file.
        val reloaded = repo().savedRoutes.first()
        assertEquals(route.copy(name = "Ev → İş (köprü)"), reloaded.first())
        repo.deleteRoute("x")
        assertEquals(listOf("home-work"), repo().savedRoutes.first().map { it.id })
    }

    @Test fun tariffInfoListsEverySource() = runTest {
        val info = (repo().tariffInfo() as DataResult.Success).data
        assertEquals(LocalDate.of(2026, 10, 19), info.latestEffectiveDate)
        assertEquals(LocalDate.of(2026, 12, 10), info.retrievedOn)
        assertEquals(6 + 17, info.sources.size)
    }

    @Test fun publishedTariffCheck() = runTest {
        assertEquals(false, (repo().checkPublishedTariffs() as DataResult.Success).data)
        // A new tariff period: KGM links documents from another folder.
        index = { ok(fixture("kgm_ucretler_yeni.html").replace("2026Gecis_Ucret", "2027Gecis_Ucret")) }
        // Separate cache directory: the first answer is cached for a week.
        val r = TollRepositoryImpl(
            asset = { TollTestSupport.assetFile.inputStream() },
            avrasya = AvrasyaClient(TollTestSupport.client(), TollTestSupport.json, server.url("/api/toll/priceHtml")),
            kgmIndex = KgmTariffIndexClient(TollTestSupport.client(), server.url("/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerYeni.aspx")),
            routes = TollRouteStore(routesFile, TollTestSupport.json, Dispatchers.Unconfined),
            cache = CacheStore(tmp.newFolder("cache2"), TollTestSupport.json, Dispatchers.Unconfined),
            settings = TollTestSupport.FakeSettings(),
            time = { now },
        )
        assertEquals(true, (r.checkPublishedTariffs() as DataResult.Success).data)
    }

    @Test fun publishedTariffCheckOffline() = runTest {
        index = { MockResponse().setResponseCode(503) }
        assertEquals(AppError.Http(503), (repo().checkPublishedTariffs() as DataResult.Error).error)
    }
}
