package com.innova.drive.ui.car

import com.innova.drive.ui.car.fakes.FakeWeatherRepository
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.fakes.FakeSettingsRepository
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.AccentColor
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.FakeFavorites
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the car screens at the target canvases and writes PNGs to `ui/car/build/screenshots/` for visual review
 * (copied to `docs/screenshots/car/`). Test fakes only. Canvases: 914×411 dp (S21 Ultra car preview), 800×480,
 * 1280×720, 1920×720, ~700×480 dp (CN7 8" Android Auto surface minus Android Auto's own rail) and the short
 * compact-tier canvases 520×300, 600×340 and 640×400 dp (CN7 at 240 dpi minus the Coolwalk dock).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarScreenshotTest {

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
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun show(
        nav: CarNavState,
        parked: Boolean = false,
        playing: Boolean = true,
        sign: Boolean = false,
        external: FakeExternalMedia = FakeExternalMedia(),
        favorites: FakeFavorites = FakeFavorites(),
        reserved: Boolean = false,
        settings: AppSettings = AppSettings(),
        weather: WeatherReport = TestData.weather,
    ) {
        val speed = if (sign) FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance)) else FakeSpeedLimitRepository()
        val safety = FakeSafetyController(if (parked) SafetyStates.parked else SafetyStates.moving)
        rule.setContent {
            TestCarApp(
                fakeDeps(settings = FakeSettingsRepository(settings), weather = FakeWeatherRepository(DataResult.Success(weather, TestData.provenance)), safety = safety, speedLimit = speed, external = external, favorites = favorites),
                nav,
                if (playing) FakePlayback(samplePlaying()) else FakePlayback(),
                showStatusClock = !reserved,
                topEndReserved = if (reserved) MenuPill else androidx.compose.ui.unit.DpSize.Zero,
            )
        }
    }

    /** Our player idle, Spotify playing on the phone (system media session). */
    private fun homeSpotify(name: String) {
        val spotify = ExternalPlayback(
            packageName = "com.spotify.music", appName = "Spotify", title = "Gece Yolu (Akustik)", artist = "Örnek Sanatçı",
            album = "Örnek Albüm", durationMs = 214_000, positionMs = 61_000, isPlaying = true, canPlayPause = true,
            canSkipNext = true, canSkipPrevious = true, artworkKey = null,
        )
        show(CarNavState(CarSection.HOME), playing = false, sign = true, external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify))
        capture(name)
    }

    private fun traffic(name: String) {
        val places = FakeFavorites(
            listOf(
                FavoriteLocation(1, FavoriteKind.HOME, "Ev", TestData.here, null),
                FavoriteLocation(2, FavoriteKind.WORK, "İş", TestData.here, null),
            ),
        )
        show(CarNavState(CarSection.TRAFFIC), favorites = places)
        capture(name)
    }

    private fun trafficNoPlaces(name: String) {
        show(CarNavState(CarSection.TRAFFIC), playing = false)
        capture(name)
    }

    private fun home(name: String) {
        show(CarNavState(CarSection.HOME), sign = true)
        capture(name)
    }

    private fun homeIdle(name: String) {
        show(CarNavState(CarSection.HOME), playing = false)
        capture(name)
    }

    private fun allApps(name: String) {
        show(CarNavState(CarSection.HOME).apply { allAppsOpen = true })
        capture(name)
    }

    private fun nowPlaying(name: String) {
        show(CarNavState(CarSection.MEDIA, MediaTab.RADIO).apply { openNowPlaying() })
        capture(name)
    }

    private fun mediaHub(name: String) {
        show(CarNavState(CarSection.MEDIA, MediaTab.RADIO))
        capture(name)
    }

    private fun tvParked(name: String) {
        show(CarNavState(CarSection.MEDIA, MediaTab.TV), parked = true, playing = false)
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Haber TV").performClick()
        capture(name)
    }

    /** Android Auto draws the clock and its "Menü" pill (≈ 228×76 dp on the CN7) over the top-end corner. */
    private val MenuPill = androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(228f), androidx.compose.ui.unit.Dp(76f))

    private fun homeMenuPill(name: String) {
        show(CarNavState(CarSection.HOME), sign = true, reserved = true)
        capture(name)
    }

    private fun fuelMenuPill(name: String) {
        show(CarNavState(CarSection.FUEL), parked = true, reserved = true)
        capture(name)
    }

    private fun tvFullscreen(name: String, reserved: Boolean = false) {
        show(CarNavState(CarSection.MEDIA, MediaTab.TV), parked = true, playing = false, reserved = reserved)
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Haber TV").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tv_fullscreen").performClick()
        capture(name)
    }

    private fun youtubeKiosk(name: String) {
        show(CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE).apply { openYouTube(videoAllowed = true) }, parked = true, playing = false)
        capture(name)
    }

    private fun browser(name: String, fullscreen: Boolean = false) {
        show(CarNavState(CarSection.MEDIA, MediaTab.BROWSER), parked = true, playing = false)
        rule.waitForIdle()
        if (fullscreen) {
            rule.onNodeWithTag("browser_fullscreen").performClick()
            rule.waitForIdle()
        }
        capture(name)
    }

    private fun tvLockedSmall(name: String) {
        show(CarNavState(CarSection.MEDIA, MediaTab.TV))
        capture(name)
    }

    private fun fuel(name: String) {
        show(CarNavState(CarSection.FUEL))
        capture(name)
    }

    private fun weather(name: String) {
        show(CarNavState(CarSection.WEATHER))
        capture(name)
    }

    private fun pharmacy(name: String) {
        show(CarNavState(CarSection.PHARMACY))
        capture(name)
    }

    private fun earthquakes(name: String) {
        show(CarNavState(CarSection.EARTHQUAKE))
        capture(name)
    }

    private fun settings(name: String) {
        show(CarNavState(CarSection.SETTINGS))
        capture(name)
    }

    /** Same home / settings screens with a user accent colour (Ayarlar → Vurgu rengi). */
    private fun accent(name: String, section: CarSection, accent: AccentColor) {
        show(CarNavState(section), sign = section == CarSection.HOME, settings = AppSettings(accentColor = accent))
        capture(name)
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeAccentPurple_1280x720() = accent("home_accent_purple_1280x720", CarSection.HOME, AccentColor.PURPLE)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeAccentBlue_1280x720() = accent("home_accent_blue_1280x720", CarSection.HOME, AccentColor.BLUE)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeAccentRed_1280x720() = accent("home_accent_red_1280x720", CarSection.HOME, AccentColor.RED)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeAccentYellow_1280x720() = accent("home_accent_yellow_1280x720", CarSection.HOME, AccentColor.YELLOW)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeAccentGreen_1280x720() = accent("home_accent_green_1280x720", CarSection.HOME, AccentColor.GREEN)
    /** Home header sky per weather (v5.3): golden hour, clear day, rain, clear night. */
    private fun sky(name: String, condition: WeatherCondition, isDay: Boolean = true, sunset: java.time.LocalTime = TestData.weather.sunset!!, accent: AccentColor = AccentColor.BLUE) {
        val w = TestData.weather.copy(current = TestData.weather.current.copy(condition = condition, isDay = isDay), sunset = sunset)
        show(CarNavState(CarSection.HOME), sign = true, settings = AppSettings(accentColor = accent), weather = w)
        capture(name)
    }
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeSunset_1280x720() = sky("home_sky_sunset_1280x720", WeatherCondition.PARTLY_CLOUDY, sunset = java.time.LocalTime.of(14, 50), accent = AccentColor.AMBER)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeClearDay_1280x720() = sky("home_sky_clear_1280x720", WeatherCondition.CLEAR)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeRain_1280x720() = sky("home_sky_rain_1280x720", WeatherCondition.RAIN)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeNight_1280x720() = sky("home_sky_night_1280x720", WeatherCondition.CLEAR, isDay = false, accent = AccentColor.PURPLE)
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun homeSunset_800x480() = sky("home_sky_sunset_800x480", WeatherCondition.PARTLY_CLOUDY, sunset = java.time.LocalTime.of(14, 50), accent = AccentColor.AMBER)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeAccentAmber_1280x720() = accent("home_accent_amber_1280x720", CarSection.HOME, AccentColor.AMBER)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun fuelAccentGreen_1280x720() = accent("fuel_accent_green_1280x720", CarSection.FUEL, AccentColor.GREEN)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun mediaAccentRed_1280x720() = accent("media_accent_red_1280x720", CarSection.MEDIA, AccentColor.RED)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun settingsAccentPurple_1280x720() = accent("settings_accent_purple_1280x720", CarSection.SETTINGS, AccentColor.PURPLE)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun settingsAccentBlue_1280x720() = accent("settings_accent_blue_1280x720", CarSection.SETTINGS, AccentColor.BLUE)
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun settingsAccentPurple_800x390() = accent("settings_accent_purple_800x390", CarSection.SETTINGS, AccentColor.PURPLE)

    private fun section(name: String, section: CarSection) {
        show(CarNavState(section))
        capture(name)
    }

    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun trip_800x390() = section("trip_800x390", CarSection.TRIP)
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun places_800x390() = section("places_800x390", CarSection.PLACES)
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun settings_800x390() = section("settings_800x390", CarSection.SETTINGS)
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun pharmacy_800x390() = section("pharmacy_800x390", CarSection.PHARMACY)
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun earthquakes_800x390() = section("earthquakes_800x390", CarSection.EARTHQUAKE)
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeDay_800x390() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), FakePlayback(samplePlaying()), carDarkMode = false) }
        capture("home_day_800x390")
    }

    @Test fun homeDay_800x480() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), FakePlayback(samplePlaying()), carDarkMode = false) }
        capture("home_day_800x480")
    }

    @Test fun tvLocked_800x480() {
        show(CarNavState(CarSection.MEDIA, MediaTab.TV))
        capture("tv_locked_800x480")
    }

    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun home_914x411() = home("home_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun home_800x480() = home("home_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun home_1280x720() = home("home_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun home_1920x720() = home("home_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun home_cn7700x480() = home("home_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun homeSpotify_914x411() = homeSpotify("home_spotify_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun homeSpotify_800x480() = homeSpotify("home_spotify_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeSpotify_1280x720() = homeSpotify("home_spotify_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun homeSpotify_1920x720() = homeSpotify("home_spotify_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun homeSpotify_cn7700x480() = homeSpotify("home_spotify_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun traffic_914x411() = traffic("traffic_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun traffic_800x480() = traffic("traffic_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun traffic_1280x720() = traffic("traffic_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun traffic_1920x720() = traffic("traffic_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun traffic_cn7700x480() = traffic("traffic_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun homeIdle_914x411() = homeIdle("home_idle_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun homeIdle_800x480() = homeIdle("home_idle_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeIdle_1280x720() = homeIdle("home_idle_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun homeIdle_1920x720() = homeIdle("home_idle_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun homeIdle_cn7700x480() = homeIdle("home_idle_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun allApps_914x411() = allApps("all_apps_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun allApps_800x480() = allApps("all_apps_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun allApps_1280x720() = allApps("all_apps_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun allApps_1920x720() = allApps("all_apps_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun allApps_cn7700x480() = allApps("all_apps_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun nowPlaying_914x411() = nowPlaying("now_playing_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun nowPlaying_800x480() = nowPlaying("now_playing_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun nowPlaying_1280x720() = nowPlaying("now_playing_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun nowPlaying_1920x720() = nowPlaying("now_playing_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun nowPlaying_cn7700x480() = nowPlaying("now_playing_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun mediaHub_914x411() = mediaHub("media_hub_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun mediaHub_800x480() = mediaHub("media_hub_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun mediaHub_1280x720() = mediaHub("media_hub_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun mediaHub_1920x720() = mediaHub("media_hub_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun mediaHub_cn7700x480() = mediaHub("media_hub_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun tvParked_914x411() = tvParked("tv_parked_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun tvParked_800x480() = tvParked("tv_parked_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun tvParked_1280x720() = tvParked("tv_parked_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun tvParked_1920x720() = tvParked("tv_parked_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun tvParked_cn7700x480() = tvParked("tv_parked_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun tvFullscreen_914x411() = tvFullscreen("tv_fullscreen_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun tvFullscreen_800x480() = tvFullscreen("tv_fullscreen_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun tvFullscreen_1280x720() = tvFullscreen("tv_fullscreen_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun tvFullscreen_1920x720() = tvFullscreen("tv_fullscreen_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun tvFullscreen_cn7700x480() = tvFullscreen("tv_fullscreen_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun youtubeKiosk_914x411() = youtubeKiosk("youtube_kiosk_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun youtubeKiosk_800x480() = youtubeKiosk("youtube_kiosk_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun youtubeKiosk_1280x720() = youtubeKiosk("youtube_kiosk_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun youtubeKiosk_1920x720() = youtubeKiosk("youtube_kiosk_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun youtubeKiosk_cn7700x480() = youtubeKiosk("youtube_kiosk_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun fuel_914x411() = fuel("fuel_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun fuel_800x480() = fuel("fuel_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun fuel_1280x720() = fuel("fuel_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun fuel_1920x720() = fuel("fuel_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun fuel_cn7700x480() = fuel("fuel_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun weather_914x411() = weather("weather_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun weather_800x480() = weather("weather_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun weather_1280x720() = weather("weather_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun weather_1920x720() = weather("weather_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun weather_cn7700x480() = weather("weather_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun pharmacy_914x411() = pharmacy("pharmacy_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun pharmacy_800x480() = pharmacy("pharmacy_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun pharmacy_1280x720() = pharmacy("pharmacy_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun pharmacy_1920x720() = pharmacy("pharmacy_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun pharmacy_cn7700x480() = pharmacy("pharmacy_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun earthquakes_914x411() = earthquakes("earthquakes_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun earthquakes_800x480() = earthquakes("earthquakes_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun earthquakes_1280x720() = earthquakes("earthquakes_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun earthquakes_1920x720() = earthquakes("earthquakes_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun earthquakes_cn7700x480() = earthquakes("earthquakes_cn7_700x480")
    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun settings_914x411() = settings("settings_914x411")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun settings_800x480() = settings("settings_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun settings_1280x720() = settings("settings_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun settings_1920x720() = settings("settings_1920x720")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun settings_cn7700x480() = settings("settings_cn7_700x480")

    // Short Android Auto canvases (CN7 at 240 dpi ≈ 533×320 dp minus the host's chrome): compact tier, no scrolling Home.
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun home_520x300() = home("home_520x300")
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun home_600x340() = home("home_600x340")
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun home_640x400() = home("home_640x400")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun homeIdle_520x300() = homeIdle("home_idle_520x300")
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun homeIdle_600x340() = homeIdle("home_idle_600x340")
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun homeIdle_640x400() = homeIdle("home_idle_640x400")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun homeSpotify_520x300() = homeSpotify("home_spotify_520x300")
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun homeSpotify_600x340() = homeSpotify("home_spotify_600x340")
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun homeSpotify_640x400() = homeSpotify("home_spotify_640x400")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun nowPlaying_520x300() = nowPlaying("now_playing_520x300")
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun nowPlaying_600x340() = nowPlaying("now_playing_600x340")
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun nowPlaying_640x400() = nowPlaying("now_playing_640x400")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun fuel_520x300() = fuel("fuel_520x300")
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun fuel_600x340() = fuel("fuel_600x340")
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun fuel_640x400() = fuel("fuel_640x400")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun traffic_520x300() = traffic("traffic_520x300")
    @Test @Config(qualifiers = "w600dp-h340dp-land-mdpi") fun traffic_600x340() = traffic("traffic_600x340")
    @Test @Config(qualifiers = "w640dp-h400dp-land-mdpi") fun traffic_640x400() = traffic("traffic_640x400")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun mediaHub_520x300() = mediaHub("media_hub_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun weather_520x300() = weather("weather_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun pharmacy_520x300() = pharmacy("pharmacy_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun earthquakes_520x300() = earthquakes("earthquakes_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun settings_520x300() = settings("settings_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun tvParked_520x300() = tvParked("tv_parked_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun tvLockedSmall_520x300() = tvLockedSmall("tv_locked_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun youtubeKiosk_520x300() = youtubeKiosk("youtube_kiosk_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun allApps_520x300() = allApps("all_apps_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun trafficNoPlaces_520x300() = trafficNoPlaces("traffic_empty_520x300")

    // CN7 at ~160 dpi: ≈ 800×314 dp with the top band reserved, ≈ 800×390 dp when the UI keeps the "Menü" box free.
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun home_800x314() = home("home_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun home_800x390() = home("home_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun homeIdle_800x314() = homeIdle("home_idle_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeIdle_800x390() = homeIdle("home_idle_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun homeSpotify_800x314() = homeSpotify("home_spotify_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeSpotify_800x390() = homeSpotify("home_spotify_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun nowPlaying_800x314() = nowPlaying("now_playing_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun nowPlaying_800x390() = nowPlaying("now_playing_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun fuel_800x314() = fuel("fuel_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun fuel_800x390() = fuel("fuel_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun traffic_800x314() = traffic("traffic_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun traffic_800x390() = traffic("traffic_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun mediaHub_800x314() = mediaHub("media_hub_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun mediaHub_800x390() = mediaHub("media_hub_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun weather_800x314() = weather("weather_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun weather_800x390() = weather("weather_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun tvParked_800x314() = tvParked("tv_parked_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun tvParked_800x390() = tvParked("tv_parked_800x390")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun allApps_800x314() = allApps("all_apps_800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun allApps_800x390() = allApps("all_apps_800x390")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun homeMenuPill_800x390() = homeMenuPill("home_menu_pill_800x390")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun fuelMenuPill_800x390() = fuelMenuPill("fuel_menu_pill_800x390")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun tvFullscreenMenuPill_800x390() = tvFullscreen("tv_fullscreen_menu_pill_800x390", reserved = true)

    // Real-car feedback round (TV full screen, slim browser, kiosk search): media_* at the three reference canvases.
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun mediaTvFullscreen_800x480() = tvFullscreen("media_tv_fullscreen_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun mediaTvFullscreen_1280x720() = tvFullscreen("media_tv_fullscreen_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun mediaTvFullscreen_1920x720() = tvFullscreen("media_tv_fullscreen_1920x720")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun mediaBrowser_800x480() = browser("media_browser_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun mediaBrowser_1280x720() = browser("media_browser_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun mediaBrowser_1920x720() = browser("media_browser_1920x720")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun mediaBrowserFullscreen_800x480() = browser("media_browser_fullscreen_800x480", fullscreen = true)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun mediaBrowserFullscreen_1280x720() = browser("media_browser_fullscreen_1280x720", fullscreen = true)
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun mediaBrowserFullscreen_1920x720() = browser("media_browser_fullscreen_1920x720", fullscreen = true)
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun mediaKioskSearch_800x480() = youtubeKiosk("media_youtube_kiosk_search_800x480")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun mediaKioskSearch_1280x720() = youtubeKiosk("media_youtube_kiosk_search_1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun mediaKioskSearch_1920x720() = youtubeKiosk("media_youtube_kiosk_search_1920x720")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun mediaKioskSearch_520x300() = youtubeKiosk("media_youtube_kiosk_search_520x300")
    @Test @Config(qualifiers = "w520dp-h300dp-land-mdpi") fun mediaBrowser_520x300() = browser("media_browser_520x300")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun mediaTvFullscreenMenuPill_800x390() = tvFullscreen("media_tv_fullscreen_menu_pill_800x390", reserved = true)
}
