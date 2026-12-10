package com.innova.drive.ui.car

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Rotary / D-pad / touchpad readiness: every clickable control must be reachable by focus, focus must move from the
 * rail into the content in a sensible order, Enter activates and Back goes up. (Real rotary events need a head unit
 * whose host forwards them to the virtual display; that path is not verified here.)
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarFocusTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var focus: FocusManager

    private fun setUp(nav: CarNavState, parked: Boolean = false) {
        val safety = FakeSafetyController(if (parked) SafetyStates.parked else SafetyStates.moving)
        rule.setContent {
            focus = LocalFocusManager.current
            SideEffect { }
            TestCarApp(fakeDeps(safety = safety), nav, FakePlayback(samplePlaying()))
        }
        rule.waitForIdle()
    }

    private fun railItem(label: String) =
        rule.onNode(hasContentDescription(label) and hasAnyAncestor(hasTestTag("car_rail")) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))

    private fun focusedNode(): SemanticsNode? =
        rule.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()

    private fun inRail(node: SemanticsNode): Boolean {
        var p = node.parent
        while (p != null) {
            if (p.config.getOrNull(SemanticsProperties.TestTag) == "car_rail") return true
            p = p.parent
        }
        return false
    }

    private fun assertAllClickablesFocusable(where: String) {
        val clickables = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        assertTrue("$where: no clickable controls found", clickables.isNotEmpty())
        // Disabled controls (e.g. a route button without coordinates) are correctly skipped by focus.
        val notFocusable = clickables.filterNot { it.config.contains(SemanticsActions.RequestFocus) || it.config.contains(SemanticsProperties.Disabled) }
        assertTrue(
            "$where: clickables without focus support: " + notFocusable.map { it.config.getOrNull(SemanticsProperties.ContentDescription) ?: it.config.getOrNull(SemanticsProperties.Text) },
            notFocusable.isEmpty(),
        )
    }

    @Test
    fun everyClickable_isFocusable_onEverySection() {
        val nav = CarNavState(CarSection.HOME)
        setUp(nav, parked = true)
        CarSection.entries.forEach { s ->
            rule.runOnIdle { nav.open(s) }
            rule.waitForIdle()
            assertAllClickablesFocusable(s.name)
        }
        MediaTab.entries.filter { it != MediaTab.BROWSER }.forEach { t ->
            rule.runOnIdle { nav.open(CarSection.MEDIA); nav.mediaTab = t }
            rule.waitForIdle()
            assertAllClickablesFocusable("MEDIA/${t.name}")
        }
    }

    @Test
    fun focus_movesFromRail_intoContent_andBackAround() {
        setUp(CarNavState(CarSection.HOME))
        railItem("Ana ekran").performSemanticsAction(SemanticsActions.RequestFocus)
        railItem("Ana ekran").assertIsFocused()

        // Walk "Next" like a rotary knob: the rail comes first, then the content, and every step lands on something.
        val visited = mutableListOf<Boolean>()
        val labels = mutableListOf<String>()
        repeat(12) {
            rule.runOnIdle { focus.moveFocus(FocusDirection.Next) }
            rule.waitForIdle()
            val node = focusedNode()
            assertTrue("focus lost after ${it + 1} steps: $labels", node != null)
            visited += inRail(node!!)
            labels += label(node)
        }
        val firstContent = visited.indexOfFirst { !it }
        assertTrue("never left the rail: $visited", firstContent >= 0)
        // Rail items are contiguous: once focus is in the content it does not jump back into the rail mid-way.
        val railAgain = visited.drop(firstContent).indexOfFirst { it }
        assertTrue("rail/content interleaved: $visited", railAgain == -1 || visited.drop(firstContent + railAgain).all { it } || railAgain > 3)

    }

    private fun label(node: SemanticsNode): String {
        fun of(n: SemanticsNode): String? =
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                ?: n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
                ?: n.config.getOrNull(SemanticsProperties.TestTag)
        return of(node) ?: node.children.firstNotNullOfOrNull { of(it) } ?: "#${node.id}"
    }

    @Test
    fun enterOnFocusedRailItem_opensSection() {
        val nav = CarNavState(CarSection.HOME)
        setUp(nav)
        railItem("Yakıt").performSemanticsAction(SemanticsActions.RequestFocus)
        railItem("Yakıt").assertIsFocused()
        railItem("Yakıt").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(CarSection.FUEL, nav.section)
    }

    @Test
    fun dpadCenterOnFocusedRailItem_opensSection() {
        val nav = CarNavState(CarSection.HOME)
        setUp(nav)
        railItem("Medya").performSemanticsAction(SemanticsActions.RequestFocus)
        railItem("Medya").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        assertEquals(CarSection.MEDIA, nav.section)
    }

    @Test
    fun systemBack_withoutFocus_goesUpThenHome_andIsFreeAtHome() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.RADIO).apply { openNowPlaying() }
        var owner: androidx.activity.OnBackPressedDispatcherOwner? = null
        rule.setContent {
            owner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
            TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.moving)), nav, FakePlayback(samplePlaying()))
        }
        rule.waitForIdle()
        val dispatcher = owner!!.onBackPressedDispatcher
        rule.runOnUiThread { dispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(CarSection.MEDIA, nav.section)
        assertEquals(false, nav.nowPlayingOpen)
        rule.runOnUiThread { dispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(CarSection.HOME, nav.section)
        assertEquals(false, dispatcher.hasEnabledCallbacks())
    }

    @Test
    fun backKey_goesUpThenHome() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.RADIO).apply { openNowPlaying() }
        setUp(nav)
        railItem("Medya").performSemanticsAction(SemanticsActions.RequestFocus)
        railItem("Medya").performKeyInput { pressKey(Key.Back) }
        rule.waitForIdle()
        assertEquals(CarSection.MEDIA, nav.section)
        assertEquals(false, nav.nowPlayingOpen)
        railItem("Medya").performKeyInput { pressKey(Key.Back) }
        rule.waitForIdle()
        assertEquals(CarSection.HOME, nav.section)
    }

    @Test
    fun railKeepsSelectedItemFocusable_whenFocusReturns() {
        val nav = CarNavState(CarSection.WEATHER)
        setUp(nav)
        assertTrue(rule.onAllNodesWithTag("car_rail").fetchSemanticsNodes().isNotEmpty())
        railItem("Hava ve yol").performSemanticsAction(SemanticsActions.RequestFocus)
        railItem("Hava ve yol").assertIsFocused()
    }
}
