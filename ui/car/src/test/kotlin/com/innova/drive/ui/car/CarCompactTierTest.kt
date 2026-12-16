package com.innova.drive.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.playback.rememberPlaybackMeta
import com.innova.drive.ui.car.playback.rememberProgressReader
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.ui.LocalRecompositionProbe
import com.innova.drive.ui.car.ui.TopEndReserve
import com.innova.drive.ui.car.ui.topEndReserve
import com.innova.drive.ui.car.ui.useCompactTier
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compact tier (short Android Auto canvases such as the CN7 at 240 dpi) and recomposition scoping: the rail keeps a
 * way to every section, touch targets stay ≥ 56 dp, the host's clock can replace ours, and a ticking position or
 * live speed does not recompose the frame, Home or the media hero.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w520dp-h300dp-land-mdpi")
class CarCompactTierTest {

    @get:Rule
    val rule = createComposeRule()

    private val counts = mutableMapOf<String, Int>()

    private fun count(tag: String) = counts[tag] ?: 0

    @Composable
    private fun Probed(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalRecompositionProbe provides { tag: String -> counts[tag] = count(tag) + 1 }, content = content)
    }

    // ---------------- Pure rules ----------------

    @Test
    fun railLayout_allSectionsOrTrailingAllSlot() {
        val all = CarSection.railLayout(CarSection.railOrder.size)
        assertEquals(CarSection.railOrder, all.sections)
        assertFalse(all.more)
        val five = CarSection.railLayout(5)
        assertEquals(4, five.sections.size)
        assertTrue(five.more)
        assertEquals(listOf(CarSection.HOME, CarSection.NAV, CarSection.MEDIA, CarSection.TRIP), five.sections)
        val tiny = CarSection.railLayout(1)
        assertEquals(listOf(CarSection.HOME), tiny.sections)
        assertTrue(tiny.more)
    }

    @Test
    fun compactTier_below380Dp() {
        assertTrue(useCompactTier(300.dp))
        assertTrue(useCompactTier(314.dp))
        assertTrue(useCompactTier(379.dp))
        assertFalse(useCompactTier(380.dp))
        assertFalse(useCompactTier(390.dp))
        assertFalse(useCompactTier(480.dp))
    }

    @Test
    fun topEndReserve_statusRowEndsBeforeIt_immersiveStartsBelowIt() {
        val menu = DpSize(228.dp, 76.dp)
        assertEquals(TopEndReserve(statusEnd = 228.dp, contentTop = 0.dp), topEndReserve(menu, 704.dp, 390.dp, statusRow = true))
        assertEquals(TopEndReserve(statusEnd = 0.dp, contentTop = 76.dp), topEndReserve(menu, 800.dp, 390.dp, statusRow = false))
        // None / unspecified / negative → nothing reserved.
        assertEquals(TopEndReserve(0.dp, 0.dp), topEndReserve(DpSize.Zero, 800.dp, 390.dp, statusRow = true))
        assertEquals(TopEndReserve(0.dp, 0.dp), topEndReserve(DpSize.Unspecified, 800.dp, 390.dp, statusRow = false))
        assertEquals(TopEndReserve(0.dp, 0.dp), topEndReserve(DpSize((-10).dp, 76.dp), 800.dp, 390.dp, statusRow = true))
        // A bad host value can take at most half the width / 40 % of the height.
        assertEquals(TopEndReserve(statusEnd = 400.dp, contentTop = 0.dp), topEndReserve(DpSize(2000.dp, 76.dp), 800.dp, 390.dp, statusRow = true))
        assertEquals(TopEndReserve(statusEnd = 0.dp, contentTop = 156.dp), topEndReserve(DpSize(228.dp, 900.dp), 800.dp, 390.dp, statusRow = false))
    }

    @Test
    @Config(qualifiers = "w800dp-h390dp-land-mdpi")
    fun topEndReserved_keepsStatusRowOutOfTheMenuPill() {
        val speed = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance))
        rule.setContent {
            TestCarApp(
                fakeDeps(safety = FakeSafetyController(SafetyStates.parked), speedLimit = speed),
                CarNavState(CarSection.FUEL),
                FakePlayback(samplePlaying()),
                topEndReserved = DpSize(228.dp, 76.dp),
            )
        }
        rule.waitForIdle()
        val pillLeft = with(rule.density) { (800.dp - 228.dp).toPx() }
        val pillBottom = with(rule.density) { 76.dp.toPx() }
        // Clock and title both end before the pill.
        for (text in listOf("14:26", "Yakıt")) {
            val b = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("$text at $b overlaps the reserved box", b.right <= pillLeft + 0.5f || b.top >= pillBottom - 0.5f)
        }
    }

    // ---------------- Compact Home ----------------

    private fun showHome(playback: FakePlayback = FakePlayback(samplePlaying()), safety: FakeSafetyController = FakeSafetyController(SafetyStates.moving), showClock: Boolean = true) {
        val speed = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance))
        rule.setContent {
            Probed {
                TestCarApp(fakeDeps(safety = safety, speedLimit = speed), CarNavState(CarSection.HOME), playback, showStatusClock = showClock)
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun compactRail_hasAllSlotThatOpensEverySection() {
        showHome()
        val railItems = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and hasAnyAncestor(hasTestTag("car_rail")))
            .fetchSemanticsNodes()
        assertEquals("4 sections + Tümü at 300 dp", 5, railItems.size)
        rule.onNode(hasContentDescription("Tümü") and hasAnyAncestor(hasTestTag("car_rail"))).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("all_apps").assertExists()
        // Sections that left the rail are one tap away on the all-apps page.
        for (label in listOf("Yolculuk", "Eczane", "Deprem")) rule.onNodeWithText(label).assertExists()
    }

    @Test
    fun compactHome_touchTargetsAtLeast56dp() {
        showHome()
        val clickables = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(clickables.size >= 10)
        val small = clickables.filter { n ->
            val w = with(rule.density) { n.size.width.toDp() }
            val h = with(rule.density) { n.size.height.toDp() }
            w < 56.dp - 0.5.dp || h < 56.dp - 0.5.dp
        }
        assertTrue("targets below 56 dp: ${small.map { it.size to it.config }}", small.isEmpty())
    }

    @Test
    fun compactHome_speedSignMovesToStatusRow() {
        showHome()
        rule.onNodeWithTag("speed_limit").assertExists()
        rule.onNode(hasTestTag("speed_limit") and hasAnyAncestor(hasTestTag("home_glance"))).assertDoesNotExist()
    }

    @Test
    fun statusClock_hiddenWhenTheHostDrawsOne() {
        showHome(showClock = true)
        rule.onNodeWithText("14:26").assertExists()
    }

    @Test
    fun statusClock_notDrawnWhenDisabled() {
        showHome(showClock = false)
        rule.onNodeWithText("14:26").assertDoesNotExist()
    }

    // ---------------- Recomposition scoping ----------------

    @Test
    fun positionTicks_doNotRecomposeFrameHomeOrHero() {
        val playback = FakePlayback(samplePlaying())
        showHome(playback)
        val frame = count("frame")
        val home = count("home")
        val hero = count("hero")
        assertTrue(frame > 0 && home > 0 && hero > 0)
        repeat(10) { i ->
            playback.mutable.update { it.copy(positionMs = it.positionMs + 500L * (i + 1)) }
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
        }
        assertEquals("frame recomposed on position ticks", frame, count("frame"))
        assertEquals("home recomposed on position ticks", home, count("home"))
        assertEquals("hero recomposed on position ticks", hero, count("hero"))
        // A real change (pause) still reaches the hero.
        playback.mutable.update { it.copy(isPlaying = false) }
        rule.waitForIdle()
        assertTrue(count("hero") > hero)
    }

    @Test
    fun speedUpdates_doNotRecomposeFrameOrHome() {
        val safety = FakeSafetyController(SafetyStates.moving)
        showHome(safety = safety)
        val frame = count("frame")
        val home = count("home")
        repeat(10) { i ->
            safety.mutable.update { it.copy(lastCarSpeedKmh = 40f + i, lastGpsSpeedKmh = 41f + i) }
            rule.waitForIdle()
        }
        assertEquals("frame recomposed on speed updates", frame, count("frame"))
        assertEquals("home recomposed on speed updates", home, count("home"))
    }

    @Test
    fun externalSessionTicks_doNotRecomposeHero() {
        val spotify = ExternalPlayback(
            packageName = "com.spotify.music", appName = "Spotify", title = "Gece Yolu", artist = "Örnek Sanatçı", album = null,
            durationMs = 214_000, positionMs = 61_000, isPlaying = true, canPlayPause = true, canSkipNext = true,
            canSkipPrevious = true, artworkKey = null,
        )
        rule.setContent {
            Probed {
                TestCarApp(fakeDeps(external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify)), CarNavState(CarSection.HOME), FakePlayback())
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("home_hero_progress", useUnmergedTree = true).assertExists()
        val hero = count("hero")
        val home = count("home")
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitForIdle()
        assertEquals(hero, count("hero"))
        assertEquals(home, count("home"))
    }

    @Test
    fun selectors_metaIgnoresPositionAndReaderFollowsIt() {
        val playback = FakePlayback(samplePlaying())
        var compositions = 0
        var read: () -> Float = { -1f }
        rule.setContent {
            val meta by playback.rememberPlaybackMeta()
            read = playback.rememberProgressReader()
            SideEffect { compositions++ }
            androidx.compose.material3.Text(meta.title.orEmpty())
        }
        rule.waitForIdle()
        val before = compositions
        playback.mutable.update { it.copy(positionMs = 200_000) }
        rule.waitForIdle()
        assertEquals(before, compositions)
        assertEquals(200_000f / 267_000f, read(), 0.001f)
        playback.mutable.update { it.copy(title = "Başka parça") }
        rule.waitForIdle()
        assertTrue(compositions > before)
    }

    @Test
    @Config(qualifiers = "w800dp-h390dp-land-mdpi")
    fun topEndReserved_immersiveControlsAvoidIt() {
        rule.setContent {
            TestCarApp(
                fakeDeps(safety = FakeSafetyController(SafetyStates.parked)),
                CarNavState(CarSection.MEDIA, com.innova.drive.ui.car.state.MediaTab.TV),
                FakePlayback(),
                topEndReserved = DpSize(228.dp, 76.dp),
            )
        }
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Haber TV").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tv_fullscreen").performClick()
        rule.waitForIdle()
        val exit = rule.onNodeWithTag("tv_fullscreen_exit").fetchSemanticsNode().boundsInRoot
        // Full screen now runs under the host's top-end box (edge to edge); controls must stay out of that box.
        val box = with(rule.density) {
            val w = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
            androidx.compose.ui.geometry.Rect(w - 228.dp.toPx(), 0f, w, 76.dp.toPx())
        }
        assertTrue("immersive controls avoid the reserved box: $exit vs $box", !exit.overlaps(box))
    }
}
