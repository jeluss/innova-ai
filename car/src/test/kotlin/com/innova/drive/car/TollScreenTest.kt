package com.innova.drive.car

import android.os.Looper
import androidx.car.app.HandshakeInfo
import androidx.car.app.Screen
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.screens.MoreTilesScreen
import com.innova.drive.car.screens.TollCrossingsScreen
import com.innova.drive.car.screens.TollRouteScreen
import com.innova.drive.car.screens.TollScreen
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollEstimateLine
import com.innova.drive.core.model.TollKind
import com.innova.drive.core.model.TollMotorway
import com.innova.drive.core.model.TollOperator
import com.innova.drive.core.model.TollRepository
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollSavedRoute
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.TollTariffInfo
import com.innova.drive.core.model.TollTimeBand
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

private fun tl(v: String) = BigDecimal(v).setScale(2)
private const val KGM_PDF = "https://www.kgm.gov.tr/SiteCollectionDocuments/KGMdocuments/Otoyollar/OtoyolKopruUcret/2026Gecis_Ucret/"

internal fun crossing(id: String, name: String, price: String, date: LocalDate?, kind: TollKind = TollKind.BRIDGE, bands: List<TollTimeBand> = emptyList()) =
    TollTariff(id, kind, TollOperator.BOT, name, null, null, tl(price), date, "$KGM_PDF$id.pdf", bands)

internal val JAN = LocalDate.of(2026, 1, 1)
internal val JUL = LocalDate.of(2026, 7, 1)

internal val CROSSINGS = listOf(
    crossing("15temmuz", "15 Temmuz Şehitler Köprüsü", "59.00", JAN),
    crossing("fsm", "Fatih Sultan Mehmet Köprüsü", "59.00", JAN),
    crossing("osmangazi", "Osmangazi Köprüsü", "1170.00", JUL),
    crossing("yss", "Yavuz Sultan Selim Köprüsü", "110.00", JUL),
    crossing("canakkale1915", "1915 Çanakkale Köprüsü", "1170.00", JUL),
    crossing(
        "avrasya", "Avrasya Tüneli", "330.00", null, TollKind.TUNNEL,
        listOf(TollTimeBand(LocalTime.of(5, 0), LocalTime.of(23, 59), tl("330.00")), TollTimeBand(LocalTime.MIDNIGHT, LocalTime.of(4, 59), tl("165.00"))),
    ),
)

internal class FakeToll : TollRepository {
    var crossingsResult: DataResult<List<TollTariff>> = ok(CROSSINGS)
    val routes = MutableStateFlow<List<TollSavedRoute>>(emptyList())
    var estimates: Map<String, TollEstimate> = emptyMap()
    val estimateTimes = mutableListOf<LocalTime?>()

    override suspend fun crossings(forceRefresh: Boolean) = crossingsResult
    override suspend fun motorways(): DataResult<List<TollMotorway>> = ok(emptyList())
    override suspend fun entries(motorwayId: String): DataResult<List<String>> = DataResult.Error(AppError.NoData)
    override suspend fun exits(motorwayId: String, entry: String): DataResult<List<TollTariff>> = DataResult.Error(AppError.NoData)
    override suspend fun fare(motorwayId: String, entry: String, exit: String): DataResult<TollTariff> = DataResult.Error(AppError.NoData)
    override suspend fun estimate(items: List<TollRouteItem>, at: LocalTime?): DataResult<TollEstimate> {
        estimateTimes += at
        val r = routes.value.firstOrNull { it.items == items } ?: return DataResult.Error(AppError.NoData)
        return estimates[r.id]?.let { ok(it) } ?: DataResult.Error(AppError.NoData)
    }
    override val savedRoutes = routes
    override suspend fun saveRoute(route: TollSavedRoute) { routes.value = routes.value + route }
    override suspend fun deleteRoute(id: String) { routes.value = routes.value.filterNot { it.id == id } }
    override suspend fun tariffInfo(): DataResult<TollTariffInfo> = DataResult.Error(AppError.NoData)
    override suspend fun checkPublishedTariffs(): DataResult<Boolean> = ok(false)
}

@RunWith(AndroidJUnit4::class)
class TollScreenTest {
    private lateinit var carContext: TestCarContext
    private lateinit var t: TestDeps

    @Before
    fun setUp() {
        carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        carContext.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
        t = TestDeps(carContext)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private val noopCallback = object : androidx.car.app.OnDoneCallback {
        override fun onSuccess(response: androidx.car.app.serialization.Bundleable?) = Unit
        override fun onFailure(response: androidx.car.app.serialization.Bundleable) = Unit
    }

    private fun template(screen: Screen): Template {
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        idle()
        return screen.onGetTemplate()
    }

    private fun ListTemplate.rows() = singleList!!.items.map { it as Row }
    private fun Row.text() = texts.joinToString(" | ") { it.toString() }
    private fun pushed(): List<Screen> = carContext.getCarService(TestScreenManager::class.java).screensPushed

    private val gebze = TollTariff(
        "mw:gebze-bursa:Osmangazi Köprüsü (İzmir Yönü)>Bursa Kuzey", TollKind.MOTORWAY, TollOperator.BOT,
        "Gebze–Orhangazi–İzmir Otoyolu (Gebze–Bursa)", "Osmangazi Köprüsü (İzmir Yönü)", "Bursa Kuzey", tl("370.00"), JUL,
        "${KGM_PDF}12-Gebze-Orhangazi-Izmir.pdf", separateCrossingIds = setOf("osmangazi"),
    )
    private val homeWork = TollSavedRoute(
        "home-work", "Ev → İş",
        listOf(TollRouteItem.Crossing("osmangazi"), TollRouteItem.Motorway("gebze-bursa", "Osmangazi Köprüsü (İzmir Yönü)", "Bursa Kuzey")),
    )
    private val homeWorkEstimate = TollEstimate(
        lines = listOf(TollEstimateLine(CROSSINGS[2], tl("1170.00")), TollEstimateLine(gebze, tl("370.00"))),
        totalTry = tl("1540.00"),
        tariffDate = JUL,
    )

    @Test
    fun tollTileSitsBehindMoreOnSmallGrids() {
        val grid = template(HomeScreen(carContext, t.deps)) as GridTemplate
        val more = grid.singleList!!.items.last() as GridItem
        assertEquals("Diğer", more.title.toString())
        more.onClickDelegate!!.sendClick(noopCallback)
        val moreGrid = template(pushed().last() as MoreTilesScreen) as GridTemplate
        val tile = moreGrid.singleList!!.items.map { it as GridItem }.single { it.title.toString() == "Geçiş ücreti" }
        tile.onClickDelegate!!.sendClick(noopCallback)
        assertTrue(pushed().last() is TollScreen)
    }

    @Test
    fun crossingsWithTariffDate() {
        val list = template(TollScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Geçiş ücreti", list.title.toString())
        val rows = list.rows()
        assertEquals(
            listOf("15 Temmuz ve FSM köprüleri", "Osmangazi Köprüsü", "Yavuz Sultan Selim Köprüsü", "1915 Çanakkale Köprüsü", "Avrasya Tüneli", "Tarife: 01.07.2026"),
            rows.map { it.title.toString() },
        )
        assertEquals("59,00 ₺", rows[0].text())
        assertEquals("1.170,00 ₺", rows[1].text())
        assertEquals("330,00 ₺ • Gece 165,00 ₺", rows[4].text())
        assertTrue(rows.size <= 6) // default list limit
    }

    @Test
    fun differentIstanbulBridgePricesAreNotMerged() {
        t.toll.crossingsResult = ok(CROSSINGS.map { if (it.id == "fsm") it.copy(class1PriceTry = tl("60.00")) else it }.take(3))
        val rows = (template(TollScreen(carContext, t.deps)) as ListTemplate).rows()
        assertEquals(listOf("15 Temmuz Şehitler Köprüsü", "Fatih Sultan Mehmet Köprüsü", "Osmangazi Köprüsü", "Tarife: 01.07.2026"), rows.map { it.title.toString() })
    }

    @Test
    fun savedRouteShowsTotalAndOpensDetail() {
        t.toll.routes.value = listOf(homeWork)
        t.toll.estimates = mapOf("home-work" to homeWorkEstimate)
        val rows = (template(TollScreen(carContext, t.deps)) as ListTemplate).rows()
        // Route + 5 crossing rows + date would exceed 6 → crossings move to their own screen.
        assertEquals(listOf("Ev → İş", "Köprü ve tüneller", "Tarife: 01.07.2026"), rows.map { it.title.toString() })
        assertEquals("1.540,00 ₺", rows[0].text())
        assertTrue(t.toll.estimateTimes.single() != null) // time band (Avrasya day/night) of the current time

        rows[0].onClickDelegate!!.sendClick(noopCallback)
        val detail = template(pushed().last() as TollRouteScreen) as ListTemplate
        assertEquals("Ev → İş", detail.title.toString())
        val d = detail.rows()
        assertEquals(listOf("Osmangazi Köprüsü", "Osmangazi Köprüsü (İzmir Yönü) → Bursa Kuzey", "Toplam", "Tarife: 01.07.2026"), d.map { it.title.toString() })
        assertEquals("370,00 ₺", d[1].text())
        assertEquals("1.540,00 ₺", d[2].text())

        rows[1].onClickDelegate!!.sendClick(noopCallback)
        val crossings = template(pushed().last() as TollCrossingsScreen) as ListTemplate
        assertEquals("Köprü ve tüneller", crossings.title.toString())
        assertEquals("Tarife: 01.07.2026", crossings.rows().last().title.toString())
    }

    @Test
    fun routeNotInCurrentTariffIsNotPriced() {
        t.toll.routes.value = listOf(homeWork)
        t.toll.estimates = mapOf("home-work" to homeWorkEstimate.copy(unresolved = listOf(homeWork.items[1])))
        val row = (template(TollScreen(carContext, t.deps)) as ListTemplate).rows().first()
        assertEquals("Ev → İş", row.title.toString())
        assertEquals("Rotayı telefonda güncelleyin", row.text())
        assertEquals(null, row.onClickDelegate)
    }

    @Test
    fun staleAvrasyaRefreshIsLabelled() {
        t.toll.crossingsResult = DataResult.Error(AppError.NoNetwork, cached = CROSSINGS)
        val list = template(TollScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Geçiş ücreti (güncel değil)", list.title.toString())
    }

    @Test
    fun failureWithoutDataShowsRetry() {
        t.toll.crossingsResult = DataResult.Error(AppError.Parse("toll table"))
        val message = template(TollScreen(carContext, t.deps)) as MessageTemplate
        assertEquals("Tekrar dene", message.actions.single().title.toString())
    }
}
