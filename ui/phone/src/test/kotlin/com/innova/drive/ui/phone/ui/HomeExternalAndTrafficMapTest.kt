package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.home.ExternalControls
import com.innova.drive.ui.phone.home.ExternalNowPlaying
import com.innova.drive.ui.phone.home.HomeScreen
import com.innova.drive.ui.phone.home.HomeUiState
import com.innova.drive.ui.phone.traffic.TrafficActions
import com.innova.drive.ui.phone.traffic.TrafficSettingsScreen
import com.innova.drive.ui.phone.traffic.TrafficUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Home "Şu an çalıyor" falls back to Spotify's session; Ayarlar › Trafik shows the Waze live map on top. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class HomeExternalAndTrafficMapTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun exists(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tagExists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private val spotify = ExternalPlayback(
        packageName = "com.spotify.music", appName = "Spotify", title = "Spotify Şarkısı", artist = "Spotify Sanatçısı", album = null,
        durationMs = 200_000, positionMs = 20_000, isPlaying = true, canPlayPause = true, canSkipNext = true,
        canSkipPrevious = true, artworkKey = null,
    )

    private val events = mutableListOf<String>()
    private val controls = ExternalControls(
        onPlayPause = { events += "ext:playPause" },
        onPrevious = { events += "ext:previous" },
        onNext = { events += "ext:next" },
        onOpenAccess = { events += "access" },
    )

    private fun home(own: PlaybackUiState, external: ExternalNowPlaying) {
        rule.setContent {
            PhoneTestTheme {
                HomeScreen(
                    HomeUiState(), own,
                    onPlayPause = { events += "own:toggle" }, onPrevious = { events += "own:previous" }, onNext = { events += "own:next" },
                    onOpenCarPreview = {}, onRefresh = {}, onGrantLocation = {}, onNavigate = {},
                    external = external, externalControls = controls,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun ownIdle_spotifyPlaying_showsSpotify_andControlsGoToIt() {
        home(PlaybackUiState(connected = true), ExternalNowPlaying(MediaSessionAccess.GRANTED, spotify))
        assertTrue(exists("Spotify Şarkısı"))
        assertTrue(exists("Spotify Sanatçısı"))
        assertFalse(exists("Şu an çalan bir şey yok"))
        rule.onNodeWithContentDescription("Duraklat", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Sonraki", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Önceki", useUnmergedTree = true).performClick()
        assertEquals(listOf("ext:playPause", "ext:next", "ext:previous"), events)
    }

    @Test
    fun ownPlaying_wins() {
        home(TestData.samplePlaying(), ExternalNowPlaying(MediaSessionAccess.GRANTED, spotify))
        assertFalse(exists("Spotify Şarkısı"))
        assertFalse(tagExists("np_external"))
    }

    @Test
    fun idle_withoutAccess_offersNotificationAccess() {
        home(PlaybackUiState(connected = true), ExternalNowPlaying(MediaSessionAccess.NOT_GRANTED, null))
        assertTrue(exists("Şu an çalan bir şey yok"))
        rule.onNodeWithTag("np_ext_access").performClick()
        assertEquals(listOf("access"), events)
    }

    @Test
    fun idle_withAccess_noAccessButton() {
        home(PlaybackUiState(connected = true), ExternalNowPlaying(MediaSessionAccess.GRANTED, null))
        assertTrue(exists("Şu an çalan bir şey yok"))
        assertFalse(tagExists("np_ext_access"))
    }

    // ---------------- Traffic map ----------------

    private fun traffic(state: TrafficUiState, onRetry: () -> Unit = {}) {
        rule.setContent {
            PhoneTestTheme {
                TrafficSettingsScreen(
                    state = state,
                    actions = TrafficActions({}, {}),
                    onSaveCurrent = {},
                    onSaveCoordinates = { _, _, _ -> true },
                    onRemove = {},
                    onMessageShown = {},
                    onOpenKeys = {},
                    onBack = {},
                    onRetryLocation = onRetry,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun trafficScreen_showsWazeMapOnTop_whenLocated() {
        traffic(TrafficUiState(loaded = true, center = TestData.here, located = true))
        assertTrue(tagExists("phone_traffic_map"))
        assertTrue(tagExists("waze_map_webview"))
        // The "show on map" action is kept below the map.
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("traffic_show_map"))
    }

    @Test
    fun trafficScreen_noLocation_showsShortErrorAndRetry() {
        traffic(TrafficUiState(loaded = true, center = null, located = true)) { events += "retry" }
        assertFalse(tagExists("waze_map_webview"))
        rule.onNodeWithTag("phone_traffic_map_retry").performClick()
        assertEquals(listOf("retry"), events)
    }

    @Test
    fun trafficScreen_beforeLocating_showsLoadingOnly() {
        traffic(TrafficUiState(loaded = true))
        assertFalse(tagExists("waze_map_webview"))
        assertFalse(tagExists("phone_traffic_map_retry"))
    }
}
