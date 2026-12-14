package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MaintenanceKind
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.fakes.FakeVehicleRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.fakes.VehicleTestData
import com.innova.drive.ui.phone.fuel.FuelScreen
import com.innova.drive.ui.phone.fuel.FuelUiState
import com.innova.drive.ui.phone.fuel.fuelCost
import com.innova.drive.ui.phone.fuel.fuelOverview
import com.innova.drive.ui.phone.home.AllFeaturesScreen
import com.innova.drive.ui.phone.home.HomeLinks
import com.innova.drive.ui.phone.home.HomeScreen
import com.innova.drive.ui.phone.home.HomeUiState
import com.innova.drive.ui.phone.trip.monthFraction
import com.innova.drive.ui.phone.trip.tripSummary
import com.innova.drive.ui.phone.vehicle.MaintenanceRoute
import com.innova.drive.ui.phone.vehicle.VehicleViewModel
import com.innova.drive.ui.phone.vehicle.VehiclesRoute
import com.innova.drive.ui.phone.vehicle.parseDateInput
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class PhoneV5ScreensTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    // ---------------- pure helpers

    @Test
    fun fuelOverview_averageNearestCheapest() {
        val o = fuelOverview(TestData.stations, FuelType.GASOLINE)
        assertEquals(BigDecimal("43.55"), o.averagePrice)
        assertEquals(2, o.pricedCount)
        assertEquals(listOf("s3", "s1", "s2"), o.nearest.map { it.id })
        assertEquals(listOf("s2", "s1"), o.cheapest.map { it.id })
        assertNull(fuelOverview(TestData.stations, FuelType.LPG).averagePrice)
    }

    @Test
    fun fuelCost_litersAndTotal() {
        val r = fuelCost(450.0, 6.8, 43.5)!!
        assertEquals(30.6, r.first, 1e-9)
        assertEquals(BigDecimal("1331.10"), r.second)
        assertNull(fuelCost(0.0, 6.8, 43.5))
        assertNull(fuelCost(100.0, null, 43.5))
    }

    @Test
    fun tripSummary_monthWeekAndRing() {
        val today = LocalDate.of(2026, 1, 20) // Tuesday
        val s = tripSummary(TestData.trips, today, TestData.zone)
        assertEquals(44_750.0, s.monthMeters, 0.1)
        assertEquals(0.0, s.lastMonthMeters, 0.1)
        assertEquals(1, s.todayIndex)
        assertEquals(12.15, s.weekKm[0], 0.01) // Monday
        assertEquals(0.0, s.weekKm[6], 0.01) // Sunday 18th belongs to last week
        assertEquals(1f, monthFraction(s))
        assertEquals(0f, monthFraction(s.copy(monthMeters = 0.0)))
    }

    @Test
    fun parseDateInput_turkishFormat() {
        assertEquals(LocalDate.of(2026, 3, 1), parseDateInput("01.03.2026"))
        assertNull(parseDateInput("2026-03-01"))
        assertNull(parseDateInput("31.02.2026"))
    }

    // ---------------- home / all

    @Test
    fun home_mainTilesNavigate() {
        val opened = mutableListOf<String>()
        var maps = 0
        rule.setContent {
            PhoneTestTheme {
                HomeScreen(HomeUiState(weather = UiState.Ready(TestData.weather, TestData.provenance)), TestData.samplePlaying(), {}, {}, {}, {}, {}, {}, { opened += it }, onOpenMaps = { maps++; true })
            }
        }
        rule.onNodeWithTag("weather_card").assertIsDisplayed()
        listOf("media", "fuel", "weather", "trip", "all").forEach { rule.onNodeWithTag("tile_$it").performClick() }
        rule.onNodeWithTag("tile_nav").performClick()
        // Navigasyon opens the in-app TomTom navigation (Google Maps stays available inside it).
        assertEquals(listOf(HomeLinks.MEDIA, HomeLinks.FUEL, HomeLinks.WEATHER, HomeLinks.TRIP, HomeLinks.ALL, HomeLinks.NAV), opened)
        assertEquals(0, maps)
    }

    @Test
    fun allFeatures_youTubeLockedWhileDriving() {
        var calls = 0
        rule.setContent { PhoneTestTheme { AllFeaturesScreen({}, {}, videoAllowed = false, onOpenYouTube = { calls++; true }) } }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("tile_youtube"))
        rule.onNodeWithTag("tile_youtube").performClick()
        assertEquals(0, calls)
    }

    // ---------------- vehicles / maintenance

    @Test
    fun vehicles_selectAddAndShowMaintenance() {
        val repo = FakeVehicleRepository()
        val vm = VehicleViewModel(repo)
        var openedMaintenance = 0
        rule.setContent { PhoneTestTheme { VehiclesRoute(onOpenMaintenance = { openedMaintenance++ }, viewModel = vm) } }
        rule.onNodeWithText("Örnek Sedan").assertIsDisplayed()
        rule.onNodeWithTag("vehicle_v2").performClick()
        rule.waitForIdle()
        assertEquals("v2", repo.activeVehicleId.value)
        rule.onNodeWithTag("vehicle_v1").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("vehicle_add"))
        rule.onNodeWithTag("vehicle_add").performClick()
        rule.onNodeWithTag("vehicle_save").performClick()
        rule.onNodeWithText("Araç adı gerekli").assertIsDisplayed()
        rule.onNodeWithTag("vehicle_name").performTextInput("Test Kamyonet")
        rule.onNodeWithTag("vehicle_save").performClick()
        rule.waitForIdle()
        assertTrue(repo.vehicles.value.any { it.name == "Test Kamyonet" })
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("maintenance_row"))
        rule.onNodeWithTag("maintenance_row").performClick()
        assertEquals(1, openedMaintenance)
    }

    @Test
    fun maintenance_statusTexts() {
        val vm = VehicleViewModel(FakeVehicleRepository())
        // PhoneTestTheme's clock is 20.01.2026 (= VehicleTestData.today).
        rule.setContent { PhoneTestTheme { MaintenanceRoute(onBack = {}, viewModel = vm) } }
        // Oil: due at 53.000 km, odometer 48.000; due by date in 7 months.
        rule.onNodeWithText("5.000 km", substring = true).assertIsDisplayed()
        // Inspection: 122 days.
        rule.onNodeWithText("122 gün kaldı").assertIsDisplayed()
    }

    @Test
    fun maintenance_addRecordUsesKindDefaults() {
        val repo = FakeVehicleRepository(items = emptyList())
        val vm = VehicleViewModel(repo)
        rule.setContent { PhoneTestTheme { MaintenanceRoute(onBack = {}, viewModel = vm) } }
        rule.onNodeWithTag("maint_add").performClick()
        rule.onNodeWithTag("maint_save").performClick()
        rule.waitForIdle()
        val item = repo.maintenance.value.single()
        assertEquals(MaintenanceKind.OIL_CHANGE, item.kind)
        assertEquals(10_000, item.intervalKm)
        assertEquals(48_000, item.lastKm)
    }

    // ---------------- fuel

    @Test
    fun fuel_averageListsAndCalculator() {
        val overview = fuelOverview(TestData.stations, FuelType.GASOLINE)
        val opened = mutableListOf<String>()
        rule.setContent {
            PhoneTestTheme {
                FuelScreen(FuelUiState(UiState.Ready(overview, TestData.provenance), consumption = 6.8), {}, {}, {}, onOpenStation = { opened += it.id; true })
            }
        }
        rule.onNodeWithText("Benzin (Ortalama)").assertIsDisplayed()
        rule.onNodeWithText("43,55 ₺", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("fuel_calc"))
        rule.onNodeWithTag("fuel_calc_distance").performTextInput("100")
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("fuel_calc_result"))
        rule.onNodeWithTag("fuel_calc_result").assertIsDisplayed()
    }
}
