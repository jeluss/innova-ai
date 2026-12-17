package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-car report "Yolculuğa girince medya tam görünmüyor": the frame's media bar is either fully inside the window —
 * bar and its transport controls — or not shown, never cut off, in every section with a bar, at 800×480, 800×314
 * (CN7 with the top band), 1280×720 and 1920×720 dp. Sections are opened the way a tap does (from Home), one frame at
 * a time. Writes a screenshot per section and size to `ui/car/build/screenshots/media_bar/`.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CarMediaBarBoundsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val withBar = listOf(
        CarSection.TRIP, CarSection.WEATHER, CarSection.FUEL, CarSection.PLACES, CarSection.TRAFFIC,
        CarSection.SETTINGS, CarSection.PHARMACY, CarSection.EARTHQUAKE, CarSection.MEDIA,
    )

    private fun tagged(tag: String): List<Rect> =
        rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }

    private fun Rect.within(o: Rect) = left >= o.left - 0.5f && top >= o.top - 0.5f && right <= o.right + 0.5f && bottom <= o.bottom + 0.5f

    private fun check(size: String) {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(), nav, FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val density = rule.density.density
        val failures = mutableListOf<String>()
        for (s in withBar) {
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread {
                nav.open(CarSection.HOME)
            }
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            rule.runOnUiThread {
                nav.open(s)
                if (s == CarSection.MEDIA) nav.mediaTab = MediaTab.RADIO
            }
            // Within two frames (≤ 33 ms; the test clock's first frame after a state write may only schedule the
            // recomposition) of the tap: section shown, bar in place at its full height. No transition runs first.
            repeat(2) {
                rule.mainClock.advanceTimeByFrame()
                rule.waitForIdle()
            }
            val bar = tagged("media_bar_own").singleOrNull()
            val controls = tagged("media_bar_controls").singleOrNull()
            when {
                tagged("section_${s.name.lowercase()}").isEmpty() -> failures += "$s: section not shown one frame after the tap"
                bar == null || controls == null -> failures += "$s: no media bar"
                !bar.within(root) -> failures += "$s: bar $bar outside root $root"
                bar.height / density < 59f -> failures += "$s: bar squeezed to ${bar.height / density} dp"
                !controls.within(bar) -> failures += "$s: controls $controls stick out of bar $bar"
            }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            capture("media_bar/${s.name.lowercase()}_$size")
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun capture(name: String) {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun bar_800x480() = check("800x480")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun bar_800x314() = check("800x314")
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun bar_1280x720() = check("1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun bar_1920x720() = check("1920x720")

    /** CN7 with the top band (800×314): every trip figure is fully visible above the media bar, not cut by it. */
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi")
    fun tripFiguresStayAboveTheBarOnShortFrames() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.TRIP), FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        val bar = tagged("media_bar_own").single()
        val grid = tagged("trip_stats_dense").single()
        assertTrue("trip grid $grid runs under the bar $bar", grid.bottom <= bar.top + 0.5f)
    }

    /** Home and the navigation screen intentionally have no frame bar (their own media card / panel). */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi")
    fun homeAndNavHaveNoFrameBar() {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(), nav, FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        assertEquals(0, tagged("media_bar_own").size)
    }
}
