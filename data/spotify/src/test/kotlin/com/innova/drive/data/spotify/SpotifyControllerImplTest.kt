package com.innova.drive.data.spotify

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.SpotifyDisconnectedException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpotifyControllerImplTest {

    private val remote = FakeRemote()
    private val secrets = FakeSecrets("client-123")

    /**
     * The controller gets a regular (foreground) scope on the test scheduler: `advanceUntilIdle()` does not run work
     * scheduled in `backgroundScope`. Cancelled after each test.
     */
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    private fun TestScope.appScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also { scopes += it }

    private lateinit var scope: CoroutineScope

    private fun TestScope.controller() = SpotifyControllerImpl(remote, secrets, appScope().also { scope = it }).apply {
        backoff = Backoff(baseDelayMs = 1_000, maxDelayMs = 4_000, random = Random(1))
        maxReconnectAttempts = 3
    }

    /** Simulates a UI collecting the connection state; returns the job and the observed history. */
    private fun TestScope.observe(c: SpotifyControllerImpl): Pair<Job, MutableList<SpotifyConnectionState>> {
        val seen = mutableListOf<SpotifyConnectionState>()
        val job = scope.launch { c.connectionState.collect { seen += it } }
        runCurrent()
        return job to seen
    }

    @Test
    fun `no client id is NOT_CONFIGURED and never touches the SDK`() = runTest {
        secrets.clientId = null
        val c = controller()
        assertEquals(SpotifyConnectionState.NOT_CONFIGURED, c.connectionState.first())
        val r = c.connect()
        assertEquals(AppError.MissingApiKey(ApiService.SPOTIFY), (r as DataResult.Error).error)
        assertTrue(remote.calls.isEmpty())
        assertEquals(AppError.MissingApiKey(ApiService.SPOTIFY), (c.recommendedRoot() as DataResult.Error).error)
    }

    @Test
    fun `spotify not installed`() = runTest {
        remote.installed = false
        val c = controller()
        assertEquals(SpotifyConnectionState.SPOTIFY_NOT_INSTALLED, c.connectionState.first())
        assertEquals(AppError.Unsupported("spotify_not_installed"), (c.connect() as DataResult.Error).error)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun `connect publishes player state with library flag from Spotify`() = runTest {
        val session = FakeSession().apply { library["spotify:track:1"] = true }
        remote.outcomes += session
        val c = controller()
        assertEquals(SpotifyConnectionState.DISCONNECTED, c.connectionState.first())
        assertTrue(c.connect() is DataResult.Success)
        assertEquals(ConnectCall("client-123", "innovadrive://spotify-callback", showAuthView = true), remote.calls.single())
        assertEquals(SpotifyConnectionState.CONNECTED, c.connectionState.first())

        assertNull(c.playerState.first())
        session.states.emit(playerState())
        runCurrent()
        val st = c.playerState.first()!!
        assertEquals("spotify:track:1", st.track!!.uri)
        assertEquals(true, st.isSaved)

        // unknown library state for the next track stays null (never guessed)
        session.states.emit(playerState("spotify:track:2"))
        runCurrent()
        assertNull(c.playerState.first()!!.isSaved)

        // connecting again while connected does not reconnect
        assertTrue(c.connect() is DataResult.Success)
        assertEquals(1, remote.calls.size)
    }

    @Test
    fun `auth errors map to AUTH_REQUIRED`() = runTest {
        remote.outcomes += NotLoggedInException("not logged in", null)
        val c = controller()
        assertEquals(AppError.PermissionDenied("spotify_auth"), (c.connect() as DataResult.Error).error)
        assertEquals(SpotifyConnectionState.AUTH_REQUIRED, c.connectionState.first())

        remote.outcomes += UserNotAuthorizedException("declined", null)
        c.connect()
        assertEquals(SpotifyConnectionState.AUTH_REQUIRED, c.connectionState.first())
        assertNull(c.playerState.first())
    }

    @Test
    fun `connect timeout`() = runTest {
        remote.gate = CompletableDeferred()
        val c = controller()
        val result = async { c.connect() }
        advanceTimeBy(c.connectTimeoutMs + 1)
        assertEquals(AppError.Timeout, (result.await() as DataResult.Error).error)
        assertEquals(SpotifyConnectionState.DISCONNECTED, c.connectionState.first())
    }

    @Test
    fun `lost connection reconnects silently while observed`() = runTest {
        val first = FakeSession()
        val second = FakeSession()
        remote.outcomes += first
        val c = controller()
        val (job, seen) = observe(c)
        c.connect()
        first.states.emit(playerState())
        runCurrent()

        remote.outcomes += SpotifyDisconnectedException()
        remote.outcomes += second
        remote.lastOnTerminated!!(SpotifyDisconnectedException())
        runCurrent()
        assertEquals(SpotifyConnectionState.DISCONNECTED, c.connectionState.first())
        assertNull("player state must not be kept after disconnect", c.playerState.first())
        assertTrue(first.disconnected)

        advanceUntilIdle()
        assertEquals(SpotifyConnectionState.CONNECTED, c.connectionState.first())
        assertEquals(listOf(true, false, false), remote.calls.map { it.showAuthView })
        assertTrue(SpotifyConnectionState.DISCONNECTED in seen)
        assertEquals(SpotifyConnectionState.CONNECTED, seen.last())
        job.cancel()
    }

    @Test
    fun `no reconnect attempts without collectors`() = runTest {
        remote.outcomes += FakeSession()
        val c = controller()
        c.connect()
        remote.lastOnTerminated!!(SpotifyDisconnectedException())
        advanceTimeBy(10 * 60_000)
        assertEquals(1, remote.calls.size)

        remote.outcomes += FakeSession()
        val (job, _) = observe(c)
        advanceUntilIdle()
        assertEquals(2, remote.calls.size)
        assertEquals(SpotifyConnectionState.CONNECTED, c.connectionState.first())
        job.cancel()
    }

    @Test
    fun `reconnect gives up after max attempts`() = runTest {
        remote.outcomes += FakeSession()
        val c = controller()
        val (job, _) = observe(c)
        c.connect()
        repeat(10) { remote.outcomes += SpotifyDisconnectedException() }
        remote.lastOnTerminated!!(SpotifyDisconnectedException())
        advanceUntilIdle()
        assertEquals(1 + c.maxReconnectAttempts, remote.calls.size)
        assertEquals(SpotifyConnectionState.DISCONNECTED, c.connectionState.first())
        job.cancel()
    }

    @Test
    fun `reconnect stops on auth failure`() = runTest {
        remote.outcomes += FakeSession()
        val c = controller()
        val (job, _) = observe(c)
        c.connect()
        remote.outcomes += NotLoggedInException("logged out", null)
        remote.outcomes += FakeSession()
        remote.lastOnTerminated!!(SpotifyDisconnectedException())
        advanceUntilIdle()
        assertEquals(2, remote.calls.size)
        assertEquals(SpotifyConnectionState.AUTH_REQUIRED, c.connectionState.first())
        job.cancel()
    }

    @Test
    fun `user disconnect tears down without reconnect and cancels subscriptions`() = runTest {
        val session = FakeSession()
        remote.outcomes += session
        val c = controller()
        val (job, _) = observe(c)
        c.connect()
        runCurrent()
        assertEquals(1, session.states.subscriptionCount.value)
        c.disconnect()
        advanceUntilIdle()
        assertTrue(session.disconnected)
        assertEquals(0, session.states.subscriptionCount.value)
        assertEquals(0, session.capabilities.subscriptionCount.value)
        assertEquals(SpotifyConnectionState.DISCONNECTED, c.connectionState.first())
        assertEquals(1, remote.calls.size)
        // a late termination callback from the old connection is ignored
        remote.lastOnTerminated!!(SpotifyDisconnectedException())
        advanceUntilIdle()
        assertEquals(1, remote.calls.size)
        job.cancel()
    }

    @Test
    fun `free account - track play blocked as PREMIUM_REQUIRED but controls keep working`() = runTest {
        val session = FakeSession().apply { capabilities.value = false }
        remote.outcomes += session
        val c = controller()
        c.connect()
        runCurrent()

        c.play("spotify:track:42")
        assertEquals(SpotifyConnectionState.PREMIUM_REQUIRED, c.connectionState.first())
        assertFalse(session.commands.any { it.startsWith("play:") })

        c.pause(); c.resume(); c.skipNext(); c.skipPrevious(); c.seekTo(-5)
        assertEquals(listOf("pause", "resume", "next", "prev", "seek:0"), session.commands)

        // Context playback is allowed (Spotify shuffles it for Free users) and clears the banner state.
        c.play("spotify:playlist:abc")
        assertEquals("play:spotify:playlist:abc", session.commands.last())
        assertEquals(SpotifyConnectionState.CONNECTED, c.connectionState.first())

        // Upgrade detected through the capabilities subscription.
        c.play("spotify:track:42")
        assertEquals(SpotifyConnectionState.PREMIUM_REQUIRED, c.connectionState.first())
        session.capabilities.value = true
        runCurrent()
        assertEquals(SpotifyConnectionState.CONNECTED, c.connectionState.first())
        c.play("spotify:track:42")
        assertEquals("play:spotify:track:42", session.commands.last())
    }

    @Test
    fun `command failing with disconnect triggers DISCONNECTED`() = runTest {
        val session = FakeSession()
        remote.outcomes += session
        val c = controller()
        c.connect()
        session.failWith = SpotifyDisconnectedException()
        c.skipNext()
        runCurrent()
        assertEquals(SpotifyConnectionState.DISCONNECTED, c.connectionState.first())
    }

    @Test
    fun `commands while disconnected are ignored`() = runTest {
        val c = controller()
        c.play("spotify:track:1")
        c.pause()
        assertNull(c.playerState.first())
        assertNull(c.loadImage("spotify:image:x"))
        assertEquals(AppError.Unsupported("spotify_not_connected"), (c.recommendedRoot() as DataResult.Error).error)
    }

    @Test
    fun `setSaved re-reads library state`() = runTest {
        val session = FakeSession()
        remote.outcomes += session
        val c = controller()
        c.connect()
        session.states.emit(playerState())
        runCurrent()
        assertNull(c.playerState.first()!!.isSaved)
        c.setSaved("spotify:track:1", true)
        assertEquals(true, c.playerState.first()!!.isSaved)
        c.setSaved("spotify:track:1", false)
        assertEquals(false, c.playerState.first()!!.isSaved)
        assertEquals(listOf("add:spotify:track:1", "remove:spotify:track:1"), session.commands)
    }

    @Test
    fun `browse and images`() = runTest {
        val item = SpotifyContentItem("id1", "spotify:playlist:p", "Sürüş", null, "spotify:image:i", playable = true, hasChildren = true)
        val session = FakeSession().apply { recommended = listOf(item) }
        remote.outcomes += session
        val c = controller()
        c.connect()
        assertEquals(listOf(item), (c.recommendedRoot() as DataResult.Success).data)
        val children = (c.children(item) as DataResult.Success).data
        assertEquals("spotify:track:child", children.single().uri)
        assertEquals(Triple("spotify:playlist:p", 0, 50), session.childrenCalls.single())

        assertArrayEquals(byteArrayOf(1, 2, 3), c.loadImage("spotify:image:i"))
        assertArrayEquals(byteArrayOf(1, 2, 3), c.loadImage("spotify:image:i"))
        assertEquals(1, session.imageCalls)

        session.failWith = UserNotAuthorizedException("revoked", null)
        assertEquals(AppError.PermissionDenied("spotify_auth"), (c.recommendedRoot() as DataResult.Error).error)
    }
}
