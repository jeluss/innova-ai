package com.innova.drive.media

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.RadioCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaIdsAndPolicyTest {

    @Test
    fun idsRoundTrip() {
        val ids = listOf(
            MediaId.Root, MediaId.Radio, MediaId.RadioFavorites, MediaId.RadioRecents,
            MediaId.RadioCategoryNode(RadioCategory.CLASSICAL), MediaId.Station("9617a958-0601-11e8-ae97-52543be04c81"),
            MediaId.Local, MediaId.LocalFolder("content://com.android.externalstorage.documents/tree/primary%3AMusic"),
            MediaId.LocalItem("content://com.android.externalstorage.documents/document/primary%3AMusic%2Fa.mp3"),
            MediaId.History,
        )
        ids.forEach { assertEquals(it, MediaId.parse(it.raw)) }
    }

    @Test
    fun invalidIdsParseToNull() {
        assertNull(MediaId.parse(null))
        assertNull(MediaId.parse(""))
        assertNull(MediaId.parse("radio:category:NOPE"))
        assertNull(MediaId.parse("radio:station:"))
        assertNull(MediaId.parse("spotify:track:1"))
        assertTrue(MediaId.Station("x").isPlayable)
        assertFalse(MediaId.Radio.isPlayable)
    }

    private fun decide(code: Int, live: Boolean = true, playing: Boolean = true, attempt: Int = 0) =
        RetryPolicy.decide(code, live, playing, attempt) { 1_000L * (it + 1) }

    @Test
    fun liveNetworkErrorsAreRetriedWithBackoffThenFail() {
        val code = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        assertEquals(RecoveryAction.Retry(1_000L, false), decide(code, attempt = 0))
        assertEquals(RecoveryAction.Retry(5_000L, false), decide(code, attempt = 4))
        assertEquals(RecoveryAction.Fail, decide(code, attempt = RetryPolicy.MAX_LIVE_ATTEMPTS))
    }

    @Test
    fun localFilesAreNeverRetried() {
        assertEquals(RecoveryAction.Fail, decide(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, live = false))
    }

    @Test
    fun behindLiveWindowJumpsToLiveEdgeImmediately() {
        assertEquals(RecoveryAction.Retry(0L, true), decide(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW, attempt = 99))
    }

    @Test
    fun pausedLiveStreamDropGoesQuietlyIdle() {
        assertEquals(RecoveryAction.IdleQuietly, decide(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, playing = false))
    }

    @Test
    fun unsupportedFormatsFailImmediately() {
        assertEquals(RecoveryAction.Fail, decide(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertEquals(RecoveryAction.Fail, decide(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
    }

    @Test
    fun stallIsRetryable() {
        assertTrue(decide(PlaybackErrors.ERROR_CODE_STALLED) is RecoveryAction.Retry)
    }

    @Test
    fun errorMessagesAreTurkishAndKeepErrorCode() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cause = PlaybackException("boom", null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        val mapped = PlaybackErrors.userFacing(context, cause, liveAttempts = 5)
        assertEquals(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, mapped.errorCode)
        assertEquals(
            "Radyo yayınına 5 denemede bağlanılamadı. Yayın sunucusu yanıt vermiyor; istasyon çevrimdışı olabilir.",
            mapped.message,
        )
        assertEquals(
            "Bu yayın/dosya biçimi desteklenmiyor.",
            PlaybackErrors.userMessage(context, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED),
        )
        assertEquals("Oynatma hatası oluştu.", PlaybackErrors.userMessage(context, PlaybackException.ERROR_CODE_UNSPECIFIED))
    }
}
