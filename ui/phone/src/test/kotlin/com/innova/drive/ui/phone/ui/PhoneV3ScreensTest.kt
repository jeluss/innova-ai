package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.compat.CarCompatibilityScreen
import com.innova.drive.ui.phone.compat.CompatActions
import com.innova.drive.ui.phone.compat.CompatUiState
import com.innova.drive.ui.phone.settings.DataSourcesScreen
import com.innova.drive.ui.phone.earthquake.EarthquakeActions
import com.innova.drive.ui.phone.earthquake.EarthquakeScreen
import com.innova.drive.ui.phone.earthquake.EarthquakeViewModel
import com.innova.drive.ui.phone.fakes.FakeEarthquakeRepository
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakePharmacyRepository
import com.innova.drive.ui.phone.fakes.FakePlayback
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.SafetyStates
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.fakes.V3TestData
import com.innova.drive.ui.phone.fakes.unsupportedProvince
import com.innova.drive.ui.phone.home.HomeScreen
import com.innova.drive.ui.phone.home.HomeUiState
import com.innova.drive.ui.phone.media.MediaHubScreen
import com.innova.drive.ui.phone.media.MediaHubUiState
import com.innova.drive.ui.phone.media.MediaLinks
import com.innova.drive.ui.phone.pharmacy.PharmacyActions
import com.innova.drive.ui.phone.pharmacy.PharmacyMode
import com.innova.drive.ui.phone.pharmacy.PharmacyScreen
import com.innova.drive.ui.phone.pharmacy.PharmacyViewModel
import com.innova.drive.ui.phone.platform.PhonePermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class PhoneV3ScreensTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val located = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION))

    // ---------------- pharmacy ----------------

    private class PharmacyRecorder {
        val calls = mutableListOf<String>()
        val navigations = mutableListOf<String>()
        var callResult = true
        val actions = PharmacyActions(
            call = { calls += it; callResult },
            navigate = { navigations += it.id; true },
            openAppSettings = {},
        )
    }

    private fun pharmacy(vm: PharmacyViewModel, recorder: PharmacyRecorder) {
        rule.setContent {
            PhoneTestTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                PharmacyScreen(state, onBack = {}, onSelect = vm::select, onRefresh = { vm.refresh() }, actions = recorder.actions)
            }
        }
    }

    @Test
    fun pharmacy_onDutyListDialsAndNavigates() {
        val vm = PharmacyViewModel(FakePharmacyRepository(), located, SavedStateHandle()).also { it.loadIfNeeded() }
        val recorder = PharmacyRecorder()
        pharmacy(vm, recorder)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("call_test:1"))
        rule.onNodeWithTag("call_test:1").performClick()
        assertEquals(listOf(V3TestData.dutyPharmacy.phone), recorder.calls)
        rule.onNodeWithTag("nav_test:1").performClick()
        assertEquals(listOf("test:1"), recorder.navigations)
    }

    @Test
    fun pharmacy_uncoveredProvinceListsNearbyWithoutDutyMark() {
        val repo = FakePharmacyRepository(nearResult = DataResult.Error(unsupportedProvince))
        val vm = PharmacyViewModel(repo, located, SavedStateHandle()).also { it.loadIfNeeded() }
        pharmacy(vm, PharmacyRecorder())
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("pharmacy_nearby"))
        rule.onNodeWithTag("pharmacy_nearby").assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("pharmacy_osm:node/1"))
        rule.onNodeWithTag("on_duty_osm:node/1").assertDoesNotExist()
    }

    @Test
    fun pharmacy_provinceChipLoadsThatProvince() {
        val repo = FakePharmacyRepository()
        val vm = PharmacyViewModel(repo, FakeEnvironment(), SavedStateHandle()).also { it.loadIfNeeded() }
        pharmacy(vm, PharmacyRecorder())
        rule.onNodeWithTag("pharmacy_error").assertIsDisplayed()
        rule.onNodeWithTag("pharmacy_mode_p35").performClick()
        rule.waitForIdle()
        assertEquals(PharmacyMode.Province(35), vm.state.value.mode)
        assertEquals(listOf("province:35"), repo.calls)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("pharmacy_duty_header"))
    }

    @Test
    fun pharmacy_failedDialShowsBanner() {
        val vm = PharmacyViewModel(FakePharmacyRepository(), located, SavedStateHandle()).also { it.loadIfNeeded() }
        val recorder = PharmacyRecorder().apply { callResult = false }
        pharmacy(vm, recorder)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("call_test:1"))
        rule.onNodeWithTag("call_test:1").performClick()
        rule.onNodeWithTag("action_failed_test:1").assertIsDisplayed()
    }

    // ---------------- earthquakes ----------------

    @Test
    fun earthquakes_notificationCtaAsksOnceThenSettings() {
        val env = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION), notificationsOn = false)
        val vm = EarthquakeViewModel(FakeEarthquakeRepository(), FakeSettingsRepository(AppSettings(earthquakeAlertsEnabled = true)), env, SavedStateHandle())
        vm.loadIfNeeded()
        var asked = 0
        var settingsOpened = 0
        rule.setContent {
            PhoneTestTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                EarthquakeScreen(state, onBack = {}, vm = vm, actions = EarthquakeActions({ asked++ }, { settingsOpened++ }, {}))
            }
        }
        rule.onNodeWithTag("quake_notif_button").performClick()
        assertEquals(1, asked)
        vm.onNotificationPermissionResult() // still refused
        rule.waitForIdle()
        rule.onNodeWithTag("quake_notif_button").performClick()
        assertEquals("never re-asks with the system dialog", 1, asked)
        assertEquals(1, settingsOpened)
    }

    @Test
    fun earthquakes_listFilterAndProvisionalMarking() {
        val vm = EarthquakeViewModel(FakeEarthquakeRepository(), FakeSettingsRepository(), located, SavedStateHandle())
        vm.loadIfNeeded()
        rule.setContent {
            PhoneTestTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                EarthquakeScreen(state, onBack = {}, vm = vm, actions = EarthquakeActions({}, {}, {}))
            }
        }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("quake_KANDILLI:test2"))
        rule.onNodeWithText("İlksel").assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("quake_filter_4.0"))
        rule.onNodeWithTag("quake_filter_4.0").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("quake_KANDILLI:test2").assertDoesNotExist()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("switch_quake_alerts"))
    }

    @Test
    fun earthquakes_alertSwitchWritesSettings() {
        val settings = FakeSettingsRepository(AppSettings(earthquakeAlertsEnabled = false))
        val vm = EarthquakeViewModel(FakeEarthquakeRepository(), settings, located, SavedStateHandle())
        rule.setContent {
            PhoneTestTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                EarthquakeScreen(state, onBack = {}, vm = vm, actions = EarthquakeActions({}, {}, {}))
            }
        }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("switch_quake_alerts"))
        rule.onNodeWithTag("switch_quake_alerts").performClick()
        rule.waitForIdle()
        assertTrue(settings.state.value.earthquakeAlertsEnabled)
    }

    // ---------------- car compatibility ----------------

    @Test
    fun compat_openAndroidAutoSettingsReportsOutcome() {
        var opened = 0
        val actions = CompatActions(
            openAndroidAutoSettings = { opened++; AaSettingsOutcome.APP_INFO },
            openStore = {}, openAppSettings = {}, openLocationSettings = {}, openNotificationSettings = {}, openNotificationAccess = {},
        )
        rule.setContent {
            PhoneTestTheme { CarCompatibilityScreen(CompatUiState(androidAuto = TestData.apps.values.first()), onBack = {}, actions = actions) }
        }
        rule.onNodeWithTag("compat_hero").assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("open_aa_settings"))
        rule.onNodeWithTag("open_aa_settings").performClick()
        assertEquals(1, opened)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("aa_outcome"))
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("check_CAR_SPEED"))
    }

    @Test
    fun compat_carSpeedButtonOpensAppPermissionsAndSideloadShowsMediaOnlyNote() {
        var appSettings = 0
        val actions = CompatActions(
            openAndroidAutoSettings = { AaSettingsOutcome.APP_INFO },
            openStore = {}, openAppSettings = { appSettings++ }, openLocationSettings = {}, openNotificationSettings = {}, openNotificationAccess = {},
        )
        rule.setContent {
            PhoneTestTheme { CarCompatibilityScreen(CompatUiState(androidAuto = TestData.apps.values.first()), onBack = {}, actions = actions) }
        }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("open_car_speed_permission"))
        rule.onNodeWithTag("open_car_speed_permission").performClick()
        assertEquals(1, appSettings)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("aa_play_note"))
        rule.onNodeWithText("Diğer araç ekranları için uygulamayı Google Play veya UnknownAuto ile kurun.").assertIsDisplayed()
    }

    @Test
    fun compat_playStoreInstallHidesUnknownSourcesSteps() {
        val actions = CompatActions(
            openAndroidAutoSettings = { AaSettingsOutcome.APP_INFO },
            openStore = {}, openAppSettings = {}, openLocationSettings = {}, openNotificationSettings = {}, openNotificationAccess = {},
        )
        rule.setContent {
            PhoneTestTheme {
                CarCompatibilityScreen(
                    CompatUiState(androidAuto = TestData.apps.values.first(), installer = "com.android.vending"),
                    onBack = {}, actions = actions,
                )
            }
        }
        rule.onNodeWithTag("compat_hero").assertIsDisplayed()
        rule.onNodeWithTag("aa_play_note").assertDoesNotExist()
    }

    @Test
    fun dataSources_listsAttributions() {
        rule.setContent { PhoneTestTheme { DataSourcesScreen(onBack = {}) } }
        rule.onNodeWithTag("data_source_0").assertIsDisplayed()
        rule.onNodeWithText("OpenStreetMap").assertIsDisplayed()
    }

    // ---------------- home: Arabam nerede? ----------------

    private fun home(state: HomeUiState, onWalk: (com.innova.drive.core.model.ParkedLocation) -> Boolean) {
        rule.setContent {
            PhoneTestTheme { HomeScreen(state, TestData.samplePlaying(), {}, {}, {}, {}, {}, {}, {}, onWalkToCar = onWalk) }
        }
    }

    private val homeState = HomeUiState(
        safety = SafetyStates.disconnected,
        network = NetworkStatus(online = true, metered = false),
        fuel = UiState.Loading,
        weather = UiState.Loading,
    )

    @Test
    fun home_parkedCardWalksToCar() {
        val walked = mutableListOf<com.innova.drive.core.model.ParkedLocation>()
        home(homeState.copy(parked = TestData.parked)) { walked += it; false }
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("home_parked_card"))
        rule.onNodeWithText("Arabam nerede?").assertIsDisplayed()
        rule.onNodeWithTag("home_parked_note").assertIsDisplayed()
        rule.onNodeWithText("1 sa önce", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("home_parked_walk").performClick()
        assertEquals(listOf(TestData.parked), walked)
        rule.onNodeWithTag("home_parked_walk_failed").assertIsDisplayed()
    }

    @Test
    fun home_noParkedLocationHidesCard() {
        home(homeState) { true }
        rule.onNodeWithTag("home_parked_card").assertDoesNotExist()
    }

    // ---------------- media hub: YouTube ----------------

    private fun mediaHub(state: MediaHubUiState, onYouTube: () -> Boolean, navigated: MutableList<String>) {
        rule.setContent {
            PhoneTestTheme {
                MediaHubScreen(
                    state, TestData.samplePlaying(), FakePlayback(TestData.samplePlaying()), {}, {}, {}, {},
                    onNavigate = { navigated += it },
                    onOpenYouTubeApp = onYouTube,
                )
            }
        }
    }

    @Test
    fun mediaHub_youTubeOpensTheOfficialAppAndInnovaExtrasStayInside() {
        var opened = 0
        val navigated = mutableListOf<String>()
        mediaHub(MediaHubUiState(spotifyConnection = SpotifyConnectionState.DISCONNECTED), { opened++; true }, navigated)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_youtube_app"))
        rule.onNodeWithTag("row_youtube_app").performClick()
        assertEquals(1, opened)
        assertTrue("the app row must not open the in-app screen", navigated.isEmpty())
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_youtube_inside"))
        rule.onNodeWithTag("row_youtube_inside").performClick()
        assertEquals(listOf(MediaLinks.YOUTUBE), navigated)
    }

    @Test
    fun mediaHub_youTubeLockedWhileDrivingAndFailureIsShown() {
        var opened = 0
        mediaHub(MediaHubUiState(spotifyConnection = SpotifyConnectionState.DISCONNECTED, videoAllowed = false), { opened++; false }, mutableListOf())
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_youtube_app"))
        rule.onNodeWithTag("row_youtube_app").performClick()
        assertEquals("video apps stay locked while the car is moving", 0, opened)
    }

    @Test
    fun mediaHub_youTubeOpenFailureShowsBanner() {
        mediaHub(MediaHubUiState(spotifyConnection = SpotifyConnectionState.DISCONNECTED), { false }, mutableListOf())
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_youtube_app"))
        rule.onNodeWithTag("row_youtube_app").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("youtube_open_failed").assertIsDisplayed()
    }
}
