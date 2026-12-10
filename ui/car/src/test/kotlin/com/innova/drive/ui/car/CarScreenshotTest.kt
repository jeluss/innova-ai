package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.DataResult
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.SafetyStates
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
 * Renders key screens at 800x480 (car head unit, AA default) and writes PNGs to
 * `ui/car/build/screenshots/` for visual review. Uses only test fakes.
 */
private const val LARGE = "w1280dp-h720dp-land-mdpi"
private const val MID = "w1024dp-h600dp-land-mdpi"
private const val WIDE = "w1920dp-h720dp-land-mdpi"
private const val SQUARE = "w1440dp-h1080dp-land-mdpi"
private const val DENSE = "w640dp-h360dp-land-xhdpi" // 1280x720 px at 320 dpi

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

    private fun home(name: String, dark: Boolean? = null) {
        val speed = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance))
        rule.setContent {
            TestCarApp(fakeDeps(speedLimit = speed), CarNavState(CarSection.HOME), FakePlayback(samplePlaying()), carDarkMode = dark)
        }
        capture(name)
    }

    private fun section(name: String, section: CarSection) {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(section)) }
        capture(name)
    }

    private fun browserLocked(name: String) {
        val safety = FakeSafetyController(SafetyStates.moving)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.BROWSER)) }
        capture(name)
    }

    private fun youtubeParked(name: String) {
        val safety = FakeSafetyController(SafetyStates.parked)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE)) }
        capture(name)
    }

    private fun nowPlaying(name: String) {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.RADIO).apply { openNowPlaying() }
        rule.setContent { TestCarApp(fakeDeps(), nav, FakePlayback(samplePlaying())) }
        capture(name)
    }

    private fun fuel(name: String) {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.FUEL)) }
        capture(name)
    }

    private fun weather(name: String) {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.WEATHER)) }
        capture(name)
    }

    private fun tvLocked(name: String) {
        val safety = FakeSafetyController(SafetyStates.moving)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.TV)) }
        capture(name)
    }

    @Test fun home_800x480() = home("home")
    @Test fun nowPlaying_800x480() = nowPlaying("now_playing")
    @Test fun fuel_800x480() = fuel("fuel")
    @Test fun weather_800x480() = weather("weather")
    @Test fun tvLocked_800x480() = tvLocked("tv_locked")

    @Test @Config(qualifiers = LARGE) fun home_1280x720() = home("home_1280x720")
    @Test @Config(qualifiers = LARGE) fun nowPlaying_1280x720() = nowPlaying("now_playing_1280x720")
    @Test @Config(qualifiers = LARGE) fun fuel_1280x720() = fuel("fuel_1280x720")
    @Test @Config(qualifiers = LARGE) fun weather_1280x720() = weather("weather_1280x720")
    @Test @Config(qualifiers = LARGE) fun tvLocked_1280x720() = tvLocked("tv_locked_1280x720")

    @Test fun pharmacy_800x480() = section("pharmacy", CarSection.PHARMACY)
    @Test fun earthquakes_800x480() = section("earthquakes", CarSection.EARTHQUAKE)
    @Test fun settings_800x480() = section("settings", CarSection.SETTINGS)
    @Test fun browserLocked_800x480() = browserLocked("browser_locked")
    @Test fun youtube_800x480() = youtubeParked("youtube_parked")
    @Test fun homeDay_800x480() = home("home_day", dark = false)

    @Test @Config(qualifiers = LARGE) fun pharmacy_1280x720() = section("pharmacy_1280x720", CarSection.PHARMACY)
    @Test @Config(qualifiers = LARGE) fun earthquakes_1280x720() = section("earthquakes_1280x720", CarSection.EARTHQUAKE)

    @Test @Config(qualifiers = MID) fun home_1024x600() = home("home_1024x600")
    @Test @Config(qualifiers = MID) fun places_1024x600() = section("places_1024x600", CarSection.PLACES)

    @Test @Config(qualifiers = WIDE) fun home_1920x720() = home("home_1920x720")
    @Test @Config(qualifiers = WIDE) fun nowPlaying_1920x720() = nowPlaying("now_playing_1920x720")
    @Test @Config(qualifiers = WIDE) fun earthquakes_1920x720() = section("earthquakes_1920x720", CarSection.EARTHQUAKE)

    @Test @Config(qualifiers = SQUARE) fun home_1440x1080() = home("home_1440x1080")
    @Test @Config(qualifiers = SQUARE) fun fuel_1440x1080() = fuel("fuel_1440x1080")

    @Test @Config(qualifiers = DENSE) fun home_1280x720_xhdpi() = home("home_640x360dp_xhdpi")
    @Test @Config(qualifiers = DENSE) fun nowPlaying_1280x720_xhdpi() = nowPlaying("now_playing_640x360dp_xhdpi")
}
