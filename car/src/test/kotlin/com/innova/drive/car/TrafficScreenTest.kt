package com.innova.drive.car

import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.HandshakeInfo
import androidx.car.app.OnDoneCallback
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.serialization.Bundleable
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.screens.TrafficDetail
import com.innova.drive.car.screens.TrafficScreen
import com.innova.drive.car.screens.toTrafficDetail
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FlowSegment
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.TrafficSummary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class TrafficScreenTest {
    private lateinit var carContext: TestCarContext
    private lateinit var t: TestDeps

    private val homePoint = GeoPoint(40.990912, 29.030345)
    private val workPoint = GeoPoint(41.076512, 29.012201)

    @Before
    fun setUp() {
        carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        carContext.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
        t = TestDeps(carContext)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun list(): ListTemplate {
        val screen = TrafficScreen(carContext, t.deps)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        idle()
        return screen.onGetTemplate() as ListTemplate
    }

    private fun ListTemplate.rows(): List<Row> = singleList!!.items.map { it as Row }
    private fun Row.allText(): String = (listOf(title.toString()) + texts.map { it.toString() }).joinToString(" | ")

    private val noop = object : OnDoneCallback {
        override fun onSuccess(response: Bundleable?) = Unit
        override fun onFailure(response: Bundleable) = Unit
    }

    @Test
    fun homeTileOpensTrafficScreen() {
        val screen = HomeScreen(carContext, t.deps)
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        val grid = screen.onGetTemplate() as GridTemplate
        val tile = grid.singleList!!.items.map { it as GridItem }.single { it.title.toString() == "Trafik" }
        tile.onClickDelegate!!.sendClick(noop)
        assertTrue(carContext.getCarService(TestScreenManager::class.java).screensPushed.last() is TrafficScreen)
    }

    @Test
    fun noKeyNoPlacesShowsKeylessGuidanceNotAnError() {
        val l = list()
        assertEquals("Trafik", l.title.toString())
        val text = l.rows().joinToString("\n") { it.allText() }
        assertEquals(listOf("Ev ve iş konumu kayıtlı değil", "Canlı trafik Google Maps'te"), l.rows().map { it.title.toString() })
        assertFalse("must not nag for a key: $text", text.contains("anahtar", ignoreCase = true))
        assertFalse(text.contains("Hata"))
        assertEquals(1, t.traffic.calls)
    }

    @Test
    fun savedPlacesNavigateWithCarAppIntent() {
        runBlocking {
            t.favorites.save(FavoriteKind.HOME, homePoint)
            t.favorites.save(FavoriteKind.WORK, workPoint, "Levent ofis")
        }
        val rows = list().rows()
        assertEquals(listOf("Eve git", "İşe git", "Canlı trafik Google Maps'te"), rows.map { it.title.toString() })
        assertEquals("Google Maps canlı trafiği ve varış süresini gösterir", rows[0].texts.single().toString())
        assertEquals("Levent ofis", rows[1].texts.single().toString())

        rows[0].onClickDelegate!!.sendClick(noop)
        rows[1].onClickDelegate!!.sendClick(noop)
        val intents = carContext.startCarAppIntents
        assertEquals(listOf(CarContext.ACTION_NAVIGATE, CarContext.ACTION_NAVIGATE), intents.map { it.action })
        assertEquals("geo:40.990912,29.030345", intents[0].data.toString())
        assertEquals("geo:41.076512,29.012201", intents[1].data.toString())
    }

    @Test
    fun placesWorkWithoutLocation() {
        runBlocking { t.favorites.save(FavoriteKind.HOME, homePoint) }
        t.location.result = DataResult.Error(AppError.LocationUnavailable)
        val rows = list().rows()
        assertEquals("Eve git", rows[0].title.toString())
        assertEquals(0, t.traffic.calls)
    }

    @Test
    fun tomTomDetailShownWithSourceWhenKeyConfigured() {
        t.traffic.result = DataResult.Success(
            TrafficSummary(HERE, FlowSegment(null, 41, 70, CongestionLevel.MODERATE, 0.98), emptyList()),
            DataProvenance("TomTom Traffic", NOW),
        )
        val first = list().rows().first()
        assertEquals("Trafik: Yoğun", first.title.toString())
        assertEquals("41 km/sa (serbest akış 70 km/sa) • Bildirilen olay yok", first.texts[0].toString())
        assertTrue(first.texts[1].toString().startsWith("Kaynak: TomTom • "))
    }

    @Test
    fun detailMapping() {
        assertNull(DataResult.Error<TrafficSummary>(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC)).toTrafficDetail())
        assertEquals(TrafficDetail.InvalidKey, DataResult.Error<TrafficSummary>(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC)).toTrafficDetail())
        assertEquals(TrafficDetail.Failed(AppError.NoNetwork), DataResult.Error<TrafficSummary>(AppError.NoNetwork).toTrafficDetail())
        val cached = TrafficSummary(HERE, null, emptyList())
        val stale = DataResult.Error(AppError.NoNetwork, cached, DataProvenance("TomTom Traffic", NOW, fromCache = true)).toTrafficDetail()
        assertTrue(stale is TrafficDetail.Ready && stale.stale)
    }
}
