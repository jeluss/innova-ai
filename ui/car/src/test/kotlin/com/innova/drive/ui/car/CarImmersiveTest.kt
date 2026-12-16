package com.innova.drive.ui.car

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** YouTube kiosk and TV full screen: chrome-less, park-only, and closed by the gate the moment the car moves. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarImmersiveTest {

    @get:Rule
    val rule = createComposeRule()

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tagExists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ---------------- YouTube kiosk ----------------

    @Test
    fun youtube_open_isKioskWithoutAddressBar_andClosesWhenDrivingStarts() {
        val safety = FakeSafetyController(SafetyStates.parked)
        val nav = CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), nav) }
        rule.waitForIdle()
        rule.onNodeWithTag("yt_home").performClick()
        rule.waitForIdle()

        assertTrue(nav.youtubeKiosk)
        assertTrue(tagExists("yt_kiosk"))
        assertTrue(tagExists("browser_webview"))
        assertTrue(tagExists("yt_kiosk_close"))
        // No address bar, no URL text, no frame chrome.
        assertFalse(tagExists("browser_address"))
        assertFalse(exists("youtube.com", substring = true))
        assertFalse(tagExists("car_rail"))

        safety.mutable.value = SafetyStates.moving
        rule.waitForIdle()
        assertFalse(nav.youtubeKiosk)
        assertFalse(tagExists("browser_webview"))
        assertTrue(tagExists("car_rail"))
        assertTrue(exists("Video yalnızca park halindeyken"))
    }

    @Test
    fun youtube_homeShortcut_whileMoving_neverOpensKiosk() {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.moving)), nav) }
        rule.waitForIdle()
        openYouTubeFromHome()
        rule.waitForIdle()
        assertEquals(CarSection.MEDIA, nav.section)
        assertEquals(MediaTab.YOUTUBE, nav.mediaTab)
        assertFalse(nav.youtubeKiosk)
        assertFalse(tagExists("browser_webview"))
        assertTrue(exists("Video yalnızca park halindeyken"))
    }

    @Test
    fun youtube_homeShortcut_whenParked_opensKiosk_andCloseReturnsToFrame() {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav) }
        rule.waitForIdle()
        openYouTubeFromHome()
        rule.waitForIdle()
        assertTrue(nav.youtubeKiosk)
        assertTrue(tagExists("yt_kiosk"))
        rule.onNodeWithTag("yt_kiosk_close").performClick()
        rule.waitForIdle()
        assertFalse(nav.youtubeKiosk)
        assertEquals(MediaTab.YOUTUBE, nav.mediaTab)
        assertTrue(tagExists("car_rail"))
    }

    @Test
    fun youtube_systemBack_closesKiosk() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE).apply { openYouTube(videoAllowed = true) }
        var owner: androidx.activity.OnBackPressedDispatcherOwner? = null
        rule.setContent {
            owner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
            TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav)
        }
        rule.waitForIdle()
        assertTrue(tagExists("yt_kiosk"))
        // The kiosk starts with its own search panel on YouTube's home page: Back closes that first.
        assertTrue(tagExists("yt_kiosk_search_panel"))
        rule.runOnUiThread { owner!!.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertTrue(nav.youtubeKiosk)
        rule.runOnUiThread { owner!!.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertFalse(nav.youtubeKiosk)
        assertEquals(CarSection.MEDIA, nav.section)
        assertFalse(tagExists("yt_kiosk"))
    }

    // ---------------- TV full screen ----------------

    private fun openTvFullscreen(safety: FakeSafetyController, nav: CarNavState): () -> androidx.activity.OnBackPressedDispatcher {
        var owner: androidx.activity.OnBackPressedDispatcherOwner? = null
        rule.setContent {
            owner = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
            TestCarApp(fakeDeps(safety = safety), nav)
        }
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Haber TV").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("tv_fullscreen").performClick()
        rule.waitForIdle()
        return { owner!!.onBackPressedDispatcher }
    }

    @Test
    fun tv_fullscreen_hidesAllChrome_andExitButtonRestoresIt() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.TV)
        openTvFullscreen(FakeSafetyController(SafetyStates.parked), nav)
        assertTrue(nav.tvFullscreen)
        assertTrue(tagExists("tv_player"))
        assertFalse(tagExists("car_rail"))
        assertFalse(exists("Tümü")) // channel filters hidden
        // Overlay is shown first: exit, channel up/down, play/pause.
        assertTrue(tagExists("tv_fullscreen_exit"))
        assertTrue(rule.onAllNodesWithContentDescriptionCompat("Sonraki kanal"))
        assertTrue(rule.onAllNodesWithContentDescriptionCompat("Önceki kanal"))

        rule.onNodeWithTag("tv_fullscreen_exit").performClick()
        rule.waitForIdle()
        assertFalse(nav.tvFullscreen)
        assertTrue(tagExists("car_rail"))
        assertTrue(tagExists("tv_player"))
    }

    @Test
    fun tv_fullscreen_backExitsFullscreenFirst() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.TV)
        val dispatcher = openTvFullscreen(FakeSafetyController(SafetyStates.parked), nav)
        rule.runOnUiThread { dispatcher().onBackPressed() }
        rule.waitForIdle()
        assertFalse(nav.tvFullscreen)
        assertEquals(CarSection.MEDIA, nav.section)
        assertEquals(MediaTab.TV, nav.mediaTab)
        assertTrue(tagExists("tv_player"))
    }

    @Test
    fun tv_fullscreen_closesAndStopsWhenDrivingStarts() {
        val safety = FakeSafetyController(SafetyStates.parked)
        val nav = CarNavState(CarSection.MEDIA, MediaTab.TV)
        openTvFullscreen(safety, nav)
        assertTrue(nav.tvFullscreen)
        safety.mutable.value = SafetyStates.moving
        rule.waitForIdle()
        assertFalse(nav.tvFullscreen)
        assertFalse(tagExists("tv_player"))
        assertTrue(tagExists("car_rail"))
        assertTrue(exists("Video yalnızca park halindeyken"))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithContentDescriptionCompat(cd: String): Boolean =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(cd), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** YouTube is a dock shortcut on short screens and lives under "Tüm Uygulamalar" / "Tümü" on the v5.3 home. */
    private fun openYouTubeFromHome() {
        if (rule.onAllNodesWithText("YouTube").fetchSemanticsNodes().isEmpty()) {
            val all = listOf("Tüm Uygulamalar", "Tümü").first { rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(all).performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithText("YouTube").performClick()
    }
}
