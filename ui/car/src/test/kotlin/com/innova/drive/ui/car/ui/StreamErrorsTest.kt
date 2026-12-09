package com.innova.drive.ui.car.ui

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamErrorsTest {

    private fun classify(code: Int = PlaybackException.ERROR_CODE_UNSPECIFIED, http: Int? = null, tls: Boolean = false) =
        StreamErrors.classify(code, http, tls)

    @Test
    fun forbiddenCodes_arePermanentGeoOrRestriction() {
        listOf(401, 403, 451).forEach { code ->
            val e = classify(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, code)
            assertEquals(StreamFailure.FORBIDDEN, e.kind)
            assertEquals(code, e.httpCode)
            assertTrue(e.permanent)
        }
    }

    @Test
    fun goneCodes_areNotFound() {
        assertEquals(StreamFailure.NOT_FOUND, classify(http = 404).kind)
        assertEquals(StreamFailure.NOT_FOUND, classify(http = 410).kind)
        assertTrue(classify(http = 404).permanent)
    }

    @Test
    fun serverErrors_areRetriedWithHttpCode() {
        val e = classify(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 502)
        assertEquals(StreamFailure.OTHER, e.kind)
        assertEquals(502, e.httpCode)
        assertFalse(e.permanent)
    }

    @Test
    fun tlsFailure_isPermanentAndNeverBypassed() {
        val e = classify(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, tls = true)
        assertEquals(StreamFailure.TLS, e.kind)
        assertTrue(e.permanent)
    }

    @Test
    fun networkAndFormatCodes() {
        assertEquals(StreamFailure.NETWORK, classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED).kind)
        assertEquals(StreamFailure.NETWORK, classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT).kind)
        assertFalse(classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED).permanent)
        assertEquals(StreamFailure.FORMAT, classify(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED).kind)
        assertEquals(StreamFailure.FORMAT, classify(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED).kind)
        assertEquals(StreamFailure.OTHER, classify().kind)
    }
}
