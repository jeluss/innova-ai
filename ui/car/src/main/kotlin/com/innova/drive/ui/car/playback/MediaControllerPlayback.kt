package com.innova.drive.ui.car.playback

import com.innova.drive.ui.car.ui.StreamErrors

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.innova.drive.core.design.components.RepeatState
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.RadioStation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * [CarPlayback] backed by a Media3 [MediaController] connected to `InnovaMediaService` by component name.
 * No compile-time dependency on `:media`. Must be created and released on the main thread.
 */
class MediaControllerPlayback(
    context: Context,
    private val scope: CoroutineScope,
) : CarPlayback {

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(PlaybackUiState())
    override val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var pending: ((MediaController) -> Unit)? = null
    private var released = false
    private var positionJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
    }

    private val future: ListenableFuture<MediaController> = MediaController.Builder(
        appContext,
        SessionToken(appContext, ComponentName(appContext.packageName, SERVICE_CLASS)),
    ).buildAsync()

    init {
        future.addListener(
            {
                val c = runCatching { future.get() }.getOrNull()
                when {
                    c == null -> _state.update { it.copy(connected = false, unavailable = true) }
                    released -> c.release()
                    else -> {
                        controller = c
                        c.addListener(listener)
                        publish(c)
                        pending?.invoke(c)
                        pending = null
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    private fun run(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending = block
    }

    private fun publish(player: Player) {
        val md = player.mediaMetadata
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        _state.value = PlaybackUiState(
            connected = true,
            mediaId = player.currentMediaItem?.mediaId,
            title = (md.title ?: md.displayTitle ?: md.station)?.toString(),
            subtitle = (md.artist ?: md.subtitle ?: md.albumArtist)?.toString(),
            album = (md.albumTitle ?: md.station)?.toString(),
            artworkUri = md.artworkUri?.toString(),
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = duration,
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatState.ONE
                Player.REPEAT_MODE_ALL -> RepeatState.ALL
                else -> RepeatState.OFF
            },
            canSkipPrevious = player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS),
            canSkipNext = player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT),
            errorCode = player.playerError?.errorCodeName,
            error = player.playerError?.let { runCatching { StreamErrors.from(it) }.getOrNull() },
        )
        if (player.isPlaying) startPositionUpdates() else stopPositionUpdates()
    }

    private fun startPositionUpdates() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                delay(POSITION_INTERVAL_MS)
                val c = controller ?: break
                _state.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0)) }
            }
        }
    }

    private fun stopPositionUpdates() {
        positionJob?.cancel()
        positionJob = null
    }

    override fun playRadio(station: RadioStation, queue: List<RadioStation>) {
        val list = if (queue.any { it.id == station.id }) queue else listOf(station)
        val items = list.map(::radioItem)
        val index = list.indexOfFirst { it.id == station.id }.coerceAtLeast(0)
        run { c ->
            c.setMediaItems(items, index, C.TIME_UNSET)
            c.prepare()
            c.play()
        }
    }

    override fun playLocal(items: List<LocalMediaItem>, startIndex: Int) {
        if (items.isEmpty()) return
        val mediaItems = items.map(::localItem)
        run { c ->
            c.setMediaItems(mediaItems, startIndex.coerceIn(0, mediaItems.lastIndex), C.TIME_UNSET)
            c.prepare()
            c.play()
        }
    }

    override fun togglePlayPause() = run { c ->
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    override fun pause() = run { it.pause() }
    override fun next() = run { it.seekToNext() }
    override fun previous() = run { it.seekToPrevious() }
    override fun seekTo(positionMs: Long) = run { it.seekTo(positionMs) }
    override fun toggleShuffle() = run { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    override fun cycleRepeat() = run { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    override fun release() {
        released = true
        pending = null
        stopPositionUpdates()
        controller?.removeListener(listener)
        controller = null
        MediaController.releaseFuture(future)
    }

    companion object {
        /** Fully-qualified class of the media session service in `:media` (by name only, no compile dependency). */
        const val SERVICE_CLASS = "com.innova.drive.media.InnovaMediaService"
        private const val POSITION_INTERVAL_MS = 1_000L

        fun radioItem(station: RadioStation): MediaItem {
            val stream = Uri.parse(station.streamUrl)
            val subtitle = station.tags.take(3).joinToString(" • ").ifBlank { null }
            return MediaItem.Builder()
                .setMediaId(MediaIds.radio(station.id))
                .setUri(stream)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(stream).build())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(station.name)
                        .setStation(station.name)
                        .setSubtitle(subtitle)
                        .setArtworkUri(station.faviconUrl?.let(Uri::parse))
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                        .build(),
                )
                .build()
        }

        fun localItem(item: LocalMediaItem): MediaItem {
            val uri = Uri.parse(item.uri)
            return MediaItem.Builder()
                .setMediaId(MediaIds.local(item.uri))
                .setUri(uri)
                .setMimeType(item.mimeType)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(item.title)
                        .setArtist(item.artist)
                        .setAlbumTitle(item.album)
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                        .build(),
                )
                .build()
        }
    }
}
