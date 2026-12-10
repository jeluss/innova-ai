package com.innova.drive.ui.car

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.FakeFavorites
import com.innova.drive.ui.car.fakes.FakeLocation
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.BrowserDefaults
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

/** Home media hero fallback to other apps' sessions (Spotify), the Trafik section (Waze map) and the browser start page. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarHomeMediaAndTrafficTest {

    @get:Rule
    val rule = createComposeRule()

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tagExists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun spotify(playing: Boolean = true) = ExternalPlayback(
        packageName = "com.spotify.music", appName = "Spotify", title = "Spotify Şarkısı", artist = "Spotify Sanatçısı", album = null,
        durationMs = 200_000, positionMs = 50_000, isPlaying = playing, canPlayPause = true, canSkipNext = true,
        canSkipPrevious = true, artworkKey = null,
    )

    // ---------------- Home media hero ----------------

    @Test
    fun home_ownIdle_spotifyPlaying_showsSpotify_andControlsGoToSession() {
        val external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify())
        val own = FakePlayback()
        rule.setContent { TestCarApp(fakeDeps(external = external), CarNavState(CarSection.HOME), own) }
        rule.waitForIdle()
        assertTrue(exists("Spotify Şarkısı"))
        assertTrue(exists("Spotify Sanatçısı"))
        assertTrue(exists("Spotify"))
        assertFalse("idle text must not be shown", exists("Çalan bir şey yok", substring = true))
        rule.onNodeWithContentDescription("Duraklat", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Sonraki", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Önceki", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue(external.commands.containsAll(listOf("playPause", "next", "previous")))
        assertTrue("own player untouched", own.commands.none { it in listOf("toggle", "next", "previous") })
    }

    @Test
    fun home_ownPlaying_winsOverSpotify() {
        val external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify())
        rule.setContent { TestCarApp(fakeDeps(external = external), CarNavState(CarSection.HOME), FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        assertTrue(exists(TestData.TRACK_TITLE))
        assertFalse(exists("Spotify Şarkısı"))
    }

    @Test
    fun home_ownPaused_spotifyPlaying_showsSpotify() {
        val external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify())
        rule.setContent { TestCarApp(fakeDeps(external = external), CarNavState(CarSection.HOME), FakePlayback(samplePlaying().copy(isPlaying = false))) }
        rule.waitForIdle()
        assertTrue(exists("Spotify Şarkısı"))
        assertFalse(exists(TestData.TRACK_TITLE))
    }

    @Test
    fun home_spotifyHero_opensSpotifyTab() {
        val external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify())
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(external = external), nav, FakePlayback()) }
        rule.waitForIdle()
        rule.onNodeWithText("Spotify Şarkısı", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(CarSection.MEDIA, nav.section)
        assertEquals(MediaTab.SPOTIFY, nav.mediaTab)
    }

    @Test
    fun home_idle_withoutNotificationAccess_pointsToPhone() {
        rule.setContent { TestCarApp(fakeDeps(external = FakeExternalMedia(MediaSessionAccess.NOT_GRANTED)), CarNavState(CarSection.HOME), FakePlayback()) }
        rule.waitForIdle()
        assertTrue(exists("Çalan bir şey yok", substring = true))
        assertTrue(exists("Radyoyu aç"))
        assertTrue(tagExists("home_ext_access_hint"))
    }

    @Test
    fun home_idle_withAccess_noHint() {
        rule.setContent { TestCarApp(fakeDeps(external = FakeExternalMedia(MediaSessionAccess.GRANTED, null)), CarNavState(CarSection.HOME), FakePlayback()) }
        rule.waitForIdle()
        assertTrue(exists("Radyoyu aç"))
        assertFalse(tagExists("home_ext_access_hint"))
    }

    // ---------------- Trafik ----------------

    @Test
    fun dockTraffic_opensTrafficSection_withMap_whileMoving() {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.moving)), nav, FakePlayback()) }
        rule.waitForIdle()
        rule.onNodeWithText("Trafik", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(CarSection.TRAFFIC, nav.section)
        // Read-only traffic map: not behind the park gate.
        assertTrue(tagExists("traffic_map"))
        assertTrue(tagExists("waze_map_webview"))
        assertFalse(exists("Video yalnızca park halindeyken", substring = true))
        assertTrue(exists("Konumum"))
        assertTrue(tagExists("traffic_no_places"))
    }

    @Test
    fun traffic_withPlaces_offersHomeAndWork() {
        val favorites = FakeFavorites(
            listOf(
                FavoriteLocation(1, FavoriteKind.HOME, "Ev", TestData.here, null),
                FavoriteLocation(2, FavoriteKind.WORK, "İş", TestData.here, null),
            ),
        )
        rule.setContent { TestCarApp(fakeDeps(favorites = favorites), CarNavState(CarSection.TRAFFIC)) }
        rule.waitForIdle()
        rule.onNodeWithTag("traffic_home").assertExists()
        rule.onNodeWithTag("traffic_work").assertExists()
        assertFalse(tagExists("traffic_no_places"))
    }

    @Test
    fun traffic_withoutLocation_showsErrorAndRetry() {
        rule.setContent { TestCarApp(fakeDeps(location = FakeLocation(null)), CarNavState(CarSection.TRAFFIC)) }
        rule.waitForIdle()
        assertFalse(tagExists("waze_map_webview"))
        assertTrue(tagExists("traffic_map_retry"))
    }

    @Test
    fun traffic_hasBackToHome_notInRail() {
        val nav = CarNavState(CarSection.TRAFFIC)
        rule.setContent { TestCarApp(fakeDeps(), nav) }
        rule.waitForIdle()
        assertFalse(CarSection.TRAFFIC in CarSection.railFor(99))
        rule.onNodeWithContentDescription("Geri", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(CarSection.HOME, nav.section)
    }

    // ---------------- Browser ----------------

    @Test
    fun browser_startsOnGoogle_kioskOnYouTube() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val holders = com.innova.drive.ui.car.state.CarStateHolders(scope, fakeDeps())
        assertEquals(BrowserDefaults.GOOGLE_HOME, holders.browser.url.value)
        assertEquals(BrowserDefaults.YOUTUBE_HOME, holders.youtubeKiosk.url.value)
        holders.browser.open("https://example.org/")
        holders.browser.goHome()
        assertEquals(BrowserDefaults.GOOGLE_HOME, holders.browser.url.value)
        assertEquals(BrowserDefaults.GOOGLE_HOME, BrowserDefaults.bookmarks.first().url)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

}
