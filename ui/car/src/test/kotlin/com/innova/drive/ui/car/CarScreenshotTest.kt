package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.ui.car.fakes.FakePlayback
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

    private fun home(name: String) {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), FakePlayback(samplePlaying())) }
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
}
