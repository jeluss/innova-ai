package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeExternalMediaController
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
    fun homeCard_offersMapOnly_neverMentionsKeysOrPlaces() {
        val state = TrafficUiState(
            loaded = true,
            home = TrafficTestData.place(FavoriteKind.HOME, TrafficTestData.home),
        )
        rule.setContent { PhoneTestTheme { TrafficCard(state, actions, onOpenSettings = { events += "settings" }) } }
        rule.onNodeWithTag("traffic_show_map").assertTextContains("Harita").performClick()
        assertEquals(listOf("map"), events)
        assertEquals(0, rule.onAllNodesWithTag("traffic_route_HOME").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("traffic_set_places").fetchSemanticsNodes().size)
        assertEquals(0, count("anahtar"))
        assertEquals(0, count("TomTom"))
    }

    @Test
    fun trafficSettings_noPlacesSection_advancedLineOnlyHere() {
        rule.setContent {
            PhoneTestTheme {
                TrafficSettingsScreen(
                    state = TrafficUiState(loaded = true),
                    actions = actions,
                    onSaveCurrent = {},
                    onSaveCoordinates = { _, _, _ -> true },
                    onRemove = {},
                    onMessageShown = {},
                    onOpenKeys = { events += "keys" },
                    onBack = {},
                    showLiveMap = false,
                )
            }
        }
        assertEquals(0, rule.onAllNodesWithTag("place_HOME").fetchSemanticsNodes().size)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("traffic_advanced_keys"))
        rule.onNodeWithTag("traffic_advanced_keys").performClick()
        assertEquals(listOf("keys"), events)
    }

    @Test
    fun settings_trafficRowAndKeysOnlyUnderAdvanced() {
        val vm = SettingsViewModel(FakeSettingsRepository(AppSettings(onboardingCompleted = true)), FakeEnvironment(), FakeStepStore())
        val routes = mutableListOf<String>()
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = { routes += it }, viewModel = vm) } }
        rule.onNodeWithTag("row_traffic").performClick()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_keys"))
        rule.onNodeWithText("Spotify, YouTube, TomTom").assertIsDisplayed()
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
            FakeExternalMediaController(),
        )
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, RecordingPlatform().actions) } }
        return vm
    }

    @Test
    fun onboarding_neverAsksForTrafficKeys() {
        onboarding(OnboardingStep.WELCOME)
        for (step in OnboardingStep.entries) {
            if (step != OnboardingStep.entries.first()) rule.onNodeWithTag("onboarding_next").performClick()
            assertEquals(step.name, 0, rule.onAllNodesWithText("TomTom", substring = true).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun onboarding_mediaStep_clientIdCollapsedUntilAsked() {
        onboarding(OnboardingStep.MEDIA)
        assertEquals(0, rule.onAllNodesWithText("Yapıştırın").fetchSemanticsNodes().size)
        rule.onNodeWithTag("onboarding_next").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("ob_spotify_advanced"))
        rule.onNodeWithTag("ob_spotify_advanced").performClick()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("ob_input_SPOTIFY_CLIENT_ID"))
        rule.onNodeWithTag("ob_input_SPOTIFY_CLIENT_ID").assertIsDisplayed()
    }
}
