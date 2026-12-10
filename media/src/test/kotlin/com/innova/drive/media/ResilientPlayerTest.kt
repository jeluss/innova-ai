package com.innova.drive.media

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.innova.drive.core.common.Backoff
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Stand-in for ExoPlayer whose state the test drives directly. */
@UnstableApi
internal class FakeStreamPlayer(mediaId: String) : SimpleBasePlayer(Looper.getMainLooper()) {
    var prepareCalls = 0
    var stopCalls = 0
    private var current: State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaylist(
            listOf(
                MediaItemData.Builder(mediaId)
                    .setMediaItem(MediaItem.Builder().setMediaId(mediaId).setUri("https://stream.example.test/x").build())
                    .build(),
            ),
        )
        .setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(Player.STATE_BUFFERING)
        .build()

    init {
        // SimpleBasePlayer snapshots its state lazily on first access; without this the first
        // invalidateState() would capture the already-changed state and emit no listener events.
        check(playbackState == Player.STATE_BUFFERING)
    }

    override fun getState(): State = current

    private fun update(block: State.Builder.() -> Unit) {
        current = current.buildUpon().apply(block).build()
        invalidateState()
    }

    fun fail(code: Int) = update { setPlaybackState(Player.STATE_IDLE).setPlayerError(PlaybackException("io", null, code)) }
    fun becomeReady() = update { setPlaybackState(Player.STATE_READY).setPlayerError(null) }

    override fun handlePrepare(): ListenableFuture<*> {
        prepareCalls++
        current = current.buildUpon().setPlaybackState(Player.STATE_BUFFERING).setPlayerError(null).build()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        current = current.buildUpon().setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).build()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        stopCalls++
        current = current.buildUpon().setPlaybackState(Player.STATE_IDLE).setPlayerError(null).build()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    var seekCalls = 0
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        seekCalls++
        return Futures.immediateVoidFuture()
    }

    fun emitMetadata(metadata: Metadata) = update { setTimedMetadata(metadata) }
}

@UnstableApi
@RunWith(AndroidJUnit4::class)
class ResilientPlayerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fixedBackoff = Backoff(baseDelayMs = 1_000, maxDelayMs = 1_000, random = Random(0))

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private var now = 0L
    /** SimpleBasePlayer reports timed metadata only with a presentation time. */
    private var metadataTimeUs = 0L

    private fun wrap(fake: FakeStreamPlayer, live: Boolean = true) =
        ResilientPlayer.wrap(context, fake, isLive = { live }, backoff = fixedBackoff, clock = { now })

    @Test
    fun liveErrorIsMaskedAsBufferingAndRetried() {
        val fake = FakeStreamPlayer("radio:station:x")
        val player = wrap(fake)
        fake.fail(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        idleFor(0)
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        assertNull(player.playerError)
        assertEquals(0, fake.prepareCalls)
        idleFor(1_100)
        assertEquals(1, fake.prepareCalls)
        fake.becomeReady()
        idleFor(0)
        assertEquals(Player.STATE_READY, player.playbackState)
    }

    @Test
    fun givesUpAfterMaxAttemptsWithTurkishError() {
        val fake = FakeStreamPlayer("radio:station:x")
        val player = wrap(fake)
        repeat(RetryPolicy.MAX_LIVE_ATTEMPTS) {
            fake.fail(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
            idleFor(1_100)
        }
        assertEquals(RetryPolicy.MAX_LIVE_ATTEMPTS, fake.prepareCalls)
        fake.fail(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        idleFor(5_000)
        assertEquals(RetryPolicy.MAX_LIVE_ATTEMPTS, fake.prepareCalls) // no endless loop
        assertEquals(Player.STATE_IDLE, player.playbackState)
        val error = player.playerError!!
        assertEquals(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, error.errorCode)
        assertTrue(error.message!!.startsWith("Radyo yayınına 5 denemede bağlanılamadı."))
    }

    @Test
    fun stalledBufferingIsTreatedAsFailure() {
        val fake = FakeStreamPlayer("radio:station:x")
        val player = wrap(fake)
        // Enter BUFFERING through a state change so the watchdog arms.
        fake.becomeReady()
        idleFor(0)
        fake.fail(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        idleFor(1_100) // retry → BUFFERING (masked)
        assertEquals(1, fake.prepareCalls)
        idleFor(ResilientPlayer.STALL_TIMEOUT_MS + 1_500)
        assertTrue("stall must stop the hanging stream", fake.stopCalls >= 1)
        assertEquals(Player.STATE_BUFFERING, player.playbackState) // retrying again, not an endless spinner
        assertTrue(fake.prepareCalls >= 2)
    }

    @Test
    fun localFileErrorIsShownImmediately() {
        val fake = FakeStreamPlayer("local:item:content://x")
        val player = wrap(fake, live = false)
        fake.fail(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        idleFor(0)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertEquals("Dosya bulunamadı veya erişim izni kaldırılmış.", player.playerError!!.message)
        idleFor(5_000)
        assertEquals(0, fake.prepareCalls)
    }

    @Test
    fun pausedDropGoesQuietlyIdleAndReconnectsOnPlay() {
        val fake = FakeStreamPlayer("radio:station:x")
        val player = wrap(fake)
        player.pause()
        idleFor(0)
        fake.fail(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        idleFor(0)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertNull(player.playerError)
        player.play()
        idleFor(0)
        assertEquals(1, fake.prepareCalls)
    }

    @Test
    fun icyStreamTitleBecomesTheShownTitle() {
        val fake = FakeStreamPlayer("radio:station:x")
        val player = wrap(fake)
        fake.becomeReady()
        idleFor(0)
        fake.emitMetadata(Metadata(++metadataTimeUs, IcyInfo(ByteArray(0), "Sezen Aksu - Gidiyorum", null)))
        idleFor(0)
        assertEquals("Sezen Aksu - Gidiyorum", player.streamTitle)
        assertEquals("Sezen Aksu - Gidiyorum", player.mediaMetadata.title.toString())
        // Placeholder titles are ignored and clear the previous song.
        fake.emitMetadata(Metadata(++metadataTimeUs, IcyInfo(ByteArray(0), " - ", null)))
        idleFor(0)
        assertNull(player.streamTitle)
    }

    @Test
    fun icyTitleIsIgnoredForLocalFiles() {
        val fake = FakeStreamPlayer("local:item:content://x")
        val player = wrap(fake, live = false)
        fake.emitMetadata(Metadata(++metadataTimeUs, IcyInfo(ByteArray(0), "Something", null)))
        idleFor(0)
        assertNull(player.streamTitle)
    }

    @Test
    fun longPauseResumesLiveStreamAtLiveEdge() {
        val fake = FakeStreamPlayer("radio:station:x")
        val player = wrap(fake)
        fake.becomeReady()
        idleFor(0)
        player.pause()
        idleFor(0)
        now += 5_000
        player.play()
        idleFor(0)
        assertEquals("short pause keeps the buffer", 0, fake.seekCalls)
        player.pause()
        idleFor(0)
        now += ResilientPlayer.LIVE_EDGE_AFTER_PAUSE_MS + 1
        player.play()
        idleFor(0)
        assertEquals(1, fake.seekCalls)
    }
}
