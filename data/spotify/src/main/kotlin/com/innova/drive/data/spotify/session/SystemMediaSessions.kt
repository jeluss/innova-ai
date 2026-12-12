package com.innova.drive.data.spotify.session

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keyless "now playing" + transport controls for Spotify or any other music app, through the platform
 * `MediaSessionManager` (official API). Needs the user to enable [MediaSessionListenerService] in system settings.
 * Every value comes from the other app's session; nothing is invented or kept after the session goes away.
 */
@Singleton
class SystemMediaSessions @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope scope: CoroutineScope,
) : ExternalMediaController {

    private val component = ComponentName(context, MediaSessionListenerService::class.java)
    private val accessState = MutableStateFlow(checkAccess())

    /** Controller currently shown (main thread only). */
    @Volatile private var active: MediaController? = null

    init {
        scope.launch { MediaSessionListenerService.connectionEvents.collect { refreshAccess() } }
    }

    override val listenerComponent: String = component.flattenToString()

    override val access: Flow<MediaSessionAccess> = accessState.onStart { refreshAccess() }

    override fun refreshAccess() {
        accessState.value = checkAccess()
    }

    private fun checkAccess(): MediaSessionAccess =
        if (context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)) MediaSessionAccess.GRANTED
        else MediaSessionAccess.NOT_GRANTED

    override val nowPlaying: Flow<ExternalPlayback?> = accessState
        .flatMapLatest { if (it == MediaSessionAccess.GRANTED) sessions() else flowOf(null) }
        .distinctUntilChanged()

    private fun sessions(): Flow<ExternalPlayback?> = callbackFlow {
        val manager = context.getSystemService(MediaSessionManager::class.java)
        if (manager == null) {
            send(null)
            awaitClose { }
            return@callbackFlow
        }
        val handler = Handler(Looper.getMainLooper())
        val callbacks = HashMap<MediaController, MediaController.Callback>()

        fun publish() {
            val chosen = SessionPicker.pick(callbacks.keys.toList(), ownPackage = context.packageName)
            active = chosen
            trySend(chosen?.let { snapshot(it) })
        }

        fun rebind(list: List<MediaController>) {
            callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
            callbacks.clear()
            for (c in list) {
                if (c.packageName == context.packageName) continue
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
                    override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
                    override fun onSessionDestroyed() = rebind(callbacks.keys.filter { it != c })
                }
                c.registerCallback(cb, handler)
                callbacks[c] = cb
            }
            publish()
        }

        val listener = MediaSessionManager.OnActiveSessionsChangedListener { list -> rebind(list.orEmpty()) }
        try {
            manager.addOnActiveSessionsChangedListener(listener, component, handler)
            rebind(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            // Access was revoked in system settings.
            accessState.value = MediaSessionAccess.NOT_GRANTED
            trySend(null)
        }
        awaitClose {
            runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
            callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
            callbacks.clear()
            active = null
        }
    }.flowOn(Dispatchers.Main.immediate)

    private fun snapshot(c: MediaController): ExternalPlayback =
        SessionMapping.toPlayback(c.packageName, appLabel(c.packageName), c.metadata, c.playbackState, SystemClock.elapsedRealtime())

    private val labels = HashMap<String, String?>()

    private fun appLabel(pkg: String): String? = labels.getOrPut(pkg) {
        runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()
    }

    /** Last encoded artwork, keyed by the source bitmap: repeated calls for the same track cost nothing. */
    @Volatile private var artworkCache: Pair<Bitmap, ByteArray>? = null

    override suspend fun artwork(): ByteArray? {
        val bitmap = withContext(Dispatchers.Main.immediate) { active?.metadata?.let(SessionMapping::artworkBitmap) } ?: return null
        artworkCache?.let { (src, bytes) -> if (src === bitmap) return bytes }
        return withContext(Dispatchers.Default) {
            runCatching {
                // Apps hand over full-size covers (often 1000+ px); the car and phone show them at ≤ 384 px.
                val longest = maxOf(bitmap.width, bitmap.height)
                val scaled = if (longest > MAX_ARTWORK_PX) {
                    val f = MAX_ARTWORK_PX.toFloat() / longest
                    Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).toInt().coerceAtLeast(1), (bitmap.height * f).toInt().coerceAtLeast(1), true)
                } else {
                    bitmap
                }
                ByteArrayOutputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    out.toByteArray()
                }.also { artworkCache = bitmap to it }
            }.getOrNull()
        }
    }

    override suspend fun playPause() = control { c ->
        val state = c.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) c.transportControls.pause() else c.transportControls.play()
    }

    override suspend fun skipNext() = control { it.transportControls.skipToNext() }
    override suspend fun skipPrevious() = control { it.transportControls.skipToPrevious() }

    private suspend fun control(block: (MediaController) -> Unit) = withContext(Dispatchers.Main.immediate) {
        val c = active ?: return@withContext
        runCatching { block(c) }
        Unit
    }

    private companion object {
        const val MAX_ARTWORK_PX = 384
    }
}

/** Which of several active sessions to show. Pure so it can be unit tested. */
internal object SessionPicker {
    const val SPOTIFY = "com.spotify.music"

    data class Candidate<T>(val item: T, val packageName: String, val playing: Boolean, val hasMetadata: Boolean)

    /** Playing sessions first (Spotify preferred among them), then a paused Spotify session, then any with metadata. */
    fun <T> pickFrom(candidates: List<Candidate<T>>, ownPackage: String): T? {
        val others = candidates.filter { it.packageName != ownPackage }
        val playing = others.filter { it.playing }
        return (playing.firstOrNull { it.packageName == SPOTIFY } ?: playing.firstOrNull()
            ?: others.firstOrNull { it.packageName == SPOTIFY && it.hasMetadata } ?: others.firstOrNull { it.hasMetadata })?.item
    }

    fun pick(controllers: List<MediaController>, ownPackage: String): MediaController? = pickFrom(
        controllers.map { c ->
            Candidate(c, c.packageName, SessionMapping.isPlaying(c.playbackState), c.metadata != null)
        },
        ownPackage,
    )
}

/** Maps framework session objects to [ExternalPlayback]. Only values the session reports; nothing filled in. */
internal object SessionMapping {

    fun isPlaying(state: PlaybackState?): Boolean =
        state?.state == PlaybackState.STATE_PLAYING || state?.state == PlaybackState.STATE_BUFFERING

    fun toPlayback(pkg: String, appName: String?, metadata: MediaMetadata?, state: PlaybackState?, nowElapsed: Long): ExternalPlayback {
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.takeIf { it.isNotBlank() }
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }
        val actions = state?.actions ?: 0L
        val playing = isPlaying(state)
        val position = state?.position?.takeIf { it >= 0 }?.let { base ->
            if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
                val advanced = base + ((nowElapsed - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
                if (duration != null) advanced.coerceIn(0, duration) else advanced.coerceAtLeast(0)
            } else {
                base
            }
        }
        val art = metadata?.let(::artworkBitmap)
        return ExternalPlayback(
            packageName = pkg,
            appName = appName,
            title = title,
            artist = artist,
            album = album,
            durationMs = duration,
            positionMs = position,
            isPlaying = playing,
            canPlayPause = actions and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE) != 0L,
            canSkipNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            canSkipPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
            artworkKey = art?.let { "$pkg|${title.orEmpty()}|${it.generationId}|${it.width}x${it.height}" },
        )
    }

    fun artworkBitmap(metadata: MediaMetadata): Bitmap? =
        metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
}
