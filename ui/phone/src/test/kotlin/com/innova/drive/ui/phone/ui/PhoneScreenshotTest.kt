package com.innova.drive.ui.phone.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.compat.CarCompatibilityScreen
import com.innova.drive.ui.phone.compat.CompatActions
import com.innova.drive.ui.phone.compat.CompatUiState
import com.innova.drive.ui.phone.earthquake.EarthquakeActions
import com.innova.drive.ui.phone.earthquake.EarthquakeScreen
import com.innova.drive.ui.phone.earthquake.EarthquakeViewModel
import com.innova.drive.ui.phone.fakes.FakeEarthquakeRepository
import com.innova.drive.ui.phone.fakes.FakePharmacyRepository
import com.innova.drive.ui.phone.fakes.FakeTollRepository
import com.innova.drive.ui.phone.fakes.TollTestData
import com.innova.drive.ui.phone.toll.TollRouteBuilderScreen
import com.innova.drive.ui.phone.toll.TollRouteViewModel
import com.innova.drive.ui.phone.toll.TollScreen
import com.innova.drive.ui.phone.toll.TollViewModel
import com.innova.drive.ui.phone.pharmacy.PharmacyActions
import com.innova.drive.ui.phone.pharmacy.PharmacyScreen
import com.innova.drive.ui.phone.pharmacy.PharmacyViewModel
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeExternalMediaController
import com.innova.drive.ui.phone.fakes.FakeLocalMediaRepository
import com.innova.drive.ui.phone.fakes.FakePlayback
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
import com.innova.drive.ui.phone.home.HomeScreen
import com.innova.drive.ui.phone.home.HomeUiState
import com.innova.drive.ui.phone.home.summarizeFuel
import com.innova.drive.ui.phone.keys.ApiKeysRoute
import com.innova.drive.ui.phone.keys.ApiKeysViewModel
import com.innova.drive.ui.phone.media.MediaHubScreen
import com.innova.drive.ui.phone.media.MediaHubUiState
import com.innova.drive.ui.phone.onboarding.OnboardingFlow
import com.innova.drive.ui.phone.onboarding.OnboardingStep
import com.innova.drive.ui.phone.onboarding.OnboardingViewModel
import com.innova.drive.ui.phone.platform.PhonePermission
import com.innova.drive.ui.phone.settings.SettingsRoute
import com.innova.drive.ui.phone.settings.SettingsViewModel
import com.innova.drive.ui.phone.sources.MediaSourcesRoute
import com.innova.drive.ui.phone.sources.MediaSourcesViewModel
import com.innova.drive.ui.phone.trip.TripRoute
import com.innova.drive.ui.phone.trip.TripViewModel
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LANDSCAPE = "w915dp-h412dp-land-xhdpi"

/**
 * Renders the phone screens at 412×915 dp (Galaxy S21 Ultra portrait) and writes PNGs to
 * `ui/phone/build/screenshots/phone/` for review (copied to `docs/screenshots/phone/`). Test fakes only.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class PhoneScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        // Draw the window directly: Robolectric's captureToImage() waits for a hardware redraw that never comes.
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val dir = File("build/screenshots/phone").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun onboarding(step: OnboardingStep, name: String) {
        val vm = OnboardingViewModel(
            FakeSettingsRepository(),
            FakeSecretStore(),
            FakeSpotifyController(),
            FakeSafetyController(),
            FakeEnvironment(apps = TestData.apps, granted = setOf(PhonePermission.FINE_LOCATION, PhonePermission.COARSE_LOCATION)),
            FakeStepStore(step.ordinal),
            FakeExternalMediaController(),
        )
        rule.setContent { PhoneTestTheme { OnboardingFlow(vm, RecordingPlatform().actions) } }
        capture(name)
    }

    private fun home(name: String, theme: ThemeMode = ThemeMode.DARK, fontScale: Float = 1f) {
        val state = HomeUiState(
            safety = SafetyStates.connectedStopped,
            network = NetworkStatus(online = true, metered = true),
            fuel = UiState.Ready(summarizeFuel(TestData.stations, FuelType.GASOLINE), TestData.provenance),
            weather = UiState.Ready(TestData.weather, TestData.provenance),
            parked = TestData.parked,
        )
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PhoneTestTheme(theme) {
                    HomeScreen(state, TestData.samplePlaying(), {}, {}, {}, {}, {}, {}, {})
                }
            }
        }
        capture(name)
    }

    @Test fun onboarding_step1_welcome() = onboarding(OnboardingStep.WELCOME, "onboarding_1_welcome")
    @Test fun onboarding_step2_permissions() = onboarding(OnboardingStep.PERMISSIONS, "onboarding_2_permissions")
    @Test fun onboarding_step3_androidAuto() = onboarding(OnboardingStep.ANDROID_AUTO, "onboarding_3_android_auto")
    @Test fun onboarding_step4_media() = onboarding(OnboardingStep.MEDIA, "onboarding_4_media")
    @Test fun onboarding_step5_done() = onboarding(OnboardingStep.DONE, "onboarding_5_done")

    @Test fun home() = home("home")
    @Test fun home_light() = home("home_light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = LANDSCAPE) fun home_landscape() = home("home_landscape")
    @Test fun home_fontScale130() = home("home_font_1_3", fontScale = 1.3f)

    @Test
    fun settings() {
        val vm = SettingsViewModel(FakeSettingsRepository(AppSettings(onboardingCompleted = true, preferredBrands = setOf("opet", "shell"))), FakeEnvironment(), FakeStepStore())
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        capture("settings")
    }

    @Test
    fun apiKeys() {
        val vm = ApiKeysViewModel(FakeSecretStore(mapOf(SecretKey.YOUTUBE_API_KEY to TestData.YOUTUBE_KEY)), FakeSpotifyController())
        rule.setContent { PhoneTestTheme { ApiKeysRoute(onBack = {}, viewModel = vm) } }
        capture("api_keys")
    }

    @Test
    fun mediaSources() {
        val vm = MediaSourcesViewModel(FakeTvRepository(), FakeLocalMediaRepository(), FakeRadioRepository())
        rule.setContent { PhoneTestTheme { MediaSourcesRoute(onBack = {}, viewModel = vm) } }
        capture("media_sources")
    }

    @Test
    fun trip() {
        val vm = TripViewModel(FakeTripRepository(), FakeSettingsRepository())
        rule.setContent { PhoneTestTheme { TripRoute(viewModel = vm) } }
        capture("trip")
    }

    @Test
    fun mediaHub() {
        val playback = FakePlayback(TestData.samplePlaying())
        rule.setContent {
            PhoneTestTheme {
                MediaHubScreen(
                    MediaHubUiState(spotifyConnection = SpotifyConnectionState.DISCONNECTED, videoAllowed = false),
                    TestData.samplePlaying(), playback, {}, {}, {}, {}, {},
                )
            }
        }
        capture("media_hub_locked")
    }

    @Test
    fun pharmacy() {
        val vm = PharmacyViewModel(FakePharmacyRepository(), FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION)), SavedStateHandle())
        vm.loadIfNeeded()
        val actions = PharmacyActions({ true }, { true }, {})
        rule.setContent { PhoneTestTheme { PharmacyScreen(vm.state.collectAsState().value, {}, vm::select, { vm.refresh() }, actions) } }
        capture("pharmacy")
    }

    @Test
    fun earthquakes() {
        val vm = EarthquakeViewModel(
            FakeEarthquakeRepository(),
            FakeSettingsRepository(AppSettings(earthquakeAlertsEnabled = true)),
            FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION, PhonePermission.NOTIFICATIONS)),
            SavedStateHandle(),
        )
        vm.loadIfNeeded()
        rule.setContent { PhoneTestTheme { EarthquakeScreen(vm.state.collectAsState().value, {}, vm, EarthquakeActions({}, {}, {})) } }
        capture("earthquakes")
    }

    @Test
    fun compat() {
        val state = CompatUiState(
            androidAuto = TestData.apps.values.first(),
            googleMaps = TestData.apps.values.last(),
            fineLocation = true,
            locationService = true,
            notificationsEnabled = true,
            safety = SafetyStates.disconnected,
        )
        val actions = CompatActions({ AaSettingsOutcome.SETTINGS }, {}, {}, {}, {}, {})
        rule.setContent { PhoneTestTheme { CarCompatibilityScreen(state, {}, actions) } }
        capture("car_compat")
    }

    private fun toll(name: String) {
        val repo = FakeTollRepository(routes = listOf(TollTestData.savedRoute))
        val vm = TollViewModel(repo).also { it.loadIfNeeded() }
        rule.setContent { PhoneTestTheme { TollScreen(vm.state.collectAsState().value, {}, {}, {}, {}, {}, {}) } }
        capture(name)
    }

    @Test fun toll() = toll("toll")
    @Test @Config(qualifiers = LANDSCAPE) fun toll_landscape() = toll("toll_landscape")

    @Test
    fun tollBuilder() {
        val vm = TollRouteViewModel(FakeTollRepository(routes = listOf(TollTestData.savedRoute)), SavedStateHandle(mapOf(TollRouteViewModel.ARG_ID to "route-1")))
        rule.setContent { PhoneTestTheme { TollRouteBuilderScreen(vm.state.collectAsState().value, vm, {}) } }
        capture("toll_route_builder")
    }

    @Test
    fun tollExitPicker() {
        val vm = TollRouteViewModel(FakeTollRepository(), SavedStateHandle())
        vm.openMotorwayPicker()
        vm.pickMotorway(TollTestData.motorway)
        vm.pickEntry("Örnek Giriş")
        rule.setContent { PhoneTestTheme { TollRouteBuilderScreen(vm.state.collectAsState().value, vm, {}) } }
        capture("toll_exit_picker")
    }
}
