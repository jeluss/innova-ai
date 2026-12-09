package com.innova.drive.data.spotify

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.spotify.android.appremote.api.error.AuthenticationFailedException
import com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.OfflineModeException
import com.spotify.android.appremote.api.error.SpotifyConnectionTerminatedException
import com.spotify.android.appremote.api.error.SpotifyDisconnectedException
import com.spotify.android.appremote.api.error.SpotifyRemoteServiceException
import com.spotify.android.appremote.api.error.UnsupportedFeatureVersionException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException
import com.spotify.protocol.types.Album
import com.spotify.protocol.types.Artist
import com.spotify.protocol.types.ImageUri
import com.spotify.protocol.types.ListItem
import com.spotify.protocol.types.PlayerOptions
import com.spotify.protocol.types.PlayerRestrictions
import com.spotify.protocol.types.PlayerState
import com.spotify.protocol.types.Repeat
import com.spotify.protocol.types.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses the real SDK value/exception classes from the App Remote AAR. */
class SpotifyMappingTest {

    @Test
    fun `sdk exceptions are classified`() {
        assertEquals(SpotifyFailure.NOT_INSTALLED, SpotifyFailure.classify(CouldNotFindSpotifyApp()))
        assertEquals(SpotifyFailure.AUTH_REQUIRED, SpotifyFailure.classify(NotLoggedInException("x", null)))
        assertEquals(SpotifyFailure.AUTH_REQUIRED, SpotifyFailure.classify(UserNotAuthorizedException("x", null)))
        assertEquals(SpotifyFailure.AUTH_REQUIRED, SpotifyFailure.classify(AuthenticationFailedException("x", null)))
        assertEquals(SpotifyFailure.OFFLINE, SpotifyFailure.classify(OfflineModeException("x", null)))
        assertEquals(SpotifyFailure.DISCONNECTED, SpotifyFailure.classify(SpotifyDisconnectedException()))
        assertEquals(SpotifyFailure.DISCONNECTED, SpotifyFailure.classify(SpotifyConnectionTerminatedException()))
        assertEquals(SpotifyFailure.UNSUPPORTED_VERSION, SpotifyFailure.classify(UnsupportedFeatureVersionException("x", null)))
        assertEquals(SpotifyFailure.OTHER, SpotifyFailure.classify(SpotifyRemoteServiceException("x", null)))
        assertEquals(SpotifyFailure.OTHER, SpotifyFailure.classify(IllegalStateException()))
    }

    @Test
    fun `failure to state and error`() {
        assertEquals(SpotifyConnectionState.SPOTIFY_NOT_INSTALLED, SpotifyFailure.NOT_INSTALLED.state)
        assertEquals(SpotifyConnectionState.AUTH_REQUIRED, SpotifyFailure.AUTH_REQUIRED.state)
        assertEquals(SpotifyConnectionState.DISCONNECTED, SpotifyFailure.OFFLINE.state)
        assertEquals(SpotifyConnectionState.DISCONNECTED, SpotifyFailure.DISCONNECTED.state)
        assertEquals(SpotifyConnectionState.ERROR, SpotifyFailure.UNSUPPORTED_VERSION.state)
        assertEquals(SpotifyConnectionState.ERROR, SpotifyFailure.OTHER.state)
        assertTrue(SpotifyFailure.OFFLINE.reconnectable)
        assertTrue(SpotifyFailure.DISCONNECTED.reconnectable)
        assertFalse(SpotifyFailure.AUTH_REQUIRED.reconnectable)
        assertFalse(SpotifyFailure.NOT_INSTALLED.reconnectable)
        assertEquals(AppError.NoNetwork, SpotifyFailure.OFFLINE.appError)
    }

    @Test
    fun `player state mapping`() {
        val track = Track(
            Artist("Barış Manço", "spotify:artist:1"),
            listOf(Artist("Barış Manço", "spotify:artist:1"), Artist("Kurtalan Ekspres", "spotify:artist:2")),
            Album("2023", "spotify:album:9"),
            245_000,
            "Gülpembe",
            "spotify:track:abc",
            ImageUri("spotify:image:ff"),
            false,
            false,
        )
        val ps = PlayerState(track, true, 0f, 12_345, PlayerOptions(true, Repeat.ALL), PlayerRestrictions(true, false, true, true, true, true))
        val st = SpotifySdkMapper.playerState(ps)
        assertEquals("spotify:track:abc", st.track!!.uri)
        assertEquals("Gülpembe", st.track!!.name)
        assertEquals("Barış Manço, Kurtalan Ekspres", st.track!!.artist)
        assertEquals("2023", st.track!!.album)
        assertEquals(245_000L, st.track!!.durationMs)
        assertEquals("spotify:image:ff", st.track!!.imageUri)
        assertTrue(st.isPaused)
        assertEquals(12_345L, st.positionMs)
        assertTrue(st.shuffle)
        assertEquals(Repeat.ALL, st.repeatMode)
        assertTrue(st.canSkipNext)
        assertFalse(st.canSkipPrev)
        assertNull(st.isSaved)
    }

    @Test
    fun `missing track and restrictions are not invented`() {
        val st = SpotifySdkMapper.playerState(PlayerState(null, false, 1f, 0, null, null))
        assertNull(st.track)
        assertFalse(st.canSkipNext)
        assertFalse(st.canSkipPrev)
        assertFalse(st.shuffle)
        assertEquals(Repeat.OFF, st.repeatMode)

        val noUri = Track(null, null, null, 0, "Ad", null, null, false, false)
        assertNull(SpotifySdkMapper.playerState(PlayerState(noUri, false, 1f, 0, null, null)).track)
    }

    @Test
    fun `content items round trip`() {
        val sdk = ListItem("id", "spotify:playlist:p", ImageUri("spotify:image:1"), "Yolculuk", "", true, true)
        val item = SpotifySdkMapper.contentItem(sdk)!!
        assertEquals(SpotifyContentItem("id", "spotify:playlist:p", "Yolculuk", null, "spotify:image:1", true, true), item)
        val back = SpotifySdkMapper.listItem(item)
        assertEquals("id", back.id)
        assertEquals("spotify:playlist:p", back.uri)
        assertEquals("spotify:image:1", back.imageUri.raw)
        assertTrue(back.hasChildren)
        assertNull(SpotifySdkMapper.contentItem(ListItem("x", null, null, "t", null, false, false)))
        assertNull(SpotifySdkMapper.contentItem(null))
    }
}
