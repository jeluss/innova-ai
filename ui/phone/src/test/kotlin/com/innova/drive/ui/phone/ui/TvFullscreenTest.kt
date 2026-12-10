package com.innova.drive.ui.phone.ui

import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.MotionState
import com.innova.drive.ui.phone.video.LocalPhoneChrome
import com.innova.drive.ui.phone.video.PhoneChrome
import com.innova.drive.ui.phone.video.TvScreen
import com.innova.drive.ui.phone.video.TvUiState
import com.innova.drive.ui.phone.video.VideoGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Phone TV fullscreen: toggle, minimal controls, back exits, and the driving gate always wins. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class TvFullscreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val chrome = PhoneChrome()
    private var fullscreen by mutableStateOf(false)
    private var state by mutableStateOf(
        TvUiState(
            channels = TvShots.channels,
            selected = TvShots.channels[1],
            nowNext = TvShots.nowNext,
            gate = VideoGate(true, MotionState.PARKED),
        ),
    )

    private fun setUp() {
        rule.setContent {
            PhoneTestTheme {
                CompositionLocalProvider(LocalPhoneChrome provides chrome) {
                    TvScreen(state, fullscreen, { fullscreen = it }, {}, {}, TvShots.noActions, TvShots.fakePlayer)
                }
            }
        }
    }

    private fun assertInline() {
        rule.onNodeWithTag("tv_fullscreen").assertIsDisplayed()
        rule.onNodeWithTag("video_list").assertExists()
        rule.onNodeWithTag("tv_fullscreen_frame").assertDoesNotExist()
        assertFalse(chrome.immersive)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, rule.activity.requestedOrientation)
        assertEquals(0, rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun enterFullscreen() {
        rule.onNodeWithTag("tv_fullscreen").performClick()
        rule.waitForIdle()
        assertTrue(fullscreen)
        rule.onNodeWithTag("tv_fullscreen_frame").assertExists()
        rule.onNodeWithTag("video_list").assertDoesNotExist()
        assertTrue(chrome.immersive)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, rule.activity.requestedOrientation)
        assertTrue(rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
    }

    @Test
    fun fullscreenButton_entersLandscapeImmersive_exitButtonRestores() {
        setUp()
        assertInline()
        enterFullscreen()
        rule.onNodeWithTag("tv_fullscreen_play").assertIsDisplayed()
        rule.onNodeWithTag("tv_fullscreen_exit").performClick()
        rule.waitForIdle()
        assertFalse(fullscreen)
        assertInline()
    }

    /** Taps away from the centre play button, like a user tapping the picture. */
    private fun tapEmptyVideo() {
        rule.onNodeWithTag("tv_fullscreen_surface").performTouchInput { click(percentOffset(0.5f, 0.85f)) }
        rule.waitForIdle()
    }

    @Test
    fun tapOnVideo_togglesMinimalControls() {
        setUp()
        enterFullscreen()
        rule.onNodeWithTag("tv_fullscreen_exit").assertIsDisplayed()
        tapEmptyVideo()
        rule.onNodeWithTag("tv_fullscreen_exit").assertDoesNotExist()
        rule.onNodeWithTag("tv_fullscreen_play").assertDoesNotExist()
        tapEmptyVideo()
        rule.onNodeWithTag("tv_fullscreen_exit").assertIsDisplayed()
        rule.onNodeWithTag("tv_fullscreen_play").assertIsDisplayed()
    }

    @Test
    fun backPress_exitsFullscreenFirst_thenLeavesChannel() {
        setUp()
        enterFullscreen()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertFalse(fullscreen)
        assertInline()
    }

    @Test
    fun drivingGateCloses_forcesExitAndLocksVideo() {
        setUp()
        enterFullscreen()
        state = state.copy(gate = VideoGate(false, MotionState.MOVING))
        rule.waitForIdle()
        assertFalse(fullscreen)
        rule.onNodeWithTag("tv_fullscreen_frame").assertDoesNotExist()
        rule.onNodeWithTag("fake_player").assertDoesNotExist()
        rule.onNodeWithTag("video_locked").assertExists()
        assertFalse(chrome.immersive)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, rule.activity.requestedOrientation)
    }

    @Test
    fun whileGated_fullscreenRequestIsIgnored() {
        state = state.copy(gate = VideoGate(false, MotionState.MOVING))
        fullscreen = true
        setUp()
        rule.waitForIdle()
        assertFalse(fullscreen)
        rule.onNodeWithTag("tv_fullscreen").assertDoesNotExist()
        rule.onNodeWithTag("tv_fullscreen_frame").assertDoesNotExist()
        rule.onNodeWithTag("video_locked").assertExists()
        assertFalse(chrome.immersive)
    }
}
