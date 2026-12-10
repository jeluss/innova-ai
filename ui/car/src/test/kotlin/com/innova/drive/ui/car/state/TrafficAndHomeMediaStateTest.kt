package com.innova.drive.ui.car.state

import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.CarUiLocationSource
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.playback.HomeMediaSource
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.car.playback.homeMediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficAndHomeMediaStateTest {

    // ---------------- Home media source ----------------

    private fun ext(playing: Boolean) = ExternalPlayback(
        packageName = "com.spotify.music", appName = "Spotify", title = "Şarkı", artist = "Sanatçı", album = null,
        durationMs = null, positionMs = null, isPlaying = playing, canPlayPause = true, canSkipNext = true,
        canSkipPrevious = true, artworkKey = null,
    )

    @Test
    fun homeMedia_priority() {
        val idle = PlaybackUiState(connected = true)
        val playing = samplePlaying()
        val paused = samplePlaying().copy(isPlaying = false)
        val buffering = samplePlaying().copy(isPlaying = false, isBuffering = true)
        assertEquals(HomeMediaSource.Idle, homeMediaSource(idle, null))
        assertEquals(HomeMediaSource.Own(playing), homeMediaSource(playing, ext(playing = true)))
        assertEquals(HomeMediaSource.Own(buffering), homeMediaSource(buffering, ext(playing = true)))
        assertEquals(HomeMediaSource.External(ext(true)), homeMediaSource(paused, ext(playing = true)))
        assertEquals(HomeMediaSource.External(ext(true)), homeMediaSource(idle, ext(playing = true)))
        assertEquals(HomeMediaSource.Own(paused), homeMediaSource(paused, ext(playing = false)))
        assertEquals(HomeMediaSource.External(ext(false)), homeMediaSource(idle, ext(playing = false)))
        // Disconnected / unavailable own service: another app's session still shows.
        assertEquals(HomeMediaSource.External(ext(true)), homeMediaSource(PlaybackUiState(unavailable = true), ext(playing = true)))
    }

    @Test
    fun externalMediaState_sharedBySpotifyTab_andRoutesControls() = runTest {
        val fake = FakeExternalMedia(MediaSessionAccess.GRANTED, ext(true))
        val shared = ExternalMediaState(backgroundScope, fake)
        val spotify = SpotifyScreenState(backgroundScope, com.innova.drive.ui.car.fakes.FakeSpotifyController(), fake, shared)
        testScheduler.runCurrent()
        assertEquals(ext(true), shared.playback.value)
        assertEquals(MediaSessionAccess.GRANTED, spotify.externalAccess.value)
        shared.playPause()
        shared.next()
        spotify.externalPrevious()
        testScheduler.runCurrent()
        assertEquals(listOf("playPause", "next", "previous"), fake.commands)
    }

    @Test
    fun externalMediaState_withoutController_isEmpty() = runTest {
        val state = ExternalMediaState(backgroundScope, null)
        testScheduler.runCurrent()
        assertEquals(null, state.access.value)
        assertEquals(null, state.playback.value)
        state.playPause() // no crash
    }

    // ---------------- Waze embed ----------------

    @Test
    fun wazeUrl_isOfficialEmbed_turkish_clampedZoom() {
        val p = GeoPoint(41.0082, 28.9784)
        assertEquals("https://embed.waze.com/tr/iframe?zoom=13&lat=41.00820&lon=28.97840", WazeEmbed.url(p))
        assertTrue(WazeEmbed.url(p, zoom = 30).contains("zoom=17"))
        assertTrue(WazeEmbed.url(p, zoom = 1).contains("zoom=3"))
        assertTrue(WazeEmbed.isAllowedPage(WazeEmbed.url(p)))
    }

    @Test
    fun wazeNavigation_onlyEmbedHost() {
        assertTrue(WazeEmbed.isAllowedPage("https://embed.waze.com/tr/iframe?zoom=12&lat=1&lon=2"))
        assertTrue(WazeEmbed.isAllowedPage("https://EMBED.waze.com/iframe"))
        assertFalse(WazeEmbed.isAllowedPage("http://embed.waze.com/tr/iframe"))
        assertFalse(WazeEmbed.isAllowedPage("https://www.waze.com/tr/live-map/"))
        assertFalse(WazeEmbed.isAllowedPage("https://embed.waze.com.evil.example/"))
        assertFalse(WazeEmbed.isAllowedPage("https://embed.waze.com@evil.example/"))
        assertFalse(WazeEmbed.isAllowedPage("waze://?ll=1,2"))
        assertFalse(WazeEmbed.isAllowedPage("intent://x#Intent;scheme=waze;end"))
        assertFalse(WazeEmbed.isAllowedPage("javascript:alert(1)"))
        assertFalse(WazeEmbed.isAllowedPage(null))
        assertTrue(WazeEmbed.isAllowedSubFrame("https://www.google.com/recaptcha/api2/anchor"))
        assertFalse(WazeEmbed.isAllowedSubFrame("waze://ul"))
        assertFalse(WazeEmbed.isAllowedSubFrame("http://example.org/"))
    }

    @Test
    fun recenter_rule_distanceAndInterval() {
        val a = GeoPoint(41.0, 29.0)
        val near = GeoPoint(41.005, 29.0) // ~556 m
        val far = GeoPoint(41.02, 29.0) // ~2.2 km
        assertTrue(WazeEmbed.shouldRecenter(null, 0, a, 0))
        assertFalse(WazeEmbed.shouldRecenter(a, 0, near, 10 * 60_000))
        assertFalse("too soon", WazeEmbed.shouldRecenter(a, 0, far, 30_000))
        assertTrue(WazeEmbed.shouldRecenter(a, 0, far, 60_000))
    }

    private class Loc(var fix: GeoPoint?) : CarUiLocationSource {
        val flow = MutableStateFlow<GeoPoint?>(fix)
        override suspend fun current(): GeoPoint? = fix
        override val updates = flow
    }

    @Test
    fun trafficMap_follow_recentresOnlyOnLargeMoves() = runTest {
        val start = GeoPoint(41.0, 29.0)
        val loc = Loc(start)
        var now = 0L
        val state = TrafficMapState(backgroundScope, loc, clock = { now })
        backgroundScope.launch { state.follow() }
        testScheduler.runCurrent()
        assertEquals(UiState.Ready(start), state.center.value)

        now = 120_000
        loc.flow.value = GeoPoint(41.004, 29.0) // ~445 m: stays
        testScheduler.runCurrent()
        assertEquals(UiState.Ready(start), state.center.value)

        val far = GeoPoint(41.03, 29.0)
        loc.flow.value = far // ~3.3 km, 2 min later: re-centres
        testScheduler.runCurrent()
        assertEquals(UiState.Ready(far), state.center.value)

        now += 10_000
        loc.flow.value = GeoPoint(41.06, 29.0) // far again but only 10 s later: stays
        testScheduler.runCurrent()
        assertEquals(UiState.Ready(far), state.center.value)

        loc.flow.value = null // lost fix: map stays
        testScheduler.runCurrent()
        assertEquals(UiState.Ready(far), state.center.value)
    }

    @Test
    fun trafficMap_recenter_forcesReload_andNoLocationFails() = runTest {
        val loc = Loc(null)
        val state = TrafficMapState(backgroundScope, loc, clock = { 0L })
        backgroundScope.launch { state.follow() }
        testScheduler.runCurrent()
        assertTrue(state.center.value is UiState.Failed)

        loc.fix = GeoPoint(41.0, 29.0)
        state.retry()
        testScheduler.runCurrent()
        assertEquals(UiState.Ready(GeoPoint(41.0, 29.0)), state.center.value)
        val before = state.reloadToken.value
        state.recenter()
        testScheduler.runCurrent()
        assertEquals(before + 1, state.reloadToken.value)
    }
}
