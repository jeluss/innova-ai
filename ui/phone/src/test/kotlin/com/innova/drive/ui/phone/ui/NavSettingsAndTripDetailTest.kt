package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavMapTheme
import com.innova.drive.core.model.NavRouteType
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteAvoid
import com.innova.drive.core.model.SavedPlace
import com.innova.drive.core.model.SavedPlacesRepository
import com.innova.drive.core.model.TrackPoint
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.navigation.NavSettingsScreen
import com.innova.drive.ui.phone.navigation.NavSettingsViewModel
import com.innova.drive.ui.phone.trip.TripDetailScreen
import com.innova.drive.ui.phone.trip.TripDetailState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class NavSettingsAndTripDetailTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val main = MainDispatcherRule()

    private class Saved : SavedPlacesRepository {
        override val places = MutableStateFlow(listOf(SavedPlace(1, "Annem", GeoPoint(41.0, 29.0))))
        override suspend fun add(name: String, location: GeoPoint, address: String?) =
            SavedPlace(places.value.size + 1L, name, location, address).also { places.value = places.value + it }
        override suspend fun rename(id: Long, name: String) { places.value = places.value.map { if (it.id == id) it.copy(name = name) else it } }
        override suspend fun remove(id: Long) { places.value = places.value.filterNot { it.id == id } }
    }

    private class Session : NavigationSession {
        override val session = MutableStateFlow<NavSession?>(null)
        override val recents: Flow<List<Destination>> = flowOf(listOf(Destination("Örnek Kafe", GeoPoint(41.05, 29.05), "Örnek Cad.")))
        override fun start(destination: Destination, route: Route) = Unit
        override fun stop() = Unit
        override fun setMuted(muted: Boolean) = Unit
    }

    @Test fun preferencesToggleAndRecentsCanBeSaved() {
        val settings = FakeSettingsRepository(AppSettings())
        val saved = Saved()
        val vm = NavSettingsViewModel(settings, saved, Session())
        rule.setContent {
            PhoneTestTheme {
                val s by vm.state.collectAsState()
                val p by vm.places.collectAsState()
                val r by vm.recents.collectAsState()
                NavSettingsScreen(s, p, r, vm, onBack = {}, onOpenHomeWork = {})
            }
        }
        rule.onNodeWithTag("navset_type_EFFICIENT").performClick()
        rule.onNodeWithTag("navset_avoid_TOLL_ROADS").performClick()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("navset_voice"))
        rule.onNodeWithTag("navset_voice").performClick()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("navset_theme_LIGHT"))
        rule.onNodeWithTag("navset_theme_LIGHT").performClick()
        rule.waitForIdle()
        val st = settings.state.value
        assertEquals(NavRouteType.EFFICIENT, st.navRouteType)
        assertEquals(setOf(RouteAvoid.TOLL_ROADS), st.navAvoids)
        assertEquals(false, st.navVoiceGuidance)
        assertEquals(NavMapTheme.LIGHT, st.navMapTheme)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("navset_save_0"))
        rule.onNodeWithTag("navset_save_0").performClick()
        rule.waitForIdle()
        assertTrue(saved.places.value.any { it.name == "Örnek Kafe" })
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("navset_delete_1"))
        rule.onNodeWithTag("navset_delete_1").performClick()
        rule.waitForIdle()
        assertTrue(saved.places.value.none { it.id == 1L })
    }

    @Test fun tripDetailShowsPathFiguresAndSpeed() {
        val track = (0..12).map { i -> TrackPoint(GeoPoint(41.0 + i * 0.002, 29.0 + i * 0.001), i * 10_000L, 30f + i * 3) }
        val trip = TestData.trips.first()
        rule.setContent { PhoneTestTheme { TripDetailScreen(TripDetailState(trip, track), onBack = {}) } }
        rule.onNodeWithTag("trip_map").assertIsDisplayed()
        rule.onNodeWithTag("route_sketch", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("trip_speed_chart"))
        rule.onNodeWithTag("trip_figures").assertExists()
    }
}
