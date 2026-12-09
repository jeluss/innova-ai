package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeSpotifyController
import com.innova.drive.ui.phone.fakes.FakeStepStore
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.fakes.TrafficTestData
import com.innova.drive.ui.phone.onboarding.OnboardingFlow
import com.innova.drive.ui.phone.onboarding.OnboardingStep
import com.innova.drive.ui.phone.onboarding.OnboardingViewModel
import com.innova.drive.ui.phone.settings.SettingsLinks
import com.innova.drive.ui.phone.settings.SettingsRoute
import com.innova.drive.ui.phone.settings.SettingsViewModel
import com.innova.drive.ui.phone.traffic.TrafficActions
import com.innova.drive.ui.phone.traffic.TrafficCard
import com.innova.drive.ui.phone.traffic.TrafficSettingsScreen
import com.innova.drive.ui.phone.traffic.TrafficUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class KeylessTrafficScreensTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun count(text: String, substring: Boolean = true) =
        rule.onAllNodesWithText(text, substring = substring, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().size

    private val events = mutableListOf<String>()
    private val actions = TrafficActions(showMap = { events += "map" }, routeTo = { events += "route:${it.name}" })

    @Test
    fun homeCard_withoutKeyOrPlaces_offersMapAndPlaces_neverMentionsKeys() {
        rule.setContent { PhoneTestTheme { TrafficCard(TrafficUiState(loaded = true), actions, onOpenSettings = { events += "settings" }) } }
        rule.onNodeWithText("Trafiği Google Maps'te göster").performClick()
        rule.onNodeWithTag("traffic_set_places").performClick()
        assertEquals(listOf("map", "settings"), events)
        assertEquals(0, count("anahtar"))
        assertEquals(0, count("API"))
        assertEquals(0, count("TomTom"))
    }

    @Test
    fun homeCard_withPlaces_routesToHomeAndWork() {
        val state = TrafficUiState(
            loaded = true,
            home = TrafficTestData.place(FavoriteKind.HOME, TrafficTestData.home),
            work = TrafficTestData.place(FavoriteKind.WORK, TrafficTestData.work),
        )
        rule.setContent { PhoneTestTheme { TrafficCard(state, actions, onOpenSettings = {}) } }
        rule.onNodeWithText("Eve trafik durumu").performClick()
        rule.onNodeWithText("İşe trafik durumu").performClick()
        assertEquals(listOf("route:HOME", "route:WORK"), events)
    }

    @Test
    fun trafficSettings_coordinatesValidatedAndAdvancedLineOnlyHere() {
        val saved = mutableListOf<Triple<FavoriteKind, String, String?>>()
        rule.setContent {
            PhoneTestTheme {
                TrafficSettingsScreen(
                    state = TrafficUiState(loaded = true),
                    actions = actions,
                    onSaveCurrent = { events += "current:${it.name}" },
                    onSaveCoordinates = { k, t, n -> (com.innova.drive.core.model.CoordinateText.parse(t) != null).also { ok -> if (ok) saved += Triple(k, t, n) } },
                    onRemove = {},
                    onMessageShown = {},
                    onOpenKeys = { events += "keys" },
                    onBack = {},
                )
            }
        }
        rule.onNodeWithTag("save_current_HOME").performClick()
        rule.onNodeWithTag("enter_coordinates_WORK").performClick()
        rule.onNodeWithTag("field_coordinates").performTextInput("Levent")
        rule.onNodeWithTag("coordinates_save").performClick()
        rule.onNodeWithText("Geçerli bir koordinat girin (ör. 41.0123, 29.0456).").assertIsDisplayed()
        assertTrue(saved.isEmpty())
        rule.onNodeWithText("Vazgeç").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("traffic_advanced_keys"))
        rule.onNodeWithText("Gelişmiş: TomTom anahtarı ile ayrıntılı trafik (isteğe bağlı)").assertIsDisplayed()
        rule.onNodeWithTag("traffic_advanced_keys").performClick()
        assertEquals(listOf("current:HOME", "keys"), events)
    }

    @Test
    fun trafficSettings_validCoordinatesSave() {
        val saved = mutableListOf<Triple<FavoriteKind, String, String?>>()
        rule.setContent {
            PhoneTestTheme {
                TrafficSettingsScreen(
                    state = TrafficUiState(loaded = true),
                    actions = actions,
                    onSaveCurrent = {},
                    onSaveCoordinates = { k, t, n -> saved += Triple(k, t, n); true },
                    onRemove = {},
                    onMessageShown = {},
                    onOpenKeys = {},
                    onBack = {},
                )
            }
        }
        rule.onNodeWithTag("enter_coordinates_WORK").performClick()
        rule.onNodeWithTag("field_coordinates").performTextInput("41.0765, 29.0122")
        rule.onNodeWithTag("field_note").performTextInput("Ofis")
        rule.onNodeWithTag("coordinates_save").performClick()
        rule.waitForIdle()
        assertEquals(listOf(Triple(FavoriteKind.WORK, "41.0765, 29.0122", "Ofis")), saved)
        assertEquals(0, rule.onAllNodesWithText("Geçerli bir koordinat", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun settings_trafficRowAndKeysOnlyUnderAdvanced() {
        val vm = SettingsViewModel(FakeSettingsRepository(AppSettings(onboardingCompleted = true)), FakeEnvironment(), FakeStepStore())
        val routes = mutableListOf<String>()
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = { routes += it }, viewModel = vm) } }
        rule.onNodeWithTag("row_traffic").performClick()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_keys"))
        rule.onNodeWithText("İsteğe bağlı • Spotify, YouTube, TomTom").assertIsDisplayed()
        rule.onNodeWithTag("row_keys").performClick()
        assertEquals(listOf(SettingsLinks.TRAFFIC, SettingsLinks.KEYS), routes)
    }

    private fun onboarding(step: OnboardingStep): OnboardingViewModel {
        val vm = OnboardingViewModel(
            FakeSettingsRepository(),
            FakeSecretStore(),
            FakeSpotifyController(),
            FakeSafetyController(),
            FakeEnvironment(apps = TestData.apps),
            FakeStepStore(step.ordinal),
        )
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, RecordingPlatform().actions) } }
        return vm
    }

    @Test
    fun onboarding_weatherTrafficStep_hasNoKeyEntry() {
        onboarding(OnboardingStep.WEATHER_TRAFFIC)
        rule.onNodeWithText("Hava durumu ve trafik anahtarsız çalışır.").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("ob_skip_hint"))
        rule.onNodeWithText("Bu adımı atlayabilirsiniz, her şey anahtarsız çalışır.").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("TomTom", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Yapıştırın").fetchSemanticsNodes().size)
    }

    @Test
    fun onboarding_spotifyStep_clientIdCollapsedUntilAsked() {
        onboarding(OnboardingStep.SPOTIFY)
        assertEquals(0, rule.onAllNodesWithText("Yapıştırın").fetchSemanticsNodes().size)
        rule.onNodeWithText("Bu adımı atlayabilirsiniz, her şey anahtarsız çalışır.").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_next").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("ob_spotify_advanced"))
        rule.onNodeWithTag("ob_spotify_advanced").performClick()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("ob_input_SPOTIFY_CLIENT_ID"))
        rule.onNodeWithTag("ob_input_SPOTIFY_CLIENT_ID").assertIsDisplayed()
    }
}
