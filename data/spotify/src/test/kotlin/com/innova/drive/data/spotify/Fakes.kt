package com.innova.drive.data.spotify

import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.core.model.SpotifyTrack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal class FakeSecrets(var clientId: String?) : SecretStore {
    override suspend fun get(key: SecretKey): String? = if (key == SecretKey.SPOTIFY_CLIENT_ID) clientId else null
    override suspend fun put(key: SecretKey, value: String?) { if (key == SecretKey.SPOTIFY_CLIENT_ID) clientId = value }
    override fun observeConfigured(): Flow<Set<SecretKey>> = flowOf(emptySet())
}

internal data class ConnectCall(val clientId: String, val redirectUri: String, val showAuthView: Boolean)

/** Scripted [SpotifyRemote]: each connect() consumes the next outcome (session or throwable). */
internal class FakeRemote : SpotifyRemote {
    var installed = true
    val calls = mutableListOf<ConnectCall>()
    val outcomes = ArrayDeque<Any>()
    /** When set, connect() suspends until completed (for timeout tests). */
    var gate: CompletableDeferred<Unit>? = null
    var lastOnTerminated: ((Throwable) -> Unit)? = null

    override fun isSpotifyInstalled(): Boolean = installed

    override suspend fun connect(clientId: String, redirectUri: String, showAuthView: Boolean, onTerminated: (Throwable) -> Unit): SpotifySession {
        calls += ConnectCall(clientId, redirectUri, showAuthView)
        gate?.await()
        val next = outcomes.removeFirstOrNull() ?: error("no scripted outcome")
        if (next is Throwable) throw next
        lastOnTerminated = onTerminated
        return next as SpotifySession
    }
}

internal class FakeSession : SpotifySession {
    val states = MutableSharedFlow<SpotifyPlayerState>(replay = 1)
    val capabilities = MutableStateFlow(true)
    val library = mutableMapOf<String, Boolean>()
    val commands = mutableListOf<String>()
    var failWith: Throwable? = null
    var disconnected = false
    var recommended = listOf<SpotifyContentItem>()
    val childrenCalls = mutableListOf<Triple<String, Int, Int>>()
    var imageCalls = 0

    private fun record(cmd: String) {
        failWith?.let { failWith = null; throw it }
        commands += cmd
    }

    override fun playerStates(): Flow<SpotifyPlayerState> = states
    override fun canPlayOnDemand(): Flow<Boolean> = capabilities
    override suspend fun play(uri: String) = record("play:$uri")
    override suspend fun resume() = record("resume")
    override suspend fun pause() = record("pause")
    override suspend fun skipNext() = record("next")
    override suspend fun skipPrevious() = record("prev")
    override suspend fun seekTo(positionMs: Long) = record("seek:$positionMs")
    override suspend fun toggleShuffle() = record("shuffle")
    override suspend fun toggleRepeat() = record("repeat")
    override suspend fun isInLibrary(uri: String): Boolean? = library[uri]
    override suspend fun addToLibrary(uri: String) { record("add:$uri"); library[uri] = true }
    override suspend fun removeFromLibrary(uri: String) { record("remove:$uri"); library[uri] = false }
    override suspend fun recommendedItems(): List<SpotifyContentItem> { record("recommended"); return recommended }
    override suspend fun childrenOf(item: SpotifyContentItem, offset: Int, limit: Int): List<SpotifyContentItem> {
        record("children")
        childrenCalls += Triple(item.uri, offset, limit)
        return listOf(item.copy(id = "child", uri = "spotify:track:child", hasChildren = false))
    }
    override suspend fun image(imageUri: String): ByteArray? { imageCalls++; return byteArrayOf(1, 2, 3) }
    override fun disconnect() { disconnected = true }
}

internal fun playerState(trackUri: String? = "spotify:track:1", paused: Boolean = false) = SpotifyPlayerState(
    track = trackUri?.let { SpotifyTrack(it, "Şarkı", "Sanatçı", "Albüm", 200_000, "spotify:image:abc") },
    isPaused = paused,
    positionMs = 1_000,
    shuffle = false,
    repeatMode = 0,
    canSkipNext = true,
    canSkipPrev = true,
    isSaved = null,
)
