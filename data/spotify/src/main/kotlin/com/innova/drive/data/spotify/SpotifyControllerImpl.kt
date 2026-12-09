package com.innova.drive.data.spotify

import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyConnectionState.AUTH_REQUIRED
import com.innova.drive.core.model.SpotifyConnectionState.CONNECTED
import com.innova.drive.core.model.SpotifyConnectionState.CONNECTING
import com.innova.drive.core.model.SpotifyConnectionState.DISCONNECTED
import com.innova.drive.core.model.SpotifyConnectionState.NOT_CONFIGURED
import com.innova.drive.core.model.SpotifyConnectionState.PREMIUM_REQUIRED
import com.innova.drive.core.model.SpotifyConnectionState.SPOTIFY_NOT_INSTALLED
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.SpotifyPlayerState
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Spotify control through the official App Remote SDK (Spotify keeps its own Android Auto media session; INNOVA only
 * remote-controls the Spotify app and never shows data that Spotify did not report).
 *
 * - No client id in [SecretStore] → [NOT_CONFIGURED]; Spotify app missing → [SPOTIFY_NOT_INSTALLED].
 * - Lost connections ([SpotifyFailure.reconnectable]) are retried with [Backoff], at most [maxReconnectAttempts]
 *   times, and only while someone collects [connectionState] or [playerState]. Automatic reconnects never open the
 *   Spotify auth view; only an explicit [connect] does.
 * - Spotify Free (`canPlayOnDemand == false`): [play] of a single track sets [PREMIUM_REQUIRED] without issuing the
 *   command (on-demand track playback is Premium-only); context URIs (playlist/album/artist) are passed to Spotify,
 *   which plays them in shuffle mode for Free users. Pause/resume/skip keep working in [PREMIUM_REQUIRED].
 */
@Singleton
class SpotifyControllerImpl @Inject constructor(
    private val remote: SpotifyRemote,
    private val secrets: SecretStore,
    @ApplicationScope private val scope: CoroutineScope,
) : SpotifyController {

    /** Tunables; tests shorten them. */
    internal var backoff: Backoff = Backoff(baseDelayMs = 2_000, maxDelayMs = 60_000)
    internal var maxReconnectAttempts: Int = 5
    internal var connectTimeoutMs: Long = 90_000

    private val state = MutableStateFlow(DISCONNECTED)
    private val player = MutableStateFlow<SpotifyPlayerState?>(null)

    private val hasCollectors: Flow<Boolean> =
        combine(state.subscriptionCount, player.subscriptionCount) { a, b -> a + b > 0 }

    override val connectionState: Flow<SpotifyConnectionState> = state.onStart { refreshIdleState() }
    override val playerState: Flow<SpotifyPlayerState?> = player

    private val mutex = Mutex()
    @Volatile private var session: SpotifySession? = null
    private var sessionJob: Job? = null
    private var reconnectJob: Job? = null
    @Volatile private var generation = 0L
    @Volatile private var canPlayOnDemand: Boolean? = null
    @Volatile private var userDisconnected = false

    private val imageCache = object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 24
    }

    // ------------------------------------------------------------------ connection

    override suspend fun connect(): DataResult<Unit> {
        userDisconnected = false
        reconnectJob?.cancel()
        return connectInternal(showAuthView = true)
    }

    override fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        scope.launch {
            mutex.withLock {
                generation++
                teardown()
                state.value = DISCONNECTED
            }
        }
    }

    private suspend fun connectInternal(showAuthView: Boolean): DataResult<Unit> = mutex.withLock {
        if (session != null && state.value in CONNECTED_STATES) return@withLock DataResult.Success(Unit, provenance())
        val clientId = secrets.get(SecretKey.SPOTIFY_CLIENT_ID)?.trim()?.takeIf { it.isNotEmpty() }
        if (clientId == null) {
            state.value = NOT_CONFIGURED
            return@withLock DataResult.Error(AppError.MissingApiKey(ApiService.SPOTIFY))
        }
        if (!remote.isSpotifyInstalled()) {
            state.value = SPOTIFY_NOT_INSTALLED
            return@withLock DataResult.Error(SpotifyFailure.NOT_INSTALLED.appError)
        }
        state.value = CONNECTING
        val gen = ++generation
        try {
            val s = withTimeoutOrNull(connectTimeoutMs) {
                remote.connect(clientId, REDIRECT_URI, showAuthView) { error -> onTerminated(gen, error) }
            }
            if (s == null) {
                state.value = DISCONNECTED
                return@withLock DataResult.Error(AppError.Timeout)
            }
            session = s
            state.value = CONNECTED
            startSessionJobs(s, gen)
            DataResult.Success(Unit, provenance())
        } catch (e: CancellationException) {
            if (state.value == CONNECTING) state.value = DISCONNECTED
            throw e
        } catch (t: Throwable) {
            val failure = SpotifyFailure.classify(t)
            state.value = failure.state
            DataResult.Error(failure.appError)
        }
    }

    private fun startSessionJobs(s: SpotifySession, gen: Long) {
        sessionJob?.cancel()
        sessionJob = scope.launch {
            launch {
                s.canPlayOnDemand()
                    .catch { e -> if (e !is CancellationException) onTerminated(gen, e) }
                    .collect { can ->
                        canPlayOnDemand = can
                        if (can && state.value == PREMIUM_REQUIRED) state.value = CONNECTED
                    }
            }
            var lookedUp: String? = null
            var lookupJob: Job? = null
            s.playerStates()
                .catch { e -> if (e !is CancellationException) onTerminated(gen, e) }
                .collect { st ->
                    val uri = st.track?.uri
                    // Keep the library flag while the same track keeps playing; never guess it for a new track.
                    player.update { prev -> st.copy(isSaved = if (uri != null && prev?.track?.uri == uri) prev.isSaved else null) }
                    if (uri != null && uri != lookedUp) {
                        lookedUp = uri
                        lookupJob?.cancel()
                        lookupJob = launch {
                            val result = runCatching { s.isInLibrary(uri) }.getOrNull()
                            player.update { cur -> if (cur?.track?.uri == uri) cur.copy(isSaved = result) else cur }
                        }
                    }
                }
        }
    }

    /** Called from SDK callbacks (any thread) when an established session fails. */
    private fun onTerminated(gen: Long, error: Throwable) {
        scope.launch {
            val failure = SpotifyFailure.classify(error)
            val stillCurrent = mutex.withLock {
                if (gen != generation) return@withLock false
                generation++
                teardown()
                state.value = failure.state
                true
            }
            if (stillCurrent && failure.reconnectable && !userDisconnected) scheduleReconnect()
        }
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            var attempt = 0
            while (attempt < maxReconnectAttempts) {
                hasCollectors.first { it } // idle (no attempts used) while nobody is interested
                delay(backoff.delayFor(attempt))
                if (userDisconnected) return@launch
                if (!hasCollectors.first()) continue
                attempt++
                val r = connectInternal(showAuthView = false)
                if (r is DataResult.Success) return@launch
                val failure = (r as DataResult.Error).error
                // Stop on errors a retry cannot fix (auth, not installed, missing client id).
                if (state.value != DISCONNECTED && failure != AppError.Timeout) return@launch
            }
        }
    }

    /** Must be called with [mutex] held. */
    private fun teardown() {
        sessionJob?.cancel()
        sessionJob = null
        session?.let { runCatching { it.disconnect() } }
        session = null
        canPlayOnDemand = null
        player.value = null
    }

    private suspend fun refreshIdleState() {
        val current = state.value
        if (current != DISCONNECTED && current != NOT_CONFIGURED && current != SPOTIFY_NOT_INSTALLED) return
        val configured = !secrets.get(SecretKey.SPOTIFY_CLIENT_ID).isNullOrBlank()
        val next = when {
            !configured -> NOT_CONFIGURED
            !remote.isSpotifyInstalled() -> SPOTIFY_NOT_INSTALLED
            else -> DISCONNECTED
        }
        state.compareAndSet(current, next)
    }

    // ------------------------------------------------------------------ commands

    private suspend inline fun command(block: (SpotifySession) -> Unit) {
        val s = session ?: return
        try {
            block(s)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            handleCommandError(t)
        }
    }

    private fun handleCommandError(t: Throwable) {
        val failure = SpotifyFailure.classify(t)
        if (failure.reconnectable) onTerminated(generation, t)
        // Other command failures (e.g. restriction violations) leave the connection as is; the next player state
        // from Spotify shows what actually happened.
    }

    override suspend fun play(uri: String) {
        val s = session ?: return
        if (canPlayOnDemand == false && uri.startsWith("spotify:track:")) {
            state.value = PREMIUM_REQUIRED
            return
        }
        try {
            s.play(uri)
            if (state.value == PREMIUM_REQUIRED) state.value = CONNECTED
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (canPlayOnDemand == false && !SpotifyFailure.classify(t).reconnectable) state.value = PREMIUM_REQUIRED else handleCommandError(t)
        }
    }

    override suspend fun resume() = command { it.resume() }
    override suspend fun pause() = command { it.pause() }
    override suspend fun skipNext() = command { it.skipNext() }
    override suspend fun skipPrevious() = command { it.skipPrevious() }
    override suspend fun seekTo(positionMs: Long) = command { it.seekTo(positionMs.coerceAtLeast(0)) }
    override suspend fun toggleShuffle() = command { it.toggleShuffle() }
    override suspend fun toggleRepeat() = command { it.toggleRepeat() }

    override suspend fun setSaved(trackUri: String, saved: Boolean) = command { s ->
        if (saved) s.addToLibrary(trackUri) else s.removeFromLibrary(trackUri)
        // Re-read instead of assuming the new value.
        val actual = runCatching { s.isInLibrary(trackUri) }.getOrNull()
        player.update { cur -> if (cur?.track?.uri == trackUri) cur.copy(isSaved = actual) else cur }
    }

    // ------------------------------------------------------------------ browse

    override suspend fun recommendedRoot(): DataResult<List<SpotifyContentItem>> = browse { it.recommendedItems() }

    override suspend fun children(item: SpotifyContentItem): DataResult<List<SpotifyContentItem>> =
        browse { it.childrenOf(item, offset = 0, limit = CHILDREN_PAGE) }

    private suspend fun browse(block: suspend (SpotifySession) -> List<SpotifyContentItem>): DataResult<List<SpotifyContentItem>> {
        val s = session ?: return DataResult.Error(notConnectedError())
        return try {
            DataResult.Success(block(s), provenance())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            handleCommandError(t)
            DataResult.Error(SpotifyFailure.classify(t).appError)
        }
    }

    private fun notConnectedError(): AppError = when (state.value) {
        NOT_CONFIGURED -> AppError.MissingApiKey(ApiService.SPOTIFY)
        SPOTIFY_NOT_INSTALLED -> SpotifyFailure.NOT_INSTALLED.appError
        AUTH_REQUIRED -> SpotifyFailure.AUTH_REQUIRED.appError
        else -> AppError.Unsupported("spotify_not_connected")
    }

    override suspend fun loadImage(imageUri: String): ByteArray? {
        synchronized(imageCache) { imageCache[imageUri] }?.let { return it }
        val s = session ?: return null
        val bytes = try {
            s.image(imageUri)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        } ?: return null
        synchronized(imageCache) { imageCache[imageUri] = bytes }
        return bytes
    }

    private fun provenance() = DataProvenance("Spotify", Instant.now())

    companion object {
        /** Must be registered in the Spotify Developer Dashboard for the user's client id (see API_SETUP.md). */
        const val REDIRECT_URI = "innovadrive://spotify-callback"
        private const val CHILDREN_PAGE = 50
        private val CONNECTED_STATES = setOf(CONNECTED, PREMIUM_REQUIRED)
    }
}
