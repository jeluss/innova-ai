package com.innova.drive.data.spotify

import android.content.Context
import android.graphics.Bitmap
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.core.model.SpotifyTrack
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.ContentApi
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.client.CallResult
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.Image
import com.spotify.protocol.types.ImageUri
import com.spotify.protocol.types.ListItem
import com.spotify.protocol.types.PlayerState
import com.spotify.protocol.types.Repeat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Production [SpotifyRemote] backed by the official Spotify App Remote SDK 0.8.0.
 * The SDK expects to be driven from the main thread and delivers its callbacks there; every call here is
 * dispatched to [Dispatchers.Main]. Subscriptions are cancelled when their Flow collector goes away.
 */
@Singleton
class SdkSpotifyRemote @Inject constructor(@ApplicationContext private val context: Context) : SpotifyRemote {

    override fun isSpotifyInstalled(): Boolean = runCatching { SpotifyAppRemote.isSpotifyInstalled(context) }.getOrDefault(false)

    override suspend fun connect(
        clientId: String,
        redirectUri: String,
        showAuthView: Boolean,
        onTerminated: (Throwable) -> Unit,
    ): SpotifySession = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { cont ->
            val connected = AtomicBoolean(false)
            val terminated = AtomicBoolean(false)
            val params = ConnectionParams.Builder(clientId)
                .setRedirectUri(redirectUri)
                .showAuthView(showAuthView)
                .build()
            SpotifyAppRemote.connect(
                context,
                params,
                object : Connector.ConnectionListener {
                    override fun onConnected(remote: SpotifyAppRemote) {
                        connected.set(true)
                        if (cont.isActive) {
                            cont.resume(SdkSession(remote))
                        } else {
                            // The caller gave up (cancelled/timed out) before Spotify answered: do not leak the connection.
                            SpotifyAppRemote.disconnect(remote)
                        }
                    }

                    override fun onFailure(error: Throwable) {
                        if (!connected.get()) {
                            if (cont.isActive) cont.resumeWithException(error)
                        } else if (terminated.compareAndSet(false, true)) {
                            onTerminated(error)
                        }
                    }
                },
            )
        }
    }

    private inner class SdkSession(private val remote: SpotifyAppRemote) : SpotifySession {

        override fun playerStates(): Flow<SpotifyPlayerState> =
            subscriptionFlow({ remote.playerApi.subscribeToPlayerState() }) { SpotifySdkMapper.playerState(it) }

        override fun canPlayOnDemand(): Flow<Boolean> =
            subscriptionFlow({ remote.userApi.subscribeToCapabilities() }) { it.canPlayOnDemand }

        override suspend fun play(uri: String) = main { remote.playerApi.play(uri).awaitCallback() }.let { }
        override suspend fun resume() = main { remote.playerApi.resume().awaitCallback() }.let { }
        override suspend fun pause() = main { remote.playerApi.pause().awaitCallback() }.let { }
        override suspend fun skipNext() = main { remote.playerApi.skipNext().awaitCallback() }.let { }
        override suspend fun skipPrevious() = main { remote.playerApi.skipPrevious().awaitCallback() }.let { }
        override suspend fun seekTo(positionMs: Long) = main { remote.playerApi.seekTo(positionMs).awaitCallback() }.let { }
        override suspend fun toggleShuffle() = main { remote.playerApi.toggleShuffle().awaitCallback() }.let { }
        override suspend fun toggleRepeat() = main { remote.playerApi.toggleRepeat().awaitCallback() }.let { }

        override suspend fun isInLibrary(uri: String): Boolean? = main {
            val state = remote.userApi.getLibraryState(uri).awaitCallback()
            if (state.canAdd || state.isAdded) state.isAdded else null
        }

        override suspend fun addToLibrary(uri: String) = main { remote.userApi.addToLibrary(uri).awaitCallback() }.let { }
        override suspend fun removeFromLibrary(uri: String) = main { remote.userApi.removeFromLibrary(uri).awaitCallback() }.let { }

        override suspend fun recommendedItems(): List<SpotifyContentItem> = main {
            remote.contentApi.getRecommendedContentItems(ContentApi.ContentType.AUTOMOTIVE).awaitCallback()
        }.items.orEmpty().mapNotNull(SpotifySdkMapper::contentItem)

        override suspend fun childrenOf(item: SpotifyContentItem, offset: Int, limit: Int): List<SpotifyContentItem> = main {
            remote.contentApi.getChildrenOfItem(SpotifySdkMapper.listItem(item), limit, offset).awaitCallback()
        }.items.orEmpty().mapNotNull(SpotifySdkMapper::contentItem)

        override suspend fun image(imageUri: String): ByteArray? {
            val bitmap = main { remote.imagesApi.getImage(ImageUri(imageUri), Image.Dimension.MEDIUM).awaitCallback() } ?: return null
            return withContext(Dispatchers.Default) {
                ByteArrayOutputStream().use { out ->
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) out.toByteArray() else null
                }
            }
        }

        override fun disconnect() {
            // Must run on the main thread; post if called elsewhere.
            val looper = android.os.Looper.getMainLooper()
            if (android.os.Looper.myLooper() == looper) {
                SpotifyAppRemote.disconnect(remote)
            } else {
                android.os.Handler(looper).post { SpotifyAppRemote.disconnect(remote) }
            }
        }
    }

    private suspend fun <T> main(block: suspend () -> T): T = withContext(Dispatchers.Main.immediate) { block() }

    private suspend fun <T> CallResult<T>.awaitCallback(): T = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        setResultCallback { value -> if (cont.isActive) cont.resume(value) }
        setErrorCallback { error -> if (cont.isActive) cont.resumeWithException(error) }
    }

    /** The subscription is created on the main thread when collection starts and cancelled when it stops. */
    private fun <T, R> subscriptionFlow(subscribe: () -> Subscription<T>, map: (T) -> R): Flow<R> = callbackFlow {
        val subscription = subscribe()
        subscription.setEventCallback { event -> if (event != null) trySend(map(event)) }
        subscription.setErrorCallback { error -> close(error) }
        awaitClose { runCatching { subscription.cancel() } }
    }.flowOn(Dispatchers.Main.immediate)
}

/** Pure SDK type → domain model mapping (unit tested with real SDK value classes). */
internal object SpotifySdkMapper {

    fun playerState(ps: PlayerState): SpotifyPlayerState {
        val options = ps.playbackOptions
        val restrictions = ps.playbackRestrictions
        return SpotifyPlayerState(
            track = ps.track?.let { t ->
                val uri = t.uri ?: return@let null
                val artists = t.artists?.mapNotNull { it?.name?.takeIf(String::isNotBlank) }.orEmpty()
                SpotifyTrack(
                    uri = uri,
                    name = t.name.orEmpty(),
                    artist = if (artists.isNotEmpty()) artists.joinToString(", ") else t.artist?.name.orEmpty(),
                    album = t.album?.name.orEmpty(),
                    durationMs = t.duration,
                    imageUri = t.imageUri?.raw?.takeIf(String::isNotBlank),
                )
            },
            isPaused = ps.isPaused,
            positionMs = ps.playbackPosition,
            shuffle = options?.isShuffling ?: false,
            repeatMode = options?.repeatMode ?: Repeat.OFF,
            // Unknown restrictions: report "cannot skip" rather than inventing an ability.
            canSkipNext = restrictions?.canSkipNext ?: false,
            canSkipPrev = restrictions?.canSkipPrev ?: false,
            isSaved = null,
        )
    }

    fun contentItem(item: ListItem?): SpotifyContentItem? {
        item ?: return null
        val uri = item.uri ?: return null
        return SpotifyContentItem(
            id = item.id ?: uri,
            uri = uri,
            title = item.title.orEmpty(),
            subtitle = item.subtitle?.takeIf(String::isNotBlank),
            imageUri = item.imageUri?.raw?.takeIf(String::isNotBlank),
            playable = item.playable,
            hasChildren = item.hasChildren,
        )
    }

    fun listItem(item: SpotifyContentItem): ListItem =
        ListItem(item.id, item.uri, item.imageUri?.let(::ImageUri), item.title, item.subtitle, item.playable, item.hasChildren)
}
