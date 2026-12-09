package com.innova.drive.data.spotify

import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyPlayerState
import kotlinx.coroutines.flow.Flow

/**
 * Thin seam between [SpotifyControllerImpl] and the Spotify App Remote SDK, so connection/state logic can be unit
 * tested without the Spotify app. The production implementation is [SdkSpotifyRemote]; it is the only class that
 * touches SDK connection APIs, and it performs every SDK call on the main thread.
 */
interface SpotifyRemote {
    fun isSpotifyInstalled(): Boolean

    /**
     * Connects to the Spotify app. Throws the SDK's failure (see [SpotifyFailure.classify]).
     * [onTerminated] is invoked at most once, later, if an established connection is lost.
     */
    suspend fun connect(clientId: String, redirectUri: String, showAuthView: Boolean, onTerminated: (Throwable) -> Unit): SpotifySession
}

/** An established App Remote connection. All suspend functions throw the SDK error on failure. */
interface SpotifySession {
    /** Player state stream; `isSaved` is always null here (filled by the controller from the library state). */
    fun playerStates(): Flow<SpotifyPlayerState>

    /** `Capabilities.canPlayOnDemand` stream (false for Spotify Free). */
    fun canPlayOnDemand(): Flow<Boolean>

    suspend fun play(uri: String)
    suspend fun resume()
    suspend fun pause()
    suspend fun skipNext()
    suspend fun skipPrevious()
    suspend fun seekTo(positionMs: Long)
    suspend fun toggleShuffle()
    suspend fun toggleRepeat()

    /** `LibraryState.isAdded`, or null if the item cannot be added to the library (`canAdd == false`). */
    suspend fun isInLibrary(uri: String): Boolean?
    suspend fun addToLibrary(uri: String)
    suspend fun removeFromLibrary(uri: String)

    suspend fun recommendedItems(): List<SpotifyContentItem>
    suspend fun childrenOf(item: SpotifyContentItem, offset: Int, limit: Int): List<SpotifyContentItem>

    /** JPEG bytes of a `spotify:image:` reference. */
    suspend fun image(imageUri: String): ByteArray?

    fun disconnect()
}
