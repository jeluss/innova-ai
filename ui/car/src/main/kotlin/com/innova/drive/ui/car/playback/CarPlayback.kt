package com.innova.drive.ui.car.playback

import com.innova.drive.ui.car.ui.StreamError

import com.innova.drive.core.design.components.RepeatState
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.RadioStation
import kotlinx.coroutines.flow.StateFlow

/**
 * Media id scheme shared with `InnovaMediaService` (`:media`). The service resolves these ids in
 * `MediaSession.Callback.onAddMediaItems` / `onSetMediaItems`:
 *
 * - `radio:station:<stationId>` — Radio Browser `stationuuid` (or user-defined station id). The stream URL is
 *   also provided as `localConfiguration.uri` / `requestMetadata.mediaUri` (accepted from our own package).
 * - `local:item:<contentUri>` — a SAF `content://` document URI from `LocalMediaRepository`.
 *
 * These match `com.innova.drive.media.MediaIds` (STATION_PREFIX / LOCAL_ITEM_PREFIX) in `:media`, which this
 * module must not depend on. The service records recents and reports Radio Browser clicks itself.
 */
object MediaIds {
    const val RADIO_PREFIX = "radio:station:"
    const val LOCAL_PREFIX = "local:item:"

    fun radio(stationId: String): String = RADIO_PREFIX + stationId
    fun local(uri: String): String = LOCAL_PREFIX + uri

    fun radioStationId(mediaId: String?): String? = mediaId?.takeIf { it.startsWith(RADIO_PREFIX) }?.removePrefix(RADIO_PREFIX)
    fun localUri(mediaId: String?): String? = mediaId?.takeIf { it.startsWith(LOCAL_PREFIX) }?.removePrefix(LOCAL_PREFIX)
    fun isRadio(mediaId: String?): Boolean = mediaId?.startsWith(RADIO_PREFIX) == true
}

/** What the car UI shows about the media session's player. Never invented: all fields come from the session. */
data class PlaybackUiState(
    /** Controller connected to InnovaMediaService. */
    val connected: Boolean = false,
    /** Connecting failed (service missing / refused). */
    val unavailable: Boolean = false,
    val mediaId: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val album: String? = null,
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    /** <= 0 when unknown (live radio). */
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatState = RepeatState.OFF,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
    /** Media3 `PlaybackException.errorCodeName` of the last error, if any (diagnostics only — never shown raw). */
    val errorCode: String? = null,
    /** Classified last error, shown to the user as clear Turkish text (see `streamErrorMessage`). */
    val error: StreamError? = null,
) {
    val hasMedia: Boolean get() = mediaId != null
    val isLive: Boolean get() = MediaIds.isRadio(mediaId) || durationMs <= 0
}

/** Commands the car UI sends to the media session. Implemented with a Media3 `MediaController`. */
interface CarPlayback {
    val state: StateFlow<PlaybackUiState>

    /** Plays [station]; [queue] (containing it) enables next/previous station from the steering wheel. */
    fun playRadio(station: RadioStation, queue: List<RadioStation> = listOf(station))
    fun playLocal(items: List<LocalMediaItem>, startIndex: Int)
    fun togglePlayPause()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun toggleShuffle()
    fun cycleRepeat()
    fun release()
}

fun RepeatState.next(): RepeatState = when (this) {
    RepeatState.OFF -> RepeatState.ALL
    RepeatState.ALL -> RepeatState.ONE
    RepeatState.ONE -> RepeatState.OFF
}
