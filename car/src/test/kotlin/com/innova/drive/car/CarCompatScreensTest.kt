package com.innova.drive.car

import android.content.Intent
import android.os.Looper
import androidx.car.app.HandshakeInfo
import androidx.car.app.OnDoneCallback
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.serialization.Bundleable
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.screens.EarthquakeScreen
import com.innova.drive.car.screens.MoreTilesScreen
import com.innova.drive.car.screens.PharmacyDetailScreen
import com.innova.drive.car.screens.PharmacyListScreen
import com.innova.drive.car.screens.SpeedLimitScreen
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.screens.dialableNumber
import com.innova.drive.car.screens.pageTiles
import com.innova.drive.car.screens.pharmacyStatusLine
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MatchedRoad
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.PharmacyDuty
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.SpeedCamera
import com.innova.drive.core.model.SpeedCameraKind
import com.innova.drive.core.model.SpeedLimit
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CarCompatScreensTest {

    private lateinit var carContext: TestCarContext
    private lateinit var t: TestDeps

    private val noop = object : OnDoneCallback {
        override fun onSuccess(response: Bundleable?) = Unit
        override fun onFailure(response: Bundleable) = Unit
    }

    @Before
    fun setUp() {
        carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        carContext.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
        t = TestDeps(carContext)
        PermissionRequests.resetForTest()
    }

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun template(screen: Screen): Template {
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        idle()
        return screen.onGetTemplate()
    }

    private fun pushed(): List<Screen> = carContext.getCarService(TestScreenManager::class.java).screensPushed
    private fun Row.texts(): List<String> = texts.map { it.toString() }
    private fun ListTemplate.rows(): List<Row> = singleList!!.items.map { it as Row }
    private fun PaneTemplate.rows(): List<Row> = pane.rows

    // ------------------------------------------------------------------ home grid / limits

    @Test
    fun pageTilesKeepsEverythingReachable() {
        val tiles = (1..9).toList()
        assertEquals(tiles to emptyList<Int>(), pageTiles(tiles, 12))
        assertEquals(listOf(1, 2, 3, 4, 5) to listOf(6, 7, 8, 9), pageTiles(tiles, 6))
        assertEquals(listOf(1) to (2..9).toList(), pageTiles(tiles, 0)) // nonsense limit → 2
        assertEquals(tiles to emptyList<Int>(), pageTiles(tiles, 9))
    }

    @Test
    fun moreTileOpensTheRemainingFeatures() {
        val grid = template(HomeScreen(carContext, t.deps)) as GridTemplate
        (grid.singleList!!.items.last() as GridItem).onClickDelegate!!.sendClick(noop)
        val more = pushed().last() as MoreTilesScreen
        val titles = (template(more) as GridTemplate).singleList!!.items.map { (it as GridItem).title.toString() }
        assertEquals(listOf("Hız sınırı", "Depremler", "Yolculuk", "Park konumu"), titles)
        assertEquals(Action.BACK, (more.onGetTemplate() as GridTemplate).headerAction)
    }

    @Test
    fun oldestHostsStillRender() {
        // Car API level 1: no ConstraintManager, no FLAG_PRIMARY; every screen must still build.
        carContext.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 1))
        assertEquals(6, (template(HomeScreen(carContext, t.deps)) as GridTemplate).singleList!!.items.size)
        val detail = template(PharmacyDetailScreen(carContext, pharmacy("1", PharmacyDutyStatus.ON_DUTY, 300.0))) as PaneTemplate
        assertTrue(detail.pane.actions.none { it.flags and Action.FLAG_PRIMARY != 0 })
    }

    // ------------------------------------------------------------------ pharmacy

    @Test
    fun unsupportedProvinceFallsBackToOsmWithHonestLabel() {
        t.pharmacy.nearby = ok(listOf(pharmacy("o1", PharmacyDutyStatus.UNKNOWN, 850.0)))
        val list = template(PharmacyListScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Eczaneler", list.title.toString())
        val rows = list.rows()
        assertEquals("Gitmeden önce arayarak doğrulayın", rows[0].title.toString())
        assertTrue(rows[0].texts()[0].startsWith("Kaynak: © OpenStreetMap katkıcıları"))
        assertEquals("Nöbet listesi olan iller: İzmir, Ankara", rows[0].texts()[1])
        assertEquals("Eczane o1", rows[1].title.toString())
        assertEquals("Eczane (nöbet durumu bilinmiyor) • 850 m", rows[1].texts()[0])
        assertEquals(1, t.pharmacy.nearbyCalls)
    }

    @Test
    fun onDutyListIsLabelledWithProvinceAndSource() {
        val coverage = t.pharmacy.coverage.first()
        t.pharmacy.onDuty = ok(
            OnDutyPharmacies(coverage, LocalDate.of(2026, 12, 8), (1..8).map { pharmacy("$it", PharmacyDutyStatus.ON_DUTY, 100.0 * it) }),
        )
        val list = template(PharmacyListScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Nöbetçi eczaneler • İzmir", list.title.toString())
        val rows = list.rows()
        assertEquals("Kaynak: İzmir Büyükşehir Belediyesi Açık Veri", rows[0].texts()[0])
        assertTrue(rows[1].texts()[0].startsWith("Nöbetçi"))
        assertTrue("list limit respected", rows.size <= 6)
        assertEquals(0, t.pharmacy.nearbyCalls)

        rows[1].onClickDelegate!!.sendClick(noop)
        assertTrue(pushed().last() is PharmacyDetailScreen)
    }

    @Test
    fun staleOnDutyCacheIsMarked() {
        val coverage = t.pharmacy.coverage.last()
        t.pharmacy.onDuty = DataResult.Error(
            AppError.NoNetwork,
            cached = OnDutyPharmacies(coverage, LocalDate.of(2026, 12, 8), listOf(pharmacy("a", PharmacyDutyStatus.ON_DUTY, 50.0))),
        )
        val list = template(PharmacyListScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Nöbetçi eczaneler • Ankara (güncel değil)", list.title.toString())
    }

    @Test
    fun nothingAnywhereShowsError() {
        t.pharmacy.nearby = DataResult.Error(AppError.NoNetwork)
        assertTrue(template(PharmacyListScreen(carContext, t.deps)) is MessageTemplate)
    }

    @Test
    fun dutyStatusLine() {
        val today = LocalDate.of(2026, 12, 8)
        val onDuty = pharmacy("a", PharmacyDutyStatus.ON_DUTY, 1_240.0)
        assertEquals("Nöbetçi • 1,2 km", carContext.pharmacyStatusLine(onDuty, today))
        val withStart = onDuty.copy(duty = PharmacyDuty(today, LocalDateTime.of(2026, 12, 8, 8, 0), "x"))
        assertEquals("Nöbetçi • 08:00 itibarıyla • 1,2 km", carContext.pharmacyStatusLine(withStart, today))
        assertEquals("Nöbetçi (08.12) • 1,2 km", carContext.pharmacyStatusLine(onDuty, today.plusDays(1)))
        assertEquals("Eczane (nöbet durumu bilinmiyor)", carContext.pharmacyStatusLine(pharmacy("b", PharmacyDutyStatus.UNKNOWN, null), today))
    }

    @Test
    fun detailCallsAndNavigatesThroughTheHost() {
        val screen = PharmacyDetailScreen(carContext, pharmacy("1", PharmacyDutyStatus.ON_DUTY, 300.0, phone = "0 (232) 123 45 67"))
        val pane = template(screen) as PaneTemplate
        assertEquals(listOf("Ara", "Google Maps ile rota"), pane.pane.actions.map { it.title.toString() })
        assertTrue(pane.rows().any { it.title.toString() == "Gitmeden önce arayarak doğrulayın" })
        pane.pane.actions[0].onClickDelegate!!.sendClick(noop)
        pane.pane.actions[1].onClickDelegate!!.sendClick(noop)
        val intents = carContext.startCarAppIntents
        assertEquals(Intent.ACTION_DIAL, intents[0].action)
        assertEquals("tel:02321234567", intents[0].data.toString())
        assertEquals(androidx.car.app.CarContext.ACTION_NAVIGATE, intents[1].action)
        assertEquals("geo", intents[1].data!!.scheme)
    }

    @Test
    fun noPhoneNoCallAction() {
        val pane = template(PharmacyDetailScreen(carContext, pharmacy("1", PharmacyDutyStatus.UNKNOWN, 300.0, phone = null))) as PaneTemplate
        assertEquals(listOf("Google Maps ile rota"), pane.pane.actions.map { it.title.toString() })
    }

    @Test
    fun dialableNumbers() {
        assertEquals("02321234567", dialableNumber("0 (232) 123 45 67"))
        assertEquals("+903121234567", dialableNumber("+90 312 123 45 67"))
        assertNull(dialableNumber("112"))
        assertNull(dialableNumber("yok"))
    }

    // ------------------------------------------------------------------ earthquakes

    private fun quake(id: String, mag: Double, minutesAgo: Long, both: Boolean = false): Earthquake {
        val time = NOW.minusSeconds(minutesAgo * 60)
        val afad = EarthquakeReport(EarthquakeSource.AFAD, id, time, GeoPoint(37.9, 36.6), 7.0, mag, "ML", "Göksun (Kahramanmaraş)", null)
        val kandilli = afad.copy(source = EarthquakeSource.KANDILLI, sourceEventId = "k$id", magnitude = mag - 0.1)
        return Earthquake(
            "AFAD:$id", time, GeoPoint(37.9, 36.6), 7.0, mag, "ML", "Göksun (Kahramanmaraş)", "Kahramanmaraş", "Göksun",
            120.0, EarthquakeSource.AFAD, if (both) listOf(afad, kandilli) else listOf(afad),
        )
    }

    @Test
    fun earthquakeListStartsWithDisclaimerAndAttribution() {
        t.earthquake.result = ok(
            EarthquakeFeed(listOf(quake("1", 4.2, 30, both = true), quake("2", 3.1, 90)), mapOf(EarthquakeSource.KANDILLI to AppError.Timeout), emptySet()),
        )
        val list = template(EarthquakeScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Depremler • son 24 saat", list.title.toString())
        val rows = list.rows()
        assertEquals("Erken uyarı değildir · deprem sonrası bilgi", rows[0].title.toString())
        assertEquals("Kaynak: AFAD · Kandilli Rasathanesi (KRDAE)", rows[0].texts()[0])
        assertEquals("Kandilli şu an yanıt vermiyor", rows[0].texts()[1])
        assertEquals("M4,2 • Göksun (Kahramanmaraş)", rows[1].title.toString())
        assertTrue(rows[1].texts()[0].contains("7,0 km derinlik"))
        assertTrue(rows[1].texts()[0].contains("120,0 km uzakta"))
        assertEquals("AFAD • Kandilli: M4,1", rows[1].texts()[1])
        assertEquals(HERE to EarthquakeScreen.MIN_MAGNITUDE, t.earthquake.requests.single())
    }

    @Test
    fun noEarthquakesStillShowsDisclaimer() {
        t.location.result = DataResult.Error(AppError.LocationUnavailable)
        val rows = (template(EarthquakeScreen(carContext, t.deps)) as ListTemplate).rows()
        assertEquals("Erken uyarı değildir · deprem sonrası bilgi", rows[0].title.toString())
        assertEquals("Son 24 saatte M3,0 ve üzeri deprem yok", rows[1].title.toString())
        assertNull("works without location", t.earthquake.requests.single().first)
    }

    // ------------------------------------------------------------------ speed limit

    private fun reading(status: SpeedLimitStatus, limit: SpeedLimit?, cameras: List<SpeedCamera> = emptyList()) = SpeedLimitReading(
        status = status,
        limit = limit,
        road = MatchedRoad(1L, "Atatürk Bulvarı", "D100", "primary", 4.0, true),
        cameras = cameras,
        at = NOW,
    )

    private fun SpeedLimitScreen.pane(): PaneTemplate = onGetTemplate() as PaneTemplate

    @Test
    fun speedLimitPaneShowsOsmValueAndNeverCameras() {
        val screen = SpeedLimitScreen(carContext, t.deps)
        val loading = template(screen) as PaneTemplate
        val titles = loading.rows().map { it.title.toString() }
        assertEquals(listOf("Hız sınırı", "Yol", "Kaynak"), titles)
        assertEquals(1, t.speedLimit.collectors)

        val camera = SpeedCamera("c", SpeedCameraKind.SPEED_CAMERA, HERE, 300.0, 50, null, true)
        t.speedLimit.readings.tryEmit(ok(reading(SpeedLimitStatus.OK, SpeedLimit(50, SpeedLimitKind.OSM_TAGGED, "50", null), listOf(camera))))
        idle()
        val pane = screen.pane()
        assertEquals("same row titles → host counts it as a refresh", titles, pane.rows().map { it.title.toString() })
        assertEquals(listOf("50 km/s", "OSM · levhalar geçerlidir"), pane.rows()[0].texts())
        assertEquals("Atatürk Bulvarı • D100", pane.rows()[1].texts()[0])
        val allText = pane.rows().flatMap { it.texts() + it.title.toString() }.joinToString(" ").lowercase()
        assertFalse(allText.contains("kamera") || allText.contains("radar") || allText.contains("300 m"))

        t.speedLimit.readings.tryEmit(ok(reading(SpeedLimitStatus.OK, SpeedLimit(90, SpeedLimitKind.LEGAL_DEFAULT, "TR:rural", null))))
        idle(SpeedLimitScreen.MIN_REFRESH_MS + 100)
        assertEquals(listOf("90 km/s", "varsayılan · OSM · levhalar geçerlidir"), screen.pane().rows()[0].texts())

        t.speedLimit.readings.tryEmit(ok(reading(SpeedLimitStatus.NO_LIMIT_DATA, null)))
        idle(SpeedLimitScreen.MIN_REFRESH_MS + 100)
        assertEquals(listOf("—", "Bu yol için hız sınırı verisi yok"), screen.pane().rows()[0].texts())

        t.speedLimit.readings.tryEmit(DataResult.Error(AppError.LocationUnavailable))
        idle(SpeedLimitScreen.MIN_REFRESH_MS + 100)
        assertEquals("—", screen.pane().rows()[0].texts()[0])
        assertEquals(titles, screen.pane().rows().map { it.title.toString() })
    }

    @Test
    fun speedLimitStopsCollectingWhenHidden() {
        val screen = SpeedLimitScreen(carContext, t.deps)
        val controller = ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        idle()
        assertEquals(1, t.speedLimit.collectors)
        controller.moveToState(Lifecycle.State.CREATED)
        controller.moveToState(Lifecycle.State.RESUMED)
        idle()
        assertEquals("re-subscribes after becoming visible again", 2, t.speedLimit.collectors)
    }

    @Test
    fun speedLimitDisabledInSettings() {
        t.settings.settings.value = t.settings.settings.value.copy(speedLimitEnabled = false)
        val message = template(SpeedLimitScreen(carContext, t.deps)) as MessageTemplate
        assertTrue(message.message.toString().startsWith("Hız sınırı gösterimi kapalı"))
        assertEquals(0, t.speedLimit.collectors)
    }

    // ------------------------------------------------------------------ car speed permission

    @Test
    fun speedPermissionPerPlatformAndAskedOncePerProcess() {
        assertEquals("com.google.android.gms.permission.CAR_SPEED", CarSpeedBridge.speedPermission(automotive = false))
        assertEquals("android.car.permission.CAR_SPEED", CarSpeedBridge.speedPermission(automotive = true))
        assertTrue(PermissionRequests.shouldAsk("p"))
        assertFalse(PermissionRequests.shouldAsk("p"))
    }

    @Test
    fun speedBridgeRequestsPermissionOnceAndReportsUnavailable() {
        val first = CarSpeedBridge(carContext, t.safety)
        first.start()
        assertEquals(listOf(CarSpeedBridge.CAR_SPEED_PERMISSION), carContext.lastPermissionRequestInfo!!.permissionsRequested)
        assertEquals(1, t.safety.unavailableCalls)
        first.stop()
        val reconnected = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        reconnected.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
        CarSpeedBridge(reconnected, t.safety).start()
        assertNull("no second prompt in the same process", reconnected.lastPermissionRequestInfo)
        assertEquals(3, t.safety.unavailableCalls)
    }
}
