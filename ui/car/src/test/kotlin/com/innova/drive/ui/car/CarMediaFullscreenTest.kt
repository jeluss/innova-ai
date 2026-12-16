package com.innova.drive.ui.car

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.state.BrowserDefaults
import com.innova.drive.ui.car.state.BrowserScreenState
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.CarStateHolders
import com.innova.drive.ui.car.state.InMemoryBookmarkStore
import com.innova.drive.ui.car.state.MediaTab
import com.innova.drive.ui.car.ui.BrowserScreen
import com.innova.drive.ui.car.ui.ImmersiveRequests
import com.innova.drive.ui.car.ui.LocalImmersiveRequests
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Real-car feedback: TV full screen on black with fit / fill, slim browser chrome + page full screen, kiosk search. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarMediaFullscreenTest {

    @get:Rule
    val rule = createComposeRule()

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tagExists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** [TestCarApp] with state holders created in composition (as the real root does) and handed to [onHolders]. */
    @androidx.compose.runtime.Composable
    private fun TestCarAppWith(deps: CarUiDeps, nav: CarNavState, onHolders: (CarStateHolders) -> Unit) {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val holders = androidx.compose.runtime.remember(deps) { CarStateHolders(scope, deps) }
        onHolders(holders)
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(com.innova.drive.ui.car.fakes.TestData.zone))
        CarApp(
            deps = deps,
            playback = com.innova.drive.ui.car.fakes.FakePlayback(),
            clock = kotlinx.coroutines.flow.flowOf(com.innova.drive.ui.car.fakes.TestData.now),
            holders = holders,
            nav = nav,
        )
    }

    // ---------------- TV ----------------

    @Test
    fun tv_fullscreen_isBlackCanvas_withRememberedFitFillToggle() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.TV)
        val deps = fakeDeps(safety = FakeSafetyController(SafetyStates.parked))
        lateinit var holders: CarStateHolders
        rule.setContent { TestCarAppWith(deps, nav) { holders = it } }
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Haber TV").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tv_fullscreen").performClick()
        rule.waitForIdle()
        assertTrue(tagExists("tv_fullscreen_canvas"))
        assertEquals(com.innova.drive.ui.car.state.VideoScale.FIT, holders.tv.videoScale.value)

        rule.onNodeWithTag("tv_scale").performClick()
        rule.waitForIdle()
        assertEquals(com.innova.drive.ui.car.state.VideoScale.FILL, holders.tv.videoScale.value)

        // Leaving and re-entering full screen keeps the choice.
        rule.onNodeWithTag("tv_fullscreen_exit").performClick()
        rule.waitForIdle()
        assertFalse(tagExists("tv_fullscreen_canvas"))
        rule.onNodeWithTag("tv_fullscreen").performClick()
        rule.waitForIdle()
        assertEquals(com.innova.drive.ui.car.state.VideoScale.FILL, holders.tv.videoScale.value)
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Sığdır"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun tv_fullscreen_playerFillsTheWholeContentArea() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.TV)
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav) }
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Haber TV").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tv_fullscreen").performClick()
        rule.waitForIdle()
        val player = rule.onNodeWithTag("tv_player", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val root = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first().boundsInRoot
        assertEquals(root.width, player.width, 1f)
        assertEquals(root.height, player.height, 1f)
    }

    // ---------------- Browser ----------------

    @Test
    fun browser_bar_isOneSlimRow() {
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), CarNavState(CarSection.MEDIA, MediaTab.BROWSER)) }
        rule.waitForIdle()
        val bar = rule.onNodeWithTag("browser_bar", useUnmergedTree = true).fetchSemanticsNode()
        val density = rule.density
        val heightDp = with(density) { bar.size.height.toDp() }
        assertTrue("bar is $heightDp", heightDp <= 56.dp)
        val page = rule.onNodeWithTag("browser_webview", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(page.size.height > bar.size.height * 4)
    }

    @Test
    fun browser_fullscreen_hidesBar_andBackRestoresIt() {
        var owner: androidx.activity.OnBackPressedDispatcherOwner? = null
        val nav = CarNavState(CarSection.MEDIA, MediaTab.BROWSER)
        rule.setContent {
            owner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
            TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav)
        }
        rule.waitForIdle()
        rule.onNodeWithTag("browser_fullscreen").performClick()
        rule.waitForIdle()
        assertFalse(tagExists("browser_bar"))
        assertTrue(tagExists("browser_webview"))
        assertTrue(tagExists("browser_fullscreen_exit"))

        rule.runOnUiThread { owner!!.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertTrue(tagExists("browser_bar"))
        assertEquals(MediaTab.BROWSER, nav.mediaTab)
        assertEquals(CarSection.MEDIA, nav.section)
    }

    @Test
    fun browser_fullscreen_requestsImmersive_andReleasesItWhenDrivingStarts() {
        val safety = FakeSafetyController(SafetyStates.parked)
        val state = BrowserScreenState(TestScope(UnconfinedTestDispatcher()), InMemoryBookmarkStore())
        val requests = ImmersiveRequests()
        rule.setContent {
            InnovaTheme(surface = InnovaSurface.CAR) {
                CompositionLocalProvider(LocalImmersiveRequests provides requests) {
                    BrowserScreen(state, safety)
                }
            }
        }
        rule.waitForIdle()
        assertFalse(requests.active)
        rule.onNodeWithTag("browser_fullscreen").performClick()
        rule.waitForIdle()
        assertTrue(requests.active)

        safety.mutable.value = SafetyStates.moving
        rule.waitForIdle()
        assertFalse(tagExists("browser_webview"))
        assertFalse(requests.active)
    }

    // ---------------- YouTube kiosk ----------------

    @Test
    fun kiosk_startsWithFullWidthSearch_andSearchingOpensResults() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE).apply { openYouTube(videoAllowed = true) }
        val deps = fakeDeps(safety = FakeSafetyController(SafetyStates.parked))
        lateinit var holders: CarStateHolders
        rule.setContent { TestCarAppWith(deps, nav) { holders = it } }
        rule.waitForIdle()
        assertTrue(tagExists("yt_kiosk_search_panel"))
        assertTrue(tagExists("browser_webview")) // the page loads underneath
        // Search panel uses (nearly) the whole kiosk width, not a narrow column.
        val panel = rule.onNodeWithTag("yt_kiosk_search_panel", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val root = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first().boundsInRoot
        assertTrue(panel.width > root.width * 0.8f)

        // Type "ab" on the on-screen keyboard and search.
        rule.onNodeWithText("a").performClick()
        rule.onNodeWithText("b").performClick()
        rule.onNodeWithText("Ara").performClick()
        rule.waitForIdle()
        assertFalse(tagExists("yt_kiosk_search_panel"))
        assertEquals(BrowserDefaults.youtubeSearchUrl("ab"), holders.youtubeKiosk.url.value)
        assertEquals(listOf("ab"), holders.youtubeKiosk.recentSearches.value)

        // Reopened: the user's recent search is offered.
        rule.onNodeWithTag("yt_kiosk_search").performClick()
        rule.waitForIdle()
        assertTrue(tagExists("yt_kiosk_recents"))
        assertTrue(exists("ab"))
    }

    @Test
    fun kiosk_back_closesSearchFirst_thenKiosk() {
        var owner: androidx.activity.OnBackPressedDispatcherOwner? = null
        val nav = CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE).apply { openYouTube(videoAllowed = true) }
        rule.setContent {
            owner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
            TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav)
        }
        rule.waitForIdle()
        assertTrue(tagExists("yt_kiosk_search_panel"))
        rule.runOnUiThread { owner!!.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertFalse(tagExists("yt_kiosk_search_panel"))
        assertTrue(nav.youtubeKiosk)
        rule.runOnUiThread { owner!!.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertFalse(nav.youtubeKiosk)
    }

    @Test
    fun kiosk_homeButton_closesSearch_showingThePage() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE).apply { openYouTube(videoAllowed = true) }
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav) }
        rule.waitForIdle()
        rule.onNodeWithTag("yt_kiosk_home").performClick()
        rule.waitForIdle()
        assertFalse(tagExists("yt_kiosk_search_panel"))
        assertTrue(tagExists("browser_webview"))
        assertTrue(nav.youtubeKiosk)
    }
}
