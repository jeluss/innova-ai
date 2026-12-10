package com.innova.drive.ui.car.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.MessageView
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.ui.car.R

/** Why a live/video stream could not be played, as far as the player can tell. */
enum class StreamFailure {
    /** HTTP 401/403/451: access refused, typically a Turkey-only (geo) restriction. */
    FORBIDDEN,

    /** HTTP 404/410: the stream address no longer exists. */
    NOT_FOUND,

    /** TLS handshake/certificate failure on the stream server (never bypassed). */
    TLS,

    /** No connection or timeout. Retried. */
    NETWORK,

    /** Container/codec not supported or playlist malformed. */
    FORMAT,
    OTHER,
}

data class StreamError(val kind: StreamFailure, val httpCode: Int? = null) {
    /** Retrying cannot help (the server refuses or the address is gone): show the message at once. */
    val permanent: Boolean get() = kind == StreamFailure.FORBIDDEN || kind == StreamFailure.NOT_FOUND || kind == StreamFailure.TLS || kind == StreamFailure.FORMAT
}

object StreamErrors {
    /** Pure classification (unit tested). */
    fun classify(errorCode: Int, httpCode: Int?, tlsFailure: Boolean): StreamError = when {
        httpCode == 401 || httpCode == 403 || httpCode == 451 -> StreamError(StreamFailure.FORBIDDEN, httpCode)
        httpCode == 404 || httpCode == 410 -> StreamError(StreamFailure.NOT_FOUND, httpCode)
        tlsFailure -> StreamError(StreamFailure.TLS)
        httpCode != null -> StreamError(StreamFailure.OTHER, httpCode)
        // Through a MediaController the cause chain is lost; the error code still tells 404 / permission apart.
        errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> StreamError(StreamFailure.NOT_FOUND)
        errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> StreamError(StreamFailure.FORBIDDEN)
        errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> StreamError(StreamFailure.NETWORK)
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
            errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> StreamError(StreamFailure.FORMAT)
        else -> StreamError(StreamFailure.OTHER)
    }

    fun from(e: PlaybackException): StreamError {
        var http: Int? = null
        var tls = false
        var c: Throwable? = e
        var depth = 0
        while (c != null && depth < 8) {
            if (c is HttpDataSource.InvalidResponseCodeException) http = c.responseCode
            if (c is javax.net.ssl.SSLException) tls = true
            c = c.cause
            depth++
        }
        return classify(e.errorCode, http, tls)
    }
}

/** Clear Turkish explanation of a failed stream. */
@Composable
fun streamErrorMessage(error: StreamError?): String = when (error?.kind) {
    // Never invent an HTTP code: without one, the code-less wording is used.
    StreamFailure.FORBIDDEN -> error.httpCode?.let { stringResource(R.string.car_stream_error_forbidden, it) }
        ?: stringResource(R.string.car_stream_error_forbidden_nocode)
    StreamFailure.NOT_FOUND -> error.httpCode?.let { stringResource(R.string.car_stream_error_not_found, it) }
        ?: stringResource(R.string.car_stream_error_not_found_nocode)
    StreamFailure.TLS -> stringResource(R.string.car_stream_error_tls)
    StreamFailure.NETWORK -> stringResource(R.string.car_stream_error_network)
    StreamFailure.FORMAT -> stringResource(R.string.car_stream_error_format)
    StreamFailure.OTHER, null -> error?.httpCode?.let { stringResource(R.string.car_stream_error_http, it) }
        ?: stringResource(R.string.car_stream_error_generic)
}

/** Panel shown in place of the video when a stream failed (after retries, or at once for permanent failures). */
@Composable
fun StreamErrorPanel(error: StreamError?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    MessageView(
        icon = if (error?.kind == StreamFailure.NETWORK) InnovaIcons.Offline else InnovaIcons.Error,
        title = stringResource(R.string.car_stream_error_title),
        body = streamErrorMessage(error),
        tone = AlertTone.WARNING,
        modifier = modifier,
        action = { SecondaryButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), onRetry, icon = InnovaIcons.Refresh) },
    )
}
