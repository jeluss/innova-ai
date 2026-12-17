package com.innova.drive.ui.phone.ui

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import com.innova.drive.core.model.AccentColor
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.SecretKey
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeExternalMediaController
import com.innova.drive.ui.phone.fakes.FakeLocalMediaRepository
import com.innova.drive.ui.phone.fakes.FakeRadioRepository
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeSpotifyController
import com.innova.drive.ui.phone.fakes.FakeStepStore
import com.innova.drive.ui.phone.fakes.FakeTripRepository
import com.innova.drive.ui.phone.fakes.FakeTvRepository
import com.innova.drive.ui.phone.fakes.SafetyStates
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.keys.ApiKeysRoute
import com.innova.drive.ui.phone.keys.ApiKeysViewModel
import com.innova.drive.ui.phone.onboarding.OnboardingFlow
import com.innova.drive.ui.phone.onboarding.OnboardingStep
import com.innova.drive.ui.phone.onboarding.OnboardingViewModel
import com.innova.drive.ui.phone.settings.SettingsRoute
import com.innova.drive.ui.phone.settings.SettingsViewModel
import com.innova.drive.ui.phone.sources.MediaSourcesRoute
import com.innova.drive.ui.phone.sources.MediaSourcesViewModel
import com.innova.drive.ui.phone.trip.TripRoute
import com.innova.drive.ui.phone.trip.TripViewModel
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
class PhoneScreensTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    // ---------------- onboarding ----------------

    private val obSettings = FakeSettingsRepository()
    private val obSteps = FakeStepStore()
    private val obSafety = FakeSafetyController()

    private fun onboardingVm() = OnboardingViewModel(obSettings, FakeSecretStore(), FakeSpotifyController(), obSafety, FakeEnvironment(apps = TestData.apps), obSteps, FakeExternalMediaController())

    @Test
    fun onboarding_nextBackAndFinish() {
        val vm = onboardingVm()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, RecordingPlatform().actions) } }
        rule.onNodeWithTag("onboarding_title").assertTextEquals("Hoş geldiniz")
        rule.onNodeWithTag("onboarding_step").assertTextEquals("Adım 1 / 5")
        rule.onNodeWithTag("onboarding_next").performClick()
        rule.onNodeWithTag("onboarding_title").assertTextEquals("İzinler")
        rule.onNodeWithTag("onboarding_step").assertTextEquals("Adım 2 / 5")
        assertEquals(1, obSteps.step)
        rule.onNodeWithTag("onboarding_back").performClick()
        rule.onNodeWithTag("onboarding_title").assertTextEquals("Hoş geldiniz")
        repeat(OnboardingStep.entries.size - 1) { rule.onNodeWithTag("onboarding_next").performClick() }
        rule.onNodeWithTag("onboarding_title").assertTextEquals("Hazırsınız")
        rule.onNodeWithTag("summary_ANDROID_AUTO").assertIsDisplayed()
        assertFalse(obSettings.state.value.onboardingCompleted)
        rule.onNodeWithTag("onboarding_finish").performClick()
        rule.waitForIdle()
        assertTrue(obSettings.state.value.onboardingCompleted)
    }

    @Test
    fun onboarding_permissionsAskedOnceThenSettings() {
        obSteps.step = OnboardingStep.PERMISSIONS.ordinal
        val vm = onboardingVm()
        val platform = RecordingPlatform()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, platform.actions) } }
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("grant_permissions"))
        rule.onNodeWithTag("grant_permissions").performClick()
        assertEquals(1, platform.requested.size)
        assertTrue(platform.requested.single().contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
        vm.onPermissionsResult() // user denied
        rule.waitForIdle()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasText("Uygulama ayarlarını aç"))
        rule.onNodeWithText("Uygulama ayarlarını aç").performClick()
        assertEquals("never re-asks with the system dialog", 1, platform.requested.size)
        assertEquals(1, platform.settingsOpened)
    }

    @Test
    fun onboarding_androidAutoStepShowsLiveConnection() {
        obSteps.step = OnboardingStep.ANDROID_AUTO.ordinal
        val vm = onboardingVm()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, RecordingPlatform().actions) } }
        rule.onNodeWithText("Bağlı değil", useUnmergedTree = true).assertIsDisplayed()
        obSafety.mutable.value = SafetyStates.connectedStopped
        rule.waitForIdle()
        rule.onNodeWithText("Bağlı", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun onboarding_permissionRowsShowLiveStateAndMicIsRequested() {
        obSteps.step = OnboardingStep.PERMISSIONS.ordinal
        val vm = onboardingVm()
        val platform = RecordingPlatform()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, platform.actions) } }
        rule.onNodeWithTag("perm_microphone").assertIsDisplayed()
        rule.onNodeWithTag("onboarding_next").assertTextEquals("Atla")
        rule.onNodeWithTag("grant_permissions").performClick()
        assertTrue(platform.requested.single().contains(android.Manifest.permission.RECORD_AUDIO))
        platform.microphone = true
        vm.onPermissionsResult()
        vm.refreshEnvironment()
        rule.waitForIdle()
        rule.onNodeWithTag("perm_microphone").assert(hasText("İzin verildi", substring = true))
    }

    @Test
    fun onboarding_unknownSourcesRowOpensAndroidAutoAndStepsOnDemand() {
        obSteps.step = OnboardingStep.ANDROID_AUTO.ordinal
        val vm = onboardingVm()
        val platform = RecordingPlatform()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, platform.actions) } }
        rule.onNodeWithTag("aa_steps").assertDoesNotExist()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("open_aa_settings"))
        rule.onNodeWithTag("open_aa_settings").performClick()
        assertEquals(1, platform.aaSettingsOpened)
        rule.onNodeWithTag("aa_outcome", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("aa_steps_toggle"))
        rule.onNodeWithTag("aa_steps_toggle").performClick()
        rule.onNodeWithTag("aa_steps").assertExists()
        rule.onNodeWithTag("onboarding_next").assertTextEquals("İleri")
    }

    @Test
    fun onboarding_mediaStepOpensNotificationAccessAndKeySheet() {
        obSteps.step = OnboardingStep.MEDIA.ordinal
        val secrets = FakeSecretStore()
        val vm = OnboardingViewModel(obSettings, secrets, FakeSpotifyController(), obSafety, FakeEnvironment(apps = TestData.apps), obSteps, FakeExternalMediaController())
        val platform = RecordingPlatform()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, platform.actions) } }
        rule.onNodeWithTag("ob_open_media_access").performClick()
        assertEquals(1, platform.notificationAccessOpened)
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("ob_spotify_client_id"))
        rule.onNodeWithTag("ob_spotify_client_id").performClick()
        rule.onNodeWithTag("input_SPOTIFY_CLIENT_ID").performTextInput(TestData.SPOTIFY_ID)
        rule.onNodeWithTag("save_SPOTIFY_CLIENT_ID").performClick()
        rule.waitForIdle()
        assertEquals(TestData.SPOTIFY_ID, secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
        rule.onNodeWithTag("ob_client_id_value", useUnmergedTree = true).assertTextEquals("•••• cd9f")
        rule.onNodeWithText(TestData.SPOTIFY_ID, substring = true).assertDoesNotExist()
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("spotify_test"))
        rule.onNodeWithTag("spotify_test").assertExists()
    }

    @Test
    fun onboarding_summaryRowJumpsBackToItsStep() {
        obSteps.step = OnboardingStep.DONE.ordinal
        val vm = onboardingVm()
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, RecordingPlatform().actions) } }
        rule.onNodeWithTag("onboarding_line").assertTextEquals("1 öğe işlem bekliyor")
        rule.onNodeWithTag("onboarding_list").performScrollToNode(hasTestTag("summary_LOCATION"))
        rule.onNodeWithTag("summary_LOCATION").performClick()
        rule.onNodeWithTag("onboarding_title").assertTextEquals("İzinler")
    }

    @Test
    fun settings_kurulumSihirbaziReopensTheWizardAtStepOne() {
        val repo = FakeSettingsRepository(AppSettings(onboardingCompleted = true))
        val steps = FakeStepStore(OnboardingStep.MEDIA.ordinal)
        val vm = SettingsViewModel(repo, FakeEnvironment(), steps)
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_onboarding"))
        rule.onNodeWithTag("row_onboarding").performClick()
        rule.onNodeWithText("Başlat").performClick()
        rule.waitForIdle()
        assertFalse(repo.state.value.onboardingCompleted)
        assertEquals(0, steps.step)
    }

    // ---------------- API keys ----------------

    @Test
    fun apiKeys_storedSecretsAreMasked() {
        val secrets = FakeSecretStore(mapOf(SecretKey.YOUTUBE_API_KEY to TestData.YOUTUBE_KEY))
        val vm = ApiKeysViewModel(secrets, FakeSpotifyController())
        rule.setContent { PhoneTestTheme { ApiKeysRoute(onBack = {}, viewModel = vm) } }
        // The masked tail is the row's value (merged into the clickable row).
        rule.onNodeWithTag("masked_YOUTUBE_API_KEY", useUnmergedTree = true).assertTextEquals("•••• wxyz")
        rule.onNodeWithText(TestData.YOUTUBE_KEY, substring = true).assertDoesNotExist()

        // Enter a Spotify client id in its sheet: saved, then shown masked only.
        rule.onNodeWithTag("key_row_SPOTIFY_CLIENT_ID").performClick()
        rule.onNodeWithTag("input_SPOTIFY_CLIENT_ID").performTextInput(TestData.SPOTIFY_ID)
        rule.onNodeWithTag("save_SPOTIFY_CLIENT_ID").performClick()
        rule.waitForIdle()
        assertEquals(TestData.SPOTIFY_ID, secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
        // The masked tail is the row's value (merged into the clickable row).
        rule.onNodeWithTag("masked_SPOTIFY_CLIENT_ID", useUnmergedTree = true).assertTextEquals("•••• cd9f")
        rule.onNodeWithText(TestData.SPOTIFY_ID, substring = true).assertDoesNotExist()
    }

    @Test
    fun apiKeys_invalidSpotifyIdShowsErrorAndIsNotSaved() {
        val secrets = FakeSecretStore()
        val vm = ApiKeysViewModel(secrets, FakeSpotifyController())
        rule.setContent { PhoneTestTheme { ApiKeysRoute(onBack = {}, viewModel = vm) } }
        rule.onNodeWithTag("key_row_SPOTIFY_CLIENT_ID").performClick()
        rule.onNodeWithTag("input_SPOTIFY_CLIENT_ID").performTextInput("abc")
        rule.onNodeWithTag("save_SPOTIFY_CLIENT_ID").performClick()
        rule.onNodeWithText("Spotify Client ID 32 karakterlik", substring = true).assertIsDisplayed()
        assertNull(secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
    }

    @Test
    fun apiKeys_clearNeedsConfirmation() {
        val secrets = FakeSecretStore(mapOf(SecretKey.YOUTUBE_API_KEY to TestData.YOUTUBE_KEY))
        val vm = ApiKeysViewModel(secrets, FakeSpotifyController())
        rule.setContent { PhoneTestTheme { ApiKeysRoute(onBack = {}, viewModel = vm) } }
        rule.onNodeWithTag("key_row_YOUTUBE_API_KEY").performClick()
        rule.onNodeWithTag("clear_YOUTUBE_API_KEY").performClick()
        rule.onNodeWithText("Vazgeç").performClick()
        assertEquals(TestData.YOUTUBE_KEY, secrets.values.value[SecretKey.YOUTUBE_API_KEY])
        rule.onNodeWithTag("key_row_YOUTUBE_API_KEY").performClick()
        rule.onNodeWithTag("clear_YOUTUBE_API_KEY").performClick()
        rule.onNodeWithTag("confirm_delete").performClick()
        rule.waitForIdle()
        assertNull(secrets.values.value[SecretKey.YOUTUBE_API_KEY])
    }

    // ---------------- settings ----------------

    @Test
    fun settings_togglesWriteThrough() {
        val repo = FakeSettingsRepository(AppSettings(onboardingCompleted = true))
        val vm = SettingsViewModel(repo, FakeEnvironment(), FakeStepStore())
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        for ((tag, read) in listOf<Pair<String, (AppSettings) -> Boolean>>(
            "switch_voice" to { it.voiceAlertsEnabled },
            "switch_pretrip_weather" to { it.preTripWeatherAlerts },
            "switch_resume" to { it.resumePlaybackOnConnect },
            "switch_low_data" to { it.lowDataMode },
            "switch_reduce_animations" to { it.reduceAnimations },
        )) {
            val before = read(repo.state.value)
            rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag(tag))
            rule.onNodeWithTag(tag).performClick()
            rule.waitForIdle()
            assertEquals(tag, !before, read(repo.state.value))
        }
    }

    @Test
    fun settings_accentPickerWritesThrough() {
        val repo = FakeSettingsRepository(AppSettings(onboardingCompleted = true))
        val vm = SettingsViewModel(repo, FakeEnvironment(), FakeStepStore())
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_accent"))
        rule.onNodeWithTag("row_accent").performClick()
        for (accent in listOf(AccentColor.PURPLE, AccentColor.BLUE, AccentColor.RED, AccentColor.YELLOW, AccentColor.GREEN, AccentColor.AMBER)) {
            val tag = "accent_${accent.name.lowercase()}"
            rule.onNodeWithTag(tag).performClick()
            rule.waitForIdle()
            assertEquals(accent, repo.state.value.accentColor)
            rule.onNodeWithTag(tag).assertIsSelected()
        }
    }

    @Test
    fun settings_advancedScreenRequiresConfirmation() {
        val repo = FakeSettingsRepository(AppSettings(onboardingCompleted = true))
        val vm = SettingsViewModel(repo, FakeEnvironment(), FakeStepStore())
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_advanced"))
        rule.onNodeWithTag("row_advanced").performClick()
        rule.onNodeWithText("Değişiklik için telefonu araçtan ayırıp yeniden bağlayın.").assertIsDisplayed()
        rule.onNodeWithText("Vazgeç").performClick()
        assertFalse(repo.state.value.advancedCarScreenEnabled)
        rule.onNodeWithTag("row_advanced").performClick()
        rule.onNodeWithTag("advanced_confirm").performClick()
        rule.waitForIdle()
        assertTrue(repo.state.value.advancedCarScreenEnabled)
    }

    // ---------------- delete confirmations ----------------

    @Test
    fun trip_deleteHistoryConfirm() {
        val trips = FakeTripRepository()
        val vm = TripViewModel(trips, FakeSettingsRepository())
        rule.setContent { PhoneTestTheme { TripRoute(viewModel = vm) } }
        rule.onNodeWithText("Geçmiş").performClick()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("delete_history"))
        rule.onNodeWithTag("delete_history").performClick()
        rule.onNodeWithText("Vazgeç").performClick()
        assertEquals(0, trips.deleteCalls)
        rule.onNodeWithTag("delete_history").performClick()
        rule.onNodeWithTag("confirm_delete").performClick()
        rule.waitForIdle()
        assertEquals(1, trips.deleteCalls)
        rule.onNodeWithText("Henüz kayıtlı yolculuk yok").assertIsDisplayed()
    }

    @Test
    fun sources_deletePlaylistAndFolderConfirm() {
        val tv = FakeTvRepository()
        val local = FakeLocalMediaRepository()
        val vm = MediaSourcesViewModel(tv, local, FakeRadioRepository())
        rule.setContent { PhoneTestTheme { MediaSourcesRoute(onBack = {}, viewModel = vm) } }
        rule.onNodeWithTag("delete_playlist_1").performClick()
        rule.onNodeWithText("Vazgeç").performClick()
        assertTrue(tv.deleted.isEmpty())
        rule.onNodeWithTag("delete_playlist_1").performClick()
        rule.onNodeWithTag("confirm_delete").performClick()
        rule.waitForIdle()
        assertEquals(listOf(1L), tv.deleted)
        rule.onNodeWithText("\"Test listesi\" silindi.").assertIsDisplayed()

        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("remove_folder_Örnek Videolar"))
        rule.onNodeWithTag("remove_folder_Örnek Videolar").performClick()
        rule.onNodeWithTag("confirm_delete").performClick()
        rule.waitForIdle()
        assertEquals(listOf(TestData.folders[1].uri), local.removed)
    }

    @Test
    fun sources_addUrlValidatesBeforeImport() {
        val tv = FakeTvRepository()
        val vm = MediaSourcesViewModel(tv, FakeLocalMediaRepository(), FakeRadioRepository())
        rule.setContent { PhoneTestTheme { MediaSourcesRoute(onBack = {}, viewModel = vm) } }
        rule.onNodeWithTag("add_url").performClick()
        rule.onNodeWithTag("field_url").performTextInput("example.org/list")
        rule.onNodeWithTag("import_confirm").performClick()
        rule.onNodeWithText("Liste için bir ad girin.").assertIsDisplayed()
        rule.onNodeWithText("http:// veya https:// ile başlayan geçerli bir adres girin.").assertIsDisplayed()
        assertTrue(tv.imports.isEmpty())
        rule.onNodeWithTag("field_name").performTextInput("Benim listem")
        rule.onNodeWithTag("field_url").performTextClearance()
        rule.onNodeWithTag("field_url").performTextInput("https://test.invalid/x.m3u")
        rule.onNodeWithTag("import_confirm").performClick()
        rule.waitForIdle()
        assertEquals(Triple("Benim listem", "https://test.invalid/x.m3u", null), tv.imports.single())
    }
}
