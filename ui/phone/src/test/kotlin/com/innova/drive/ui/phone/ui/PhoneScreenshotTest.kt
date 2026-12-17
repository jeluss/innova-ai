package com.innova.drive.ui.phone.ui

import com.innova.drive.core.model.AccentColor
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.ui.phone.diagnostics.DiagnosticsRoute
import com.innova.drive.ui.phone.diagnostics.DiagnosticsViewModel
import com.innova.drive.ui.phone.fakes.FakeYouTubeRepository
import com.innova.drive.ui.phone.fakes.TrafficTestData
import com.innova.drive.ui.phone.settings.DataSourcesScreen
import com.innova.drive.ui.phone.traffic.TrafficActions
import com.innova.drive.ui.phone.traffic.TrafficSettingsScreen
import com.innova.drive.ui.phone.traffic.TrafficUiState
import com.innova.drive.ui.phone.video.TvActions
import com.innova.drive.ui.phone.video.TvPlayerSlot
import com.innova.drive.ui.phone.video.TvScreen
import com.innova.drive.ui.phone.video.TvUiState
import com.innova.drive.ui.phone.video.VideoCanvas
import com.innova.drive.ui.phone.video.VideoControlsOverlay
import com.innova.drive.ui.phone.video.VideoGate
import com.innova.drive.ui.phone.video.YouTubeRoute
import com.innova.drive.ui.phone.video.YouTubeViewModel
import java.io.File
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LANDSCAPE = "w915dp-h412dp-land-xhdpi"

/** Full-length review renders (whole scroll content in one PNG). */
private const val TALL = "w412dp-h2400dp-port-xhdpi"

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

    private fun onboarding(step: OnboardingStep, name: String, theme: ThemeMode) {
        val vm = OnboardingViewModel(
            FakeSettingsRepository(),
            FakeSecretStore(),
            FakeSpotifyController(),
            FakeSafetyController(),
            FakeEnvironment(apps = TestData.apps, granted = setOf(PhonePermission.FINE_LOCATION, PhonePermission.COARSE_LOCATION)),
            FakeStepStore(step.ordinal),
            FakeExternalMediaController(),
        )
        rule.setContent { PhoneTestTheme(theme) { OnboardingFlow(vm, RecordingPlatform().actions) } }
        capture(name)
    }

    private fun home(
        name: String,
        theme: ThemeMode = ThemeMode.DARK,
        fontScale: Float = 1f,
        accent: AccentColor = AccentColor.AMBER,
        own: com.innova.drive.ui.car.playback.PlaybackUiState = TestData.samplePlaying(),
        external: com.innova.drive.ui.phone.home.ExternalNowPlaying = com.innova.drive.ui.phone.home.ExternalNowPlaying(),
    ) {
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
                PhoneTestTheme(theme, accent) {
                    HomeScreen(state, own, {}, {}, {}, {}, {}, {}, {}, external = external)
                }
            }
        }
        capture(name)
    }

    @Test fun onboarding_1_welcome_dark() = onboarding(OnboardingStep.WELCOME, "onboarding_1_welcome_dark", ThemeMode.DARK)
    @Test fun onboarding_1_welcome_light() = onboarding(OnboardingStep.WELCOME, "onboarding_1_welcome_light", ThemeMode.LIGHT)
    @Test fun onboarding_2_permissions_dark() = onboarding(OnboardingStep.PERMISSIONS, "onboarding_2_permissions_dark", ThemeMode.DARK)
    @Test fun onboarding_2_permissions_light() = onboarding(OnboardingStep.PERMISSIONS, "onboarding_2_permissions_light", ThemeMode.LIGHT)
    @Test fun onboarding_3_android_auto_dark() = onboarding(OnboardingStep.ANDROID_AUTO, "onboarding_3_android_auto_dark", ThemeMode.DARK)
    @Test fun onboarding_3_android_auto_light() = onboarding(OnboardingStep.ANDROID_AUTO, "onboarding_3_android_auto_light", ThemeMode.LIGHT)
    @Test fun onboarding_4_media_dark() = onboarding(OnboardingStep.MEDIA, "onboarding_4_media_dark", ThemeMode.DARK)
    @Test fun onboarding_4_media_light() = onboarding(OnboardingStep.MEDIA, "onboarding_4_media_light", ThemeMode.LIGHT)
    @Test fun onboarding_5_done_dark() = onboarding(OnboardingStep.DONE, "onboarding_5_done_dark", ThemeMode.DARK)
    @Test fun onboarding_5_done_light() = onboarding(OnboardingStep.DONE, "onboarding_5_done_light", ThemeMode.LIGHT)

    @Test fun home() = home("home")

    /** INNOVA player idle, Spotify playing (system media session). */
    @Test fun home_spotify() = home(
        "home_spotify",
        own = com.innova.drive.ui.car.playback.PlaybackUiState(connected = true),
        external = com.innova.drive.ui.phone.home.ExternalNowPlaying(
            com.innova.drive.core.model.MediaSessionAccess.GRANTED,
            com.innova.drive.core.model.ExternalPlayback(
                packageName = "com.spotify.music", appName = "Spotify", title = "Gece Yolu (Akustik)", artist = "Örnek Sanatçı",
                album = null, durationMs = 214_000, positionMs = 61_000, isPlaying = true, canPlayPause = true,
                canSkipNext = true, canSkipPrevious = true, artworkKey = null,
            ),
        ),
    )
    @Test fun home_light() = home("home_light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = LANDSCAPE) fun home_landscape() = home("home_landscape")
    @Test fun home_fontScale130() = home("home_font_1_3", fontScale = 1.3f)
    @Test @Config(qualifiers = TALL) fun home_full() = home("home_full")
    @Test @Config(qualifiers = TALL) fun home_full_fontScale130() = home("home_full_font_1_3", fontScale = 1.3f)
    @Test @Config(qualifiers = TALL) fun home_full_light() = home("home_full_light", ThemeMode.LIGHT)

    private fun settingsShot(name: String, accent: AccentColor = AccentColor.AMBER, theme: ThemeMode = ThemeMode.DARK) {
        val vm = SettingsViewModel(FakeSettingsRepository(AppSettings(onboardingCompleted = true, preferredBrands = setOf("opet", "shell"), accentColor = accent)), FakeEnvironment(), FakeStepStore())
        rule.setContent { PhoneTestTheme(theme, accent) { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        capture(name)
    }

    @Test fun settings() = settingsShot("settings")
    @Test fun settings_accent_blue() = settingsShot("settings_accent_blue", AccentColor.BLUE)
    @Test fun settings_accent_green_light() = settingsShot("settings_accent_green_light", AccentColor.GREEN, ThemeMode.LIGHT)
    @Test fun home_accent_purple() = home("home_accent_purple", accent = AccentColor.PURPLE)
    @Test fun home_accent_blue() = home("home_accent_blue", accent = AccentColor.BLUE)
    @Test fun home_accent_red() = home("home_accent_red", accent = AccentColor.RED)
    @Test fun home_accent_yellow() = home("home_accent_yellow", accent = AccentColor.YELLOW)
    @Test fun home_accent_green() = home("home_accent_green", accent = AccentColor.GREEN)
    @Test fun home_accent_yellow_light() = home("home_accent_yellow_light", ThemeMode.LIGHT, accent = AccentColor.YELLOW)
    @Test @Config(qualifiers = TALL) fun settings_full() = settingsShot("settings_full")

    // ---------------- Ayarlar redesign (2026-12-17): docs/screenshots/phone/settings_*.png

    private fun settingsVm() = SettingsViewModel(
        FakeSettingsRepository(AppSettings(onboardingCompleted = true, preferredBrands = setOf("opet", "shell"), accentColor = AccentColor.BLUE)),
        FakeEnvironment(),
        FakeStepStore(),
    )

    private fun settingsRoot(name: String, theme: ThemeMode) {
        val vm = settingsVm()
        rule.setContent { PhoneTestTheme(theme, AccentColor.BLUE) { SettingsRoute(onNavigate = {}, viewModel = vm) } }
        capture(name)
    }

    @Test fun settings_root_dark() = settingsRoot("settings_root_dark", ThemeMode.DARK)
    @Test fun settings_root_light() = settingsRoot("settings_root_light", ThemeMode.LIGHT)
    @Test @Config(qualifiers = TALL) fun settings_root_full_dark() = settingsRoot("settings_root_full_dark", ThemeMode.DARK)
    @Test @Config(qualifiers = TALL) fun settings_root_full_light() = settingsRoot("settings_root_full_light", ThemeMode.LIGHT)

    private fun settingsSub(name: String, theme: ThemeMode, screen: @androidx.compose.runtime.Composable (SettingsViewModel) -> Unit) {
        val vm = settingsVm()
        rule.setContent { PhoneTestTheme(theme, AccentColor.BLUE) { screen(vm) } }
        capture(name)
    }

    @Test fun settings_driving_dark() = settingsSub("settings_driving_dark", ThemeMode.DARK) { com.innova.drive.ui.phone.settings.DrivingSettingsRoute(onBack = {}, viewModel = it) }
    @Test fun settings_driving_light() = settingsSub("settings_driving_light", ThemeMode.LIGHT) { com.innova.drive.ui.phone.settings.DrivingSettingsRoute(onBack = {}, viewModel = it) }
    @Test @Config(qualifiers = TALL) fun settings_fuel_dark() = settingsSub("settings_fuel_dark", ThemeMode.DARK) { com.innova.drive.ui.phone.settings.FuelSettingsRoute(onBack = {}, viewModel = it) }
    @Test @Config(qualifiers = TALL) fun settings_fuel_light() = settingsSub("settings_fuel_light", ThemeMode.LIGHT) { com.innova.drive.ui.phone.settings.FuelSettingsRoute(onBack = {}, viewModel = it) }

    private fun navSettings(name: String, theme: ThemeMode) {
        val places = listOf(com.innova.drive.core.model.SavedPlace(1, "Annem", com.innova.drive.ui.phone.fakes.NavTestData.destination, "Örnek Cad. 12, Kadıköy"))
        val recents = listOf(com.innova.drive.core.model.Destination("Örnek Kafe", com.innova.drive.core.model.GeoPoint(41.05, 29.05), "Test Sok. 3, Beşiktaş"))
        rule.setContent {
            PhoneTestTheme(theme, AccentColor.BLUE) {
                com.innova.drive.ui.phone.navigation.NavSettingsScreen(AppSettings(onboardingCompleted = true), places, recents, null, onBack = {}, onOpenHomeWork = {})
            }
        }
        capture(name)
    }

    @Test @Config(qualifiers = TALL) fun settings_navigation_dark() = navSettings("settings_navigation_dark", ThemeMode.DARK)
    @Test @Config(qualifiers = TALL) fun settings_navigation_light() = navSettings("settings_navigation_light", ThemeMode.LIGHT)

    private fun keysShot(name: String, theme: ThemeMode) {
        val vm = ApiKeysViewModel(
            FakeSecretStore(mapOf(SecretKey.YOUTUBE_API_KEY to TestData.YOUTUBE_KEY, SecretKey.SPOTIFY_CLIENT_ID to TestData.SPOTIFY_ID)),
            FakeSpotifyController(),
        )
        rule.setContent { PhoneTestTheme(theme, AccentColor.BLUE) { ApiKeysRoute(onBack = {}, viewModel = vm) } }
        capture(name)
    }

    @Test fun settings_keys_dark() = keysShot("settings_keys_dark", ThemeMode.DARK)
    @Test fun settings_keys_light() = keysShot("settings_keys_light", ThemeMode.LIGHT)

    private fun dataSourcesShot(name: String, theme: ThemeMode) {
        rule.setContent { PhoneTestTheme(theme, AccentColor.BLUE) { DataSourcesScreen(onBack = {}, toll = UiState.Ready(TollTestData.info), onOpenUrl = { true }) } }
        capture(name)
    }

    @Test @Config(qualifiers = TALL) fun settings_data_sources_dark() = dataSourcesShot("settings_data_sources_dark", ThemeMode.DARK)
    @Test @Config(qualifiers = TALL) fun settings_data_sources_light() = dataSourcesShot("settings_data_sources_light", ThemeMode.LIGHT)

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

    // ---------------- media, TV, YouTube ----------------

    @Test
    fun mediaHubUnlocked() {
        val playback = FakePlayback(TestData.samplePlaying())
        rule.setContent {
            PhoneTestTheme {
                MediaHubScreen(
                    MediaHubUiState(spotifyConnection = SpotifyConnectionState.NOT_CONFIGURED, videoAllowed = true),
                    TestData.samplePlaying(), playback, {}, {}, {}, {}, {},
                )
            }
        }
        capture("media_hub")
    }

    private fun tvShot(name: String, fullscreen: Boolean, selected: Boolean = true, allowed: Boolean = true) {
        val channels = TvShots.channels
        val state = TvUiState(
            channels = channels,
            selected = if (selected) channels[1] else null,
            nowNext = TvShots.nowNext,
            gate = VideoGate(allowed, if (allowed) MotionState.PARKED else MotionState.MOVING),
        )
        rule.setContent {
            PhoneTestTheme {
                TvScreen(state, fullscreen, {}, {}, {}, TvShots.noActions, TvShots.fakePlayer)
            }
        }
        capture(name)
    }

    @Test fun tv() = tvShot("tv", fullscreen = false)
    @Test fun tvList() = tvShot("tv_channels", fullscreen = false, selected = false)
    @Test fun tvLocked() = tvShot("tv_locked", fullscreen = false, allowed = false)
    @Test @Config(qualifiers = LANDSCAPE) fun tvFullscreen() = tvShot("tv_fullscreen", fullscreen = true)

    @Test
    fun youtube() {
        val channel = YouTubeChannel("UC0000000000000000000000", "Örnek Kanal", null)
        val yt = FakeYouTubeRepository(hasKey = false, subscribed = listOf(channel))
        val vm = YouTubeViewModel(yt, FakeSafetyController(), FakeSettingsRepository())
        rule.setContent { PhoneTestTheme { YouTubeRoute(FakePlayback(TestData.samplePlaying()), onBack = {}, onOpenKeys = {}, viewModel = vm) } }
        capture("youtube")
    }

    // ---------------- settings sub-screens ----------------

    @Test
    fun trafficSettings() {
        val state = TrafficUiState(
            loaded = true,
            home = TrafficTestData.place(FavoriteKind.HOME, TrafficTestData.home, "Kadıköy, İstanbul"),
            center = TestData.here,
            located = true,
        )
        rule.setContent {
            PhoneTestTheme {
                TrafficSettingsScreen(state, TrafficActions({}, {}), {}, { _, _, _ -> true }, {}, {}, {}, onBack = {})
            }
        }
        capture("traffic_settings")
    }

    @Test
    fun dataSources() {
        rule.setContent { PhoneTestTheme { DataSourcesScreen(onBack = {}, toll = UiState.Ready(TollTestData.info), onOpenUrl = { true }) } }
        capture("data_sources")
    }

    @Test
    fun diagnostics() {
        val vm = DiagnosticsViewModel(FakeEnvironment(apps = TestData.apps), FakeSecretStore(), FakeSafetyController(), FakeSpotifyController())
        rule.setContent { PhoneTestTheme { DiagnosticsRoute(onBack = {}, viewModel = vm) } }
        capture("diagnostics")
    }

    // ---------------- v5 screens

    @Test fun splash() {
        rule.setContent { PhoneTestTheme { com.innova.drive.ui.phone.components.BrandSplash("Akıllı Sürüş Asistanı", Modifier.fillMaxSize()) } }
        capture("v5_splash")
    }

    @Test fun vehicles() {
        val vm = com.innova.drive.ui.phone.vehicle.VehicleViewModel(com.innova.drive.ui.phone.fakes.FakeVehicleRepository())
        rule.setContent { PhoneTestTheme { com.innova.drive.ui.phone.vehicle.VehiclesRoute(onOpenMaintenance = {}, viewModel = vm) } }
        capture("v5_vehicles")
    }

    @Test fun maintenance() {
        val vm = com.innova.drive.ui.phone.vehicle.VehicleViewModel(com.innova.drive.ui.phone.fakes.FakeVehicleRepository())
        rule.setContent { PhoneTestTheme { com.innova.drive.ui.phone.vehicle.MaintenanceRoute(onBack = {}, viewModel = vm) } }
        capture("v5_maintenance")
    }

    @Test fun fuel() {
        val o = com.innova.drive.ui.phone.fuel.fuelOverview(TestData.stations, FuelType.GASOLINE)
        rule.setContent {
            PhoneTestTheme { com.innova.drive.ui.phone.fuel.FuelScreen(com.innova.drive.ui.phone.fuel.FuelUiState(UiState.Ready(o, TestData.provenance), 6.8), {}, {}, {}, { true }) }
        }
        capture("v5_fuel")
    }

    @Test fun weather() {
        val hourly = (0 until 12).map { i ->
            com.innova.drive.core.model.HourlyForecast(TestData.now.plusSeconds(3_600L * i), 3.0 + i % 4, if (i in 4..6) 60 else 10, null, null,
                if (i in 4..6) com.innova.drive.core.model.WeatherCondition.RAIN else com.innova.drive.core.model.WeatherCondition.CLOUDY)
        }
        val w = TestData.weather.copy(hourly = hourly)
        rule.setContent { PhoneTestTheme { com.innova.drive.ui.phone.home.WeatherScreen(UiState.Ready(w, TestData.provenance), {}, {}, {}) } }
        capture("v5_weather")
    }

    @Test fun allFeatures() {
        rule.setContent { PhoneTestTheme { com.innova.drive.ui.phone.home.AllFeaturesScreen({}, {}) } }
        capture("v5_all")
    }

    @Test fun trip_stats() {
        val vm = TripViewModel(FakeTripRepository(), FakeSettingsRepository())
        rule.setContent { PhoneTestTheme { TripRoute(viewModel = vm) } }
        rule.onNodeWithText("İstatistik").performClick()
        capture("trip_stats")
    }


    // ---------------- navigation (map drawn by RouteSketch: the GL map cannot run under Robolectric)

    private fun nav(name: String, state: com.innova.drive.ui.phone.navigation.NavUiState) {
        rule.setContent {
            PhoneTestTheme { com.innova.drive.ui.phone.navigation.NavigationScreen(state, com.innova.drive.ui.phone.navigation.NavActions()) { com.innova.drive.core.navigation.RouteSketch(it) } }
        }
        capture(name)
    }

    private val navDest = com.innova.drive.core.model.Destination("Örnek Hedef", com.innova.drive.ui.phone.fakes.NavTestData.destination)

    @Test fun nav_overview() = nav(
        "nav_1_overview",
        com.innova.drive.ui.phone.navigation.NavUiState(
            here = com.innova.drive.ui.phone.fakes.NavTestData.origin, keyConfigured = true, parked = TestData.parked,
            favorites = listOf(com.innova.drive.core.model.FavoriteLocation(1, com.innova.drive.core.model.FavoriteKind.HOME, "Ev", com.innova.drive.ui.phone.fakes.NavTestData.destination, null)),
        ),
    )

    @Test fun nav_search() = nav(
        "nav_2_search",
        com.innova.drive.ui.phone.navigation.NavUiState(
            here = com.innova.drive.ui.phone.fakes.NavTestData.origin, keyConfigured = true,
            category = com.innova.drive.core.model.PlaceCategory.FUEL,
            places = UiState.Ready(
                TestData.stations.map { s -> com.innova.drive.core.model.Place(s.id, s.name, com.innova.drive.core.model.PlaceCategory.FUEL, s.location, s.distanceMeters, s.address, null, null, null) },
                TestData.provenance,
            ),
        ),
    )

    @Test fun nav_alternatives() = nav(
        "nav_3_alternatives",
        com.innova.drive.ui.phone.navigation.NavUiState(
            here = com.innova.drive.ui.phone.fakes.NavTestData.origin, keyConfigured = true,
            phase = com.innova.drive.ui.phone.navigation.NavPhase.Preview(
                navDest, com.innova.drive.ui.phone.fakes.NavTestData.plan, 0,
                com.innova.drive.ui.phone.navigation.RouteExtras(fuelCost = java.math.BigDecimal("118")),
            ),
        ),
    )

    @Test fun nav_incidents() = nav(
        "nav_4_traffic",
        com.innova.drive.ui.phone.navigation.NavUiState(
            here = com.innova.drive.ui.phone.fakes.NavTestData.origin, keyConfigured = true,
            phase = com.innova.drive.ui.phone.navigation.NavPhase.Preview(
                navDest, com.innova.drive.ui.phone.fakes.NavTestData.plan, 0,
                com.innova.drive.ui.phone.navigation.RouteExtras(
                    fuelCost = java.math.BigDecimal("118"), fuelType = FuelType.GASOLINE,
                    stationsAlongRoute = UiState.Ready(TestData.stations, TestData.provenance),
                ),
            ),
        ),
    )

    @Test fun nav_active() {
        val r = com.innova.drive.ui.phone.fakes.NavTestData.main
        val here = com.innova.drive.core.model.GeoPoint(41.0080, 29.0075)
        val p = com.innova.drive.core.navigation.NavigationEngine.progress(r, here, 0, TestData.now.toEpochMilli())
        nav(
            "nav_5_active",
            com.innova.drive.ui.phone.navigation.NavUiState(
                here = here, keyConfigured = true,
                phase = com.innova.drive.ui.phone.navigation.NavPhase.Active(navDest, r, p, rerouting = false),
            ),
        )
    }

    @Test fun nav_error() = nav(
        "nav_6_error",
        com.innova.drive.ui.phone.navigation.NavUiState(
            here = com.innova.drive.ui.phone.fakes.NavTestData.origin, keyConfigured = true,
            phase = com.innova.drive.ui.phone.navigation.NavPhase.Failed(navDest, com.innova.drive.core.model.AppError.NoNetwork),
        ),
    )

    @Test fun nav_missing_key() = nav("nav_7_missing_key", com.innova.drive.ui.phone.navigation.NavUiState(keyConfigured = false))

    @Test fun nav_address_search() = nav(
        "nav_8_address_search",
        com.innova.drive.ui.phone.navigation.NavUiState(
            here = com.innova.drive.ui.phone.fakes.NavTestData.origin, keyConfigured = true, query = "örnek cad",
            results = UiState.Ready(
                listOf(
                    com.innova.drive.core.model.SearchResult("a", "Örnek Caddesi", "Kadıköy, İstanbul", com.innova.drive.ui.phone.fakes.NavTestData.destination, 2_400.0, false),
                    com.innova.drive.core.model.SearchResult("b", "Test Çarşısı", "Örnek Caddesi 4, Kadıköy", com.innova.drive.ui.phone.fakes.NavTestData.destination, 2_600.0, true),
                ),
                TestData.provenance,
            ),
        ),
    )

    @Test fun trip_history() {
        val vm = TripViewModel(FakeTripRepository(), FakeSettingsRepository())
        rule.setContent { PhoneTestTheme { TripRoute(viewModel = vm) } }
        rule.onNodeWithText("Geçmiş").performClick()
        capture("trip_history")
    }
}

/** Test-only TV content: fake channels and a stand-in player (no ExoPlayer in Robolectric renders). */
internal object TvShots {
    val channels = listOf(
        TvChannel("1", "Örnek Haber", "", null, ChannelGroup.NEWS, "Haber", null, 1, isFavorite = true),
        TvChannel("2", "Test Spor", "", null, ChannelGroup.SPORTS, "Spor", null, 1, isFavorite = false),
        TvChannel("3", "Örnek Belgesel", "", null, ChannelGroup.DOCUMENTARY, "Belgesel", null, 1, isFavorite = false),
        TvChannel("4", "Test Müzik TV", "", null, ChannelGroup.MUSIC, "Müzik", null, 1, isFavorite = false),
        TvChannel("5", "Örnek Çocuk", "", null, ChannelGroup.KIDS, "Çocuk", null, 1, isFavorite = false),
        TvChannel("6", "Test Genel", "", null, ChannelGroup.GENERAL, "Genel", null, 1, isFavorite = false),
    )
    val nowNext = EpgProgram("2", "Örnek Maç Özeti", TestData.now.minusSeconds(1200), TestData.now.plusSeconds(1800), null) to
        EpgProgram("2", "Test Spor Gündemi", TestData.now.plusSeconds(1800), TestData.now.plusSeconds(5400), null)
    val noActions = TvActions({}, {}, {}, {}, {})
    val fakePlayer: TvPlayerSlot = { _, fullscreen, toggle, modifier ->
        Box(modifier.background(VideoCanvas).testTag("fake_player")) {
            VideoControlsOverlay(playing = false, onPlayPause = {}, live = true, fullscreen = fullscreen, onToggleFullscreen = toggle)
        }
    }
}
