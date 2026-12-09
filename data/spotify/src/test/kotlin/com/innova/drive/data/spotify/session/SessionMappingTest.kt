package com.innova.drive.data.spotify.session

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import com.innova.drive.data.spotify.session.SessionPicker.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionMappingTest {

    private val own = "com.innova.drive"

    @Test
    fun `playing session wins and spotify is preferred among playing ones`() {
        val list = listOf(
            Candidate("podcast", "com.podcast", playing = true, hasMetadata = true),
            Candidate("spotify", SessionPicker.SPOTIFY, playing = true, hasMetadata = true),
            Candidate("innova", own, playing = true, hasMetadata = true),
        )
        assertEquals("spotify", SessionPicker.pickFrom(list, own))
        assertEquals("podcast", SessionPicker.pickFrom(list.filter { it.item != "spotify" }, own))
    }

    @Test
    fun `paused spotify beats other paused apps and own session is never picked`() {
        val list = listOf(
            Candidate("ytm", "com.google.android.apps.youtube.music", playing = false, hasMetadata = true),
            Candidate("spotify", SessionPicker.SPOTIFY, playing = false, hasMetadata = true),
        )
        assertEquals("spotify", SessionPicker.pickFrom(list, own))
        assertNull(SessionPicker.pickFrom(listOf(Candidate("innova", own, playing = true, hasMetadata = true)), own))
        assertNull(SessionPicker.pickFrom(listOf(Candidate("empty", "x", playing = false, hasMetadata = false)), own))
        assertNull(SessionPicker.pickFrom(emptyList<Candidate<String>>(), own))
    }

    @Test
    fun `maps only reported metadata and actions`() {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Şarkı")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Sanatçı")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Albüm")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000)
            .build()
        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 10_000, 1f, 1_000)
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT)
            .build()
        val p = SessionMapping.toPlayback(SessionPicker.SPOTIFY, "Spotify", metadata, state, nowElapsed = 4_000)
        assertEquals("Şarkı", p.title)
        assertEquals("Sanatçı", p.artist)
        assertEquals("Albüm", p.album)
        assertEquals(200_000L, p.durationMs)
        assertEquals(13_000L, p.positionMs) // 10 s + 3 s elapsed at 1x
        assertTrue(p.isPlaying)
        assertTrue(p.canPlayPause)
        assertTrue(p.canSkipNext)
        assertFalse(p.canSkipPrevious)
        assertNull(p.artworkKey)
        assertEquals("Spotify", p.appName)
    }

    @Test
    fun `missing metadata stays null and paused position is not advanced`() {
        val state = PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 5_000, 0f, 1_000).build()
        val p = SessionMapping.toPlayback("com.example", null, null, state, nowElapsed = 60_000)
        assertNull(p.title)
        assertNull(p.artist)
        assertNull(p.durationMs)
        assertEquals(5_000L, p.positionMs)
        assertFalse(p.isPlaying)
        assertFalse(p.canPlayPause)
        val none = SessionMapping.toPlayback("com.example", null, null, null, nowElapsed = 0)
        assertNull(none.positionMs)
    }

    @Test
    fun `artwork key comes from the session bitmap`() {
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "A")
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
            .build()
        val p = SessionMapping.toPlayback("com.example", null, metadata, null, 0)
        assertNotNull(p.artworkKey)
        assertNotNull(SessionMapping.artworkBitmap(metadata))
    }
}
