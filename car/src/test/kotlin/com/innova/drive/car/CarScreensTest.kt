package com.innova.drive.car

import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.HandshakeInfo
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.car.screens.FuelDetailScreen
import com.innova.drive.car.screens.FuelListScreen
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.screens.ParkingScreen
import com.innova.drive.car.screens.PlaceCategoriesScreen
import com.innova.drive.car.screens.PlaceListScreen
import com.innova.drive.car.screens.TripScreen
import com.innova.drive.car.screens.WeatherScreen
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PriceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CarScreensTest {

    private lateinit var carContext: TestCarContext
    private lateinit var t: TestDeps

    @Before
    fun setUp() {
        carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        // Simulate a modern Android Auto host (Car API 7).
        carContext.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
        t = TestDeps(carContext)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun template(screen: Screen): Template {
        ScreenController(screen).moveToState(Lifecycle.State.RESUMED)
        idle()
        return screen.onGetTemplate()
    }

    private fun pushed(): List<Screen> = carContext.getCarService(TestScreenManager::class.java).screensPushed

    private fun Row.texts(): List<String> = texts.map { it.toString() }

    @Test
    fun homeGridFitsHostLimitWithOverflowTile() {
        val grid = template(HomeScreen(carContext, t.deps)) as GridTemplate
        val titles = grid.singleList!!.items.map { (it as GridItem).title.toString() }
        // Default grid limit 6: five features + "Diğer" (nothing is silently dropped).
        assertEquals(listOf("Yakıt", "Yakındaki yerler", "Nöbetçi eczane", "Hava & yol", "Trafik", "Diğer"), titles)
        assertEquals(Action.APP_ICON, grid.headerAction)

        (grid.singleList!!.items[0] as GridItem).onClickDelegate!!.sendClick(noopCallback)
        assertTrue(pushed().last() is FuelListScreen)
    }

    @Test
    fun fuelListShowsPriceKindAndUpdateTime() {
        t.fuel.result = ok(
            listOf(
                fuelStation("1", "Opet", 850.0, price(FuelType.GASOLINE, "43.256", PriceKind.BRAND_DISTRICT)),
                fuelStation("2", null, 1_240.0),
            ),
        )
        val list = template(FuelListScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Yakıt • Benzin", list.title.toString())
        val rows = list.singleList!!.items.map { it as Row }
        assertEquals("Opet", rows[0].title.toString())
        assertEquals("850 m • 43,26 ₺/L", rows[0].texts()[0])
        assertTrue(rows[0].texts()[1].startsWith("Marka il/ilçe fiyatı • Güncelleme "))
        assertEquals("İstasyon 2", rows[1].title.toString())
        assertEquals("1,2 km • Fiyat bilgisi yok", rows[1].texts()[0])
        assertEquals(FuelType.GASOLINE, t.fuel.queries.single().fuelType)
        assertEquals(HERE, t.fuel.queries.single().center)
    }

    @Test
    fun fuelTypeActionCyclesAndReloads() {
        val screen = FuelListScreen(carContext, t.deps)
        val list = template(screen) as ListTemplate
        val cycle = list.actionStrip!!.actions.first()
        assertEquals("Motorin", cycle.title.toString())
        cycle.onClickDelegate!!.sendClick(noopCallback)
        idle()
        assertEquals(FuelType.DIESEL, t.fuel.queries.last().fuelType)
        assertEquals("Yakıt • Motorin", (screen.onGetTemplate() as ListTemplate).title.toString())
    }

    @Test
    fun fuelListRespectsDefaultFuelTypeFromSettings() {
        t.settings.settings.value = t.settings.settings.value.copy(defaultFuelType = FuelType.LPG)
        template(FuelListScreen(carContext, t.deps))
        assertEquals(FuelType.LPG, t.fuel.queries.single().fuelType)
    }

    @Test
    fun fuelErrorWithoutCacheShowsRetry() {
        t.fuel.result = DataResult.Error(AppError.NoNetwork)
        val screen = FuelListScreen(carContext, t.deps)
        val message = template(screen) as MessageTemplate
        assertEquals("İnternet bağlantısı yok.", message.message.toString())
        val retry = message.actions.single()
        assertEquals("Tekrar dene", retry.title.toString())
        t.fuel.result = ok(emptyList())
        retry.onClickDelegate!!.sendClick(noopCallback)
        idle()
        assertTrue(screen.onGetTemplate() is ListTemplate)
        assertEquals(2, t.fuel.queries.size)
    }

    @Test
    fun staleCachedFuelIsLabelled() {
        t.fuel.result = DataResult.Error(
            AppError.Timeout,
            cached = listOf(fuelStation("1", "Shell", 300.0)),
            cachedProvenance = DataProvenance("test", NOW, fromCache = true),
        )
        val list = template(FuelListScreen(carContext, t.deps)) as ListTemplate
        assertEquals("Yakıt • Benzin (güncel değil)", list.title.toString())
        assertEquals(1, list.singleList!!.items.size)
    }

    @Test
    fun missingLocationPermissionOffersPermissionRequest() {
        t.location.result = DataResult.Error(AppError.PermissionDenied("android.permission.ACCESS_FINE_LOCATION"))
        val message = template(FuelListScreen(carContext, t.deps)) as MessageTemplate
        assertEquals(listOf("İzin ver", "Tekrar dene"), message.actions.map { it.title.toString() })
        assertTrue(t.fuel.queries.isEmpty())
    }

    @Test
    fun fuelDetailNavigatesWithGoogleMapsHandOff() {
        val station = fuelStation(
            "1", "Shell", 500.0,
            price(FuelType.DIESEL, "44.10", PriceKind.STATION),
            price(FuelType.GASOLINE, "43.00", PriceKind.REGIONAL_AVERAGE),
        )
        val pane = template(FuelDetailScreen(carContext, t.deps, station, FuelType.GASOLINE)) as PaneTemplate
        val rows = pane.pane.rows
        assertEquals("Benzin: 43,00 ₺/L", rows[0].title.toString())
        assertTrue(rows[0].texts()[0].startsWith("Bölge ortalaması"))
        assertEquals("Motorin: 44,10 ₺/L", rows[1].title.toString())
        val navigate = pane.pane.actions.single()
        assertEquals("Google Maps ile rota", navigate.title.toString())
        navigate.onClickDelegate!!.sendClick(noopCallback)
        val intent = carContext.startCarAppIntents.single()
        assertEquals(CarContext.ACTION_NAVIGATE, intent.action)
        assertEquals("geo:39.900000,32.800000", intent.data.toString())
    }

    @Test
    fun placesGridThenList() {
        val grid = template(PlaceCategoriesScreen(carContext, t.deps)) as GridTemplate
        val first = grid.singleList!!.items.first() as GridItem
        assertEquals("Otopark", first.title.toString())
        first.onClickDelegate!!.sendClick(noopCallback)
        assertTrue(pushed().last() is PlaceListScreen)

        t.places.result = ok(
            listOf(
                Place("p1", "Kızılay Otopark", PlaceCategory.PARKING, GeoPoint(39.92, 32.85), 420.0, "Ziya Gökalp Cd.", null, null, isOpenNow = true),
                Place("p2", "AVM Otopark", PlaceCategory.PARKING, GeoPoint(39.93, 32.86), 2_300.0, null, null, null, isOpenNow = null),
            ),
        )
        val list = template(PlaceListScreen(carContext, t.deps, PlaceCategory.PARKING)) as ListTemplate
        val rows = list.singleList!!.items.map { it as Row }
        assertEquals("420 m • Şu an açık", rows[0].texts()[0])
        assertEquals("2,3 km", rows[1].texts()[0]) // unknown opening state is not guessed
        assertEquals(PlaceCategory.PARKING, t.places.categories.single())
    }

    @Test
    fun weatherPaneLabelsRiskAsEstimate() {
        t.weather.result = ok(weatherReport())
        val pane = template(WeatherScreen(carContext, t.deps)) as PaneTemplate
        assertEquals("Hava & yol • Çankaya", pane.title.toString())
        val rows = pane.pane.rows
        assertEquals("1° • Sisli", rows[0].title.toString())
        assertEquals("Hissedilen -2° • Rüzgâr 18 km/sa", rows[0].texts()[0])
        assertEquals("Yol riski (tahmini)", rows[1].title.toString())
        assertEquals("Buzlanma: Orta • Sis: Yüksek", rows[1].texts()[0])
        assertEquals(listOf("Saatlik", "Yenile"), pane.pane.actions.map { it.title.toString() })
    }

    @Test
    fun weatherMissingDataShowsError() {
        val message = template(WeatherScreen(carContext, t.deps)) as MessageTemplate
        assertEquals("Veri bulunamadı.", message.message.toString())
    }

    @Test
    fun tripPaneWithoutActiveTripAndSaveParking() {
        val screen = TripScreen(carContext, t.deps)
        val pane = template(screen) as PaneTemplate
        assertEquals("Aktif yolculuk yok", pane.pane.rows[0].title.toString())
        assertEquals("Kayıtlı park konumu yok", pane.pane.rows[1].title.toString())
        val save = pane.pane.actions.single()
        assertEquals("Park konumunu kaydet", save.title.toString())
        save.onClickDelegate!!.sendClick(noopCallback)
        idle()
        assertNotNull(t.trip.lastParkedLocation.value)
        assertEquals(HERE, t.trip.lastParkedLocation.value!!.location)
        val after = screen.onGetTemplate() as PaneTemplate
        assertEquals(listOf("Park konumunu kaydet", "Park konumuna git"), after.pane.actions.map { it.title.toString() })
    }

    @Test
    fun tripPaneShowsActiveTrip() {
        t.trip.activeTrip.value = trip()
        val pane = template(TripScreen(carContext, t.deps)) as PaneTemplate
        assertEquals("Mesafe: 12,4 km", pane.pane.rows[0].title.toString())
        assertEquals(listOf("Süre: 25 dk", "Hareket halinde: 20 dk"), pane.pane.rows[0].texts())
        assertEquals("Ortalama 37 km/sa • En yüksek 92 km/sa", pane.pane.rows[1].title.toString())
        assertEquals("Tahmini yakıt maliyeti: 85,40 ₺", pane.pane.rows[1].texts()[0])
    }

    @Test
    fun parkingNavigatesToSavedLocation() {
        t.trip.lastParkedLocation.value = com.innova.drive.core.model.ParkedLocation(GeoPoint(39.1, 32.2), NOW, null)
        val pane = template(ParkingScreen(carContext, t.deps)) as PaneTemplate
        val go = pane.pane.actions[1]
        assertEquals("Park konumuna git", go.title.toString())
        go.onClickDelegate!!.sendClick(noopCallback)
        assertEquals("geo:39.100000,32.200000", carContext.startCarAppIntents.single().data.toString())
    }

    private val noopCallback = object : androidx.car.app.OnDoneCallback {
        override fun onSuccess(response: androidx.car.app.serialization.Bundleable?) = Unit
        override fun onFailure(response: androidx.car.app.serialization.Bundleable) = Unit
    }
}
