package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.ui.phone.fakes.NavTestData
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.core.navigation.Announcement
import com.innova.drive.ui.phone.navigation.NavActions
import com.innova.drive.ui.phone.navigation.NavPhase
import com.innova.drive.ui.phone.navigation.NavUiState
import com.innova.drive.core.navigation.NavigationEngine
import com.innova.drive.ui.phone.navigation.NavigationScreen
import com.innova.drive.ui.phone.navigation.NavigationViewModel
import com.innova.drive.ui.phone.navigation.RouteExtras
import com.innova.drive.core.navigation.RouteSketch
import com.innova.drive.core.navigation.spokenDistance
import com.innova.drive.core.navigation.spokenText
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class NavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val route = NavTestData.main
    private val dest = Destination("Örnek Hedef", NavTestData.destination)

    // ---------------- engine (pure)

    @Test fun progressSnapsAlongRouteAndFindsNextInstruction() {
        val e = NavigationEngine(route, 0)
        val u = e.update(GeoPoint(41.0051, 29.0041), 8f, 40f, 1_000)
        assertTrue(u.progress.offRouteMeters < 20)
        assertEquals(1, u.progress.pathIndex)
        assertEquals("turnRight", u.progress.next!!.maneuver)
        assertTrue(u.progress.remainingMeters < route.lengthMeters)
        assertEquals(50, u.progress.speedLimitKmh)
        assertFalse(u.rerouteNeeded)
    }

    @Test fun oneBadFixNeverReroutesButSustainedDeviationDoes() {
        val e = NavigationEngine(route, 0)
        val off = GeoPoint(41.0, 29.02) // ~1.3 km east of the start
        assertFalse(e.update(off, 10f, 40f, 30_000).rerouteNeeded)
        assertFalse(e.update(GeoPoint(41.0051, 29.0041), 10f, 40f, 31_000).rerouteNeeded)
        assertFalse(e.update(off, 10f, 40f, 32_000).rerouteNeeded)
        assertFalse(e.update(off, 10f, 40f, 33_000).rerouteNeeded)
        assertTrue(e.update(off, 10f, 40f, 34_000).rerouteNeeded)
        // Minimum interval between reroutes.
        repeat(3) { assertFalse(e.update(off, 10f, 40f, 35_000L + it).rerouteNeeded) }
    }

    @Test fun poorAccuracyWidensTheCorridor() {
        val e = NavigationEngine(route, 0)
        val near = GeoPoint(41.0056, 29.0041) // ~55 m off
        repeat(5) { assertFalse(e.update(near, 60f, 30f, 30_000L + it * 1000).rerouteNeeded) }
    }

    @Test fun announcementsAreSpokenOncePerBand() {
        val e = NavigationEngine(route, 0)
        // Walk towards the turn at (41.015, 29.020): ~200 m → the 300 m band once, then "now" within 60 m.
        e.update(GeoPoint(41.0100, 29.0100), 8f, 40f, 500)
        val a1 = e.update(GeoPoint(41.0140, 29.0180), 8f, 40f, 1_000).announcements
        val a2 = e.update(GeoPoint(41.0141, 29.0182), 8f, 40f, 2_000).announcements
        assertEquals(1, a1.size)
        assertEquals(1, a1.single().band)
        assertTrue(a2.isEmpty())
        val now = e.update(GeoPoint(41.0148, 29.0196), 8f, 30f, 3_000).announcements
        assertEquals(0, now.single().band)
    }

    @Test fun arrivalDetected() {
        val e = NavigationEngine(route, 0)
        assertTrue(e.update(NavTestData.destination, 5f, 5f, 1_000).progress.arrived)
    }

    @Test fun spokenTurkishPhrases() {
        val ins = RouteInstruction("turnLeft", "Sola dönün.", 0.0, GeoPoint(41.0, 29.0), null, null)
        assertEquals("300 metre sonra, sola dönün", spokenText(Announcement(ins, 1, 310.0)))
        assertEquals("Şimdi sola dönün", spokenText(Announcement(ins, 0, 40.0)))
        assertEquals("1 kilometre", spokenDistance(1_020.0))
        assertEquals("1,5 kilometre", spokenDistance(1_480.0))
        assertNull(spokenText(Announcement(ins.copy(message = null), 1, 300.0)))
    }

    @Test fun fuelCostOnlyFromRealInputs() {
        assertEquals(BigDecimal("435"), NavigationViewModel.fuelCostFor(150_000.0, 6.8, BigDecimal("42.65")))
        assertNull(NavigationViewModel.fuelCostFor(150_000.0, null, BigDecimal("42.65")))
        assertNull(NavigationViewModel.fuelCostFor(150_000.0, 6.8, null))
    }

    // ---------------- screen

    @Test fun stopPickerCategoriesThenPlacesAddStop() {
        val picked = mutableListOf<Destination>()
        val cats = mutableListOf<com.innova.drive.core.model.PlaceCategory>()
        val place = com.innova.drive.core.model.Place("x1", "Örnek Kafe", com.innova.drive.core.model.PlaceCategory.CAFE, NavTestData.destination, 400.0, "Örnek Cad.", null, null, isOpenNow = null)
        show(
            NavUiState(keyConfigured = true, phase = NavPhase.Preview(dest, NavTestData.plan, 0, com.innova.drive.ui.phone.navigation.RouteExtras()), stopPicker = com.innova.drive.ui.phone.navigation.PhoneStopPicker()),
            NavActions(onStopCategory = { cats += it }),
        )
        rule.onNodeWithTag("nav_stop_picker").assertExists()
        rule.onNodeWithTag("nav_stop_cat_cafe").performClick()
        assertEquals(listOf(com.innova.drive.core.model.PlaceCategory.CAFE), cats)
    }

    @Test fun stopPlacesAndStopListAndVoice() {
        val picked = mutableListOf<Destination>()
        var voice = 0
        val removed = mutableListOf<Int>()
        val place = com.innova.drive.core.model.Place("x1", "Örnek Kafe", com.innova.drive.core.model.PlaceCategory.CAFE, NavTestData.destination, 400.0, "Örnek Cad.", null, null, isOpenNow = null)
        val state = mutableStateOf(
            NavUiState(
                keyConfigured = true,
                phase = NavPhase.Preview(dest, NavTestData.plan, 0, com.innova.drive.ui.phone.navigation.RouteExtras(), stops = listOf(Destination("Durak A", NavTestData.destination))),
                stopPicker = com.innova.drive.ui.phone.navigation.PhoneStopPicker(com.innova.drive.core.model.PlaceCategory.CAFE, com.innova.drive.core.model.UiState.Ready(listOf(place), null)),
            ),
        )
        rule.setContent {
            PhoneTestTheme {
                NavigationScreen(state.value, NavActions(onPickStop = { picked += it }, onVoice = { voice++ }, onRemoveStop = { removed += it })) { RouteSketch(it) }
            }
        }
        rule.onNodeWithTag("nav_stop_place_x1").performClick()
        assertEquals(listOf("Örnek Kafe"), picked.map { it.name })
        state.value = state.value.copy(stopPicker = null)
        rule.waitForIdle()
        rule.onNodeWithTag("nav_stop_0").assertExists()
        state.value = state.value.copy(phase = NavPhase.Browse)
        rule.waitForIdle()
        rule.onNodeWithTag("nav_voice").performClick()
        assertEquals(1, voice)
    }

    private fun show(state: NavUiState, actions: NavActions = NavActions()) {
        rule.setContent { PhoneTestTheme { NavigationScreen(state, actions) { RouteSketch(it) } } }
    }

    @Test fun browseOffersFavoritesAndCategories() {
        val picked = mutableListOf<Destination>()
        show(
            NavUiState(here = NavTestData.origin, keyConfigured = true, favorites = listOf(FavoriteLocation(1, FavoriteKind.HOME, "Ev", NavTestData.destination, null))),
            NavActions(onPick = { picked += it }),
        )
        rule.onNodeWithText("Nereye?").assertIsDisplayed()
        rule.onNodeWithTag("nav_home").performClick()
        assertEquals(NavTestData.destination, picked.single().location)
        rule.onNodeWithTag("nav_cat_fuel").assertIsDisplayed()
    }

    @Test fun missingKeyPointsToSettings() {
        var keys = 0
        show(NavUiState(keyConfigured = false), NavActions(onOpenKeys = { keys++ }))
        rule.onNodeWithText("TomTom anahtarı gerekli").assertIsDisplayed()
        rule.onNodeWithTag("nav_open_keys").performClick()
        assertEquals(1, keys)
    }

    @Test fun addressSearchShowsResultsAndPicks() {
        val picked = mutableListOf<com.innova.drive.core.model.SearchResult>()
        val result = com.innova.drive.core.model.SearchResult("r1", "Örnek Caddesi 12", "Kadıköy, İstanbul", NavTestData.destination, 1_200.0, false)
        show(
            NavUiState(here = NavTestData.origin, keyConfigured = true, query = "örnek", results = com.innova.drive.core.model.UiState.Ready(listOf(result), TestData.provenance)),
            NavActions(onPickResult = { picked += it }),
        )
        rule.onNodeWithTag("nav_result_r1").performClick()
        assertEquals("r1", picked.single().id)
    }

    @Test fun previewShowsAlternativesAndStarts() {
        val selected = mutableListOf<Int>()
        var started = 0
        show(
            NavUiState(here = NavTestData.origin, keyConfigured = true, phase = NavPhase.Preview(dest, NavTestData.plan, 0, RouteExtras(fuelCost = BigDecimal("118")))),
            NavActions(onSelectRoute = { selected += it }, onStart = { started++ }),
        )
        rule.onNodeWithTag("nav_route_1").performClick()
        assertEquals(listOf(1), selected)
        rule.onNodeWithText("Ücretli yol", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Yakıt ≈ 118", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("nav_start").performClick()
        assertEquals(1, started)
    }

    @Test fun activeShowsManeuverEtaAndRouteSpeedLimit() {
        val p = NavigationEngine.progress(route, GeoPoint(41.0051, 29.0041), 0, TestData.now.toEpochMilli())
        var stopped = 0
        show(NavUiState(here = NavTestData.origin, keyConfigured = true, phase = NavPhase.Active(dest, route, p, false)), NavActions(onStop = { stopped++ }))
        rule.onNodeWithTag("nav_maneuver").assertIsDisplayed()
        rule.onNodeWithText("Sağa dönün, Örnek Caddesi").assertIsDisplayed()
        rule.onNodeWithTag("nav_speed_limit").assertIsDisplayed()
        rule.onNodeWithTag("nav_stop").performClick()
        assertEquals(1, stopped)
    }

    @Test fun errorsHaveClearStates() {
        show(NavUiState(keyConfigured = true, phase = NavPhase.Failed(dest, AppError.RateLimited(null))))
        rule.onNodeWithText("Bu ayki ücretsiz TomTom kullanımı doldu").assertIsDisplayed()
        rule.onNodeWithTag("nav_retry").assertIsDisplayed()
    }

    @Test fun invalidKeyPointsToSettings() {
        show(NavUiState(keyConfigured = true, phase = NavPhase.Failed(dest, AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC))))
        rule.onNodeWithText("TomTom anahtarı geçersiz").assertIsDisplayed()
    }

    @Test fun offlineStart_saysNoInternet_withRetry_andRecentAndSavedPlacesStillListed() {
        var retried = 0
        val picked = mutableListOf<Destination>()
        val recent = Destination("Son Gidilen", GeoPoint(41.02, 29.02), "Örnek Mahallesi")
        val saved = com.innova.drive.core.model.SavedPlace(7, "Kayıtlı Yer", GeoPoint(41.03, 29.03))
        show(
            NavUiState(
                keyConfigured = true,
                phase = NavPhase.Failed(dest, AppError.NoNetwork),
                // The failed destination itself is not repeated in the list.
                recents = listOf(dest, recent),
                saved = listOf(saved),
            ),
            NavActions(onRetry = { retried++ }, onPick = { picked += it }),
        )
        rule.onNodeWithText("İnternet yok").assertIsDisplayed()
        rule.onNodeWithTag("nav_retry").performClick()
        assertEquals(1, retried)
        rule.onNodeWithText("Kayıtlı Yer").assertIsDisplayed()
        rule.onNodeWithText("Son Gidilen").performClick()
        assertEquals(listOf(recent), picked)
        rule.onNodeWithTag("nav_offline_pick_2").assertDoesNotExist()
    }

    @Test fun activeOffline_showsConnectionPill_andKeepsGuidance() {
        val p = NavigationEngine.progress(route, GeoPoint(41.0051, 29.0041), 0, TestData.now.toEpochMilli())
        show(
            NavUiState(
                here = NavTestData.origin, keyConfigured = true,
                phase = NavPhase.Active(dest, route, p, false, connection = com.innova.drive.core.navigation.GuidanceConnection.OFFLINE_REROUTE),
            ),
        )
        rule.onNodeWithText("Çevrimdışı · yeni rota bekleniyor").assertIsDisplayed()
        rule.onNodeWithTag("nav_maneuver").assertIsDisplayed()
    }

    @Test fun activeOnline_noConnectionPill() {
        val p = NavigationEngine.progress(route, GeoPoint(41.0051, 29.0041), 0, TestData.now.toEpochMilli())
        show(NavUiState(here = NavTestData.origin, keyConfigured = true, phase = NavPhase.Active(dest, route, p, false)))
        rule.onNodeWithTag("navi_offline", useUnmergedTree = true).assertDoesNotExist()
    }
}
