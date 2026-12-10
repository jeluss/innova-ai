package com.innova.drive.ui.car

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
 * 1280×720, 1920×720 and ~700×480 dp (CN7 8" Android Auto surface minus Android Auto's own rail).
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
    ) {
        val speed = if (sign) FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance)) else FakeSpeedLimitRepository()
        val safety = FakeSafetyController(if (parked) SafetyStates.parked else SafetyStates.moving)
        rule.setContent {
            TestCarApp(
                fakeDeps(safety = safety, speedLimit = speed, external = external, favorites = favorites),
                nav,
                if (playing) FakePlayback(samplePlaying()) else FakePlayback(),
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

    private fun tvFullscreen(name: String) {
        show(CarNavState(CarSection.MEDIA, MediaTab.TV), parked = true, playing = false)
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
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun trafficNoPlaces_800x480() = trafficNoPlaces("traffic_no_places_800x480")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun trafficNoPlaces_cn7700x480() = trafficNoPlaces("traffic_no_places_cn7_700x480")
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
}
