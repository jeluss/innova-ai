package com.innova.drive.media

import android.content.Context
import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException

/** What to do after a playback error. Pure decision logic so it can be unit-tested. */
sealed interface RecoveryAction {
    /** Re-prepare after [delayMs]; the UI keeps showing "buffering" meanwhile. */
    data class Retry(val delayMs: Long, val seekToLiveEdge: Boolean) : RecoveryAction
    /** Paused live stream dropped: go quietly idle, reconnect on the next play. */
    data object IdleQuietly : RecoveryAction
    /** Give up and show [PlaybackErrors.userMessage] on the media card. */
    data object Fail : RecoveryAction
}

object RetryPolicy {
    /** Live radio streams are retried this many times before surfacing an error. */
    const val MAX_LIVE_ATTEMPTS = 5

    private val NON_RETRYABLE = setOf(
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
    )

    /**
     * @param attempt retries already performed for the current item (0 for the first error).
     * @param backoffDelayMs delay supplier (core:common Backoff).
     */
    fun decide(
        errorCode: Int,
        isLive: Boolean,
        playWhenReady: Boolean,
        attempt: Int,
        backoffDelayMs: (Int) -> Long,
    ): RecoveryAction {
        if (!isLive) return RecoveryAction.Fail
        if (errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            // Not a failure of the stream: jump back to the live edge immediately.
            return RecoveryAction.Retry(delayMs = 0L, seekToLiveEdge = true)
        }
        if (!playWhenReady) return RecoveryAction.IdleQuietly
        if (errorCode in NON_RETRYABLE) return RecoveryAction.Fail
        if (attempt >= MAX_LIVE_ATTEMPTS) return RecoveryAction.Fail
        return RecoveryAction.Retry(delayMs = backoffDelayMs(attempt), seekToLiveEdge = false)
    }
}

/** Maps Media3 errors to short Turkish messages for the AA media card / phone UI. */
object PlaybackErrors {
    /** Custom code for "stream connected but sent no data for too long". */
    const val ERROR_CODE_STALLED = PlaybackException.CUSTOM_ERROR_CODE_BASE + 1

    @StringRes
    fun messageRes(errorCode: Int): Int = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_TIMEOUT,
        -> R.string.playback_error_network
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        -> R.string.playback_error_http
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        -> R.string.playback_error_not_found
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        -> R.string.playback_error_format
        ERROR_CODE_STALLED -> R.string.playback_error_stalled
        else -> R.string.playback_error_generic
    }

    fun userMessage(context: Context, errorCode: Int, liveAttempts: Int? = null): String {
        val base = context.getString(messageRes(errorCode))
        return if (liveAttempts != null && liveAttempts > 0) {
            context.getString(R.string.playback_error_live_gave_up, liveAttempts, base)
        } else {
            base
        }
    }

    /** Wraps [cause] with a user-readable message while keeping its error code (AA maps codes). */
    fun userFacing(context: Context, cause: PlaybackException, liveAttempts: Int? = null): PlaybackException =
        PlaybackException(userMessage(context, cause.errorCode, liveAttempts), cause, cause.errorCode)
}
