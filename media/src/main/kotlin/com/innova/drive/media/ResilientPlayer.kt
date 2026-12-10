package com.innova.drive.media

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import com.innova.drive.core.common.Backoff

/**
 * Player handed to the media session. Wraps the single ExoPlayer and makes live radio resilient:
 *
 * - a dropped live stream is re-prepared with exponential backoff ([Backoff]) up to
 *   [RetryPolicy.MAX_LIVE_ATTEMPTS] times while controllers (Android Auto) keep seeing "buffering";
 * - a stream that buffers without data for [STALL_TIMEOUT_MS] is treated as failed and retried;
 * - after the last attempt a user-readable Turkish [PlaybackException] is surfaced — never an
 *   endless spinner;
 * - a paused live stream that drops goes quietly idle and reconnects on the next play;
 * - a live stream resumed after a pause of [LIVE_EDGE_AFTER_PAUSE_MS] or more jumps back to the live edge
 *   (HLS) / reconnects (Icecast/Shoutcast) instead of playing minutes-old buffered audio;
 * - the station's ICY `StreamTitle` ("Sanatçı - Şarkı") is shown as the title on the media card ([IcyTitleTracker]).
 */
@UnstableApi
class ResilientPlayer private constructor(
    private val exo: Player,
    private val recovery: StreamRecovery,
    private val icy: IcyTitleTracker,
    private val isLive: (MediaItem?) -> Boolean,
    private val clock: () -> Long,
) : ForwardingSimpleBasePlayer(exo) {

    private var pausedAtMs: Long? = null

    init {
        recovery.onModeChanged = { invalidateState() }
        icy.onChanged = { invalidateState() }
    }

    override fun getState(): State = icy.overlay(recovery.transform(super.getState()), exo.currentMediaItem)

    /** Song title currently shown from the stream (ICY), or null. */
    val streamTitle: String? get() = icy.title

    override fun handlePrepare(): ListenableFuture<*> {
        recovery.reset()
        return super.handlePrepare()
    }

    override fun handleStop(): ListenableFuture<*> {
        recovery.reset()
        return super.handleStop()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        recovery.reset()
        pausedAtMs = null
        return super.handleSetMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) {
            val pausedFor = pausedAtMs?.let { clock() - it }
            pausedAtMs = null
            if (recovery.needsReconnectOnPlay()) {
                recovery.reset()
                exo.prepare()
            } else if (pausedFor != null && pausedFor >= LIVE_EDGE_AFTER_PAUSE_MS && isLive(exo.currentMediaItem) &&
                exo.playbackState != Player.STATE_IDLE
            ) {
                // Radio is "live": after a long pause play what is on air now, not the stale buffer.
                icy.clear()
                exo.seekToDefaultPosition()
            }
        } else {
            if (isLive(exo.currentMediaItem)) pausedAtMs = clock()
            recovery.onPausedByUser()
        }
        return super.handleSetPlayWhenReady(playWhenReady)
    }

    override fun handleRelease(): ListenableFuture<*> {
        recovery.release()
        exo.removeListener(icy)
        return super.handleRelease()
    }

    companion object {
        const val STALL_TIMEOUT_MS = 30_000L
        const val STABLE_PLAYBACK_MS = 30_000L
        const val LIVE_EDGE_AFTER_PAUSE_MS = 30_000L

        /**
         * The recovery listener is registered on [exo] *before* the forwarding player subscribes, so
         * the masked state is already in place when the session is notified of the error.
         */
        fun wrap(
            context: Context,
            exo: Player,
            isLive: (MediaItem?) -> Boolean,
            backoff: Backoff = Backoff(baseDelayMs = 1_000, maxDelayMs = 15_000),
            clock: () -> Long = SystemClock::elapsedRealtime,
        ): ResilientPlayer {
            val recovery = StreamRecovery(context.applicationContext, exo, isLive, backoff)
            exo.addListener(recovery)
            val icy = IcyTitleTracker(isLive, currentItem = { exo.currentMediaItem })
            exo.addListener(icy)
            return ResilientPlayer(exo, recovery, icy, isLive, clock)
        }
    }
}

@UnstableApi
internal class StreamRecovery(
    private val context: Context,
    private val exo: Player,
    private val isLive: (MediaItem?) -> Boolean,
    private val backoff: Backoff,
) : Player.Listener {

    enum class Mode { NORMAL, RETRYING, IDLE_QUIETLY, FAILED }

    var onModeChanged: () -> Unit = {}
    var mode: Mode = Mode.NORMAL
        private set
    private var attempts = 0
    private var failedError: PlaybackException? = null
    private val handler = Handler(exo.applicationLooper)

    private val retryRunnable = Runnable {
        if (mode == Mode.RETRYING) {
            if (pendingSeekToLiveEdge) exo.seekToDefaultPosition()
            pendingSeekToLiveEdge = false
            exo.prepare()
        }
    }
    private var pendingSeekToLiveEdge = false

    private val stallRunnable = Runnable {
        if (exo.playbackState == Player.STATE_BUFFERING && exo.playWhenReady && isLive(exo.currentMediaItem)) {
            // Decide (and mask) first so controllers never observe a bare IDLE in between.
            handleError(PlaybackException(null, null, PlaybackErrors.ERROR_CODE_STALLED))
            exo.stop()
        }
    }

    private val stableRunnable = Runnable { attempts = 0 }

    override fun onPlayerError(error: PlaybackException) = handleError(error)

    private fun handleError(error: PlaybackException) {
        handler.removeCallbacks(stallRunnable)
        handler.removeCallbacks(stableRunnable)
        val live = isLive(exo.currentMediaItem)
        when (val action = RetryPolicy.decide(error.errorCode, live, exo.playWhenReady, attempts, backoff::delayFor)) {
            is RecoveryAction.Retry -> {
                if (!action.seekToLiveEdge) attempts++
                pendingSeekToLiveEdge = action.seekToLiveEdge
                setMode(Mode.RETRYING)
                handler.removeCallbacks(retryRunnable)
                handler.postDelayed(retryRunnable, action.delayMs)
            }
            RecoveryAction.IdleQuietly -> setMode(Mode.IDLE_QUIETLY)
            RecoveryAction.Fail -> {
                failedError = PlaybackErrors.userFacing(context, error, liveAttempts = if (live) attempts else null)
                setMode(Mode.FAILED)
            }
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        handler.removeCallbacks(stallRunnable)
        handler.removeCallbacks(stableRunnable)
        when (playbackState) {
            Player.STATE_READY -> {
                if (mode != Mode.NORMAL) setMode(Mode.NORMAL)
                // Only a connection that stays up resets the attempt counter (no connect/drop loops).
                handler.postDelayed(stableRunnable, ResilientPlayer.STABLE_PLAYBACK_MS)
            }
            Player.STATE_BUFFERING -> {
                if (mode == Mode.FAILED || mode == Mode.IDLE_QUIETLY) setMode(Mode.NORMAL)
                if (exo.playWhenReady && isLive(exo.currentMediaItem)) {
                    handler.postDelayed(stallRunnable, ResilientPlayer.STALL_TIMEOUT_MS)
                }
            }
            else -> Unit
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) reset()
    }

    fun needsReconnectOnPlay(): Boolean =
        (mode != Mode.NORMAL || exo.playerError != null) && exo.playbackState == Player.STATE_IDLE &&
            exo.mediaItemCount > 0

    fun onPausedByUser() {
        if (mode == Mode.RETRYING) {
            handler.removeCallbacks(retryRunnable)
            setMode(Mode.IDLE_QUIETLY)
        }
    }

    fun reset() {
        handler.removeCallbacks(retryRunnable)
        handler.removeCallbacks(stallRunnable)
        handler.removeCallbacks(stableRunnable)
        attempts = 0
        failedError = null
        pendingSeekToLiveEdge = false
        setMode(Mode.NORMAL)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        exo.removeListener(this)
    }

    private fun setMode(newMode: Mode) {
        if (newMode == mode) return
        mode = newMode
        if (newMode != Mode.FAILED) failedError = null
        onModeChanged()
    }

    fun transform(state: androidx.media3.common.SimpleBasePlayer.State): androidx.media3.common.SimpleBasePlayer.State =
        when (mode) {
            Mode.NORMAL -> state
            Mode.RETRYING ->
                if (state.timeline.isEmpty) {
                    state
                } else {
                    state.buildUpon()
                        .setPlaybackState(Player.STATE_BUFFERING)
                        .setPlayerError(null)
                        .setIsLoading(true)
                        .build()
                }
            Mode.IDLE_QUIETLY ->
                if (state.playbackState == Player.STATE_IDLE) state.buildUpon().setPlayerError(null).build() else state
            Mode.FAILED ->
                if (state.playbackState == Player.STATE_IDLE) state.buildUpon().setPlayerError(failedError).build() else state
        }
}
