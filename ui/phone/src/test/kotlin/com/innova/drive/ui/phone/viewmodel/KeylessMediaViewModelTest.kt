package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.BuiltInPlaylists
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeLinks
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.fakes.FakeLocalMediaRepository
import com.innova.drive.ui.phone.fakes.FakeRadioRepository
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeTvRepository
import com.innova.drive.ui.phone.fakes.FakeYouTubeRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.sources.MediaSourcesViewModel
import com.innova.drive.ui.phone.sources.SourceMessage
import com.innova.drive.ui.phone.video.DefaultSourceState
import com.innova.drive.ui.phone.video.SharedVideoState
import com.innova.drive.ui.phone.video.SharedVideoViewModel
import com.innova.drive.ui.phone.video.TvViewModel
import com.innova.drive.ui.phone.video.YouTubeViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class KeylessMediaViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val channel = YouTubeChannel("UC0000000000000000000000", "Örnek Kanal", null)
    private val video = YouTubeVideo("dQw4w9WgXcQ", "Örnek Video", "Örnek Kanal", channel.channelId, null, null, null, null, false)

    // ---------------- TV ----------------

    @Test
    fun `tv screen ensures the built-in list and marks the community playlist`() = runTest {
        val community = Playlist(5, "Türkiye ücretsiz kanallar", BuiltInPlaylists.TR_FREE_URI, 40, TestData.now, null)
        val tv = FakeTvRepository(playlists = TestData.playlists + community)
        val vm = TvViewModel(tv, FakeSafetyController(), FakeSettingsRepository())
        vm.state.test {
            var s = awaitItem()
            while (s.communityPlaylistId == null) s = awaitItem()
            assertEquals(5L, s.communityPlaylistId)
            assertEquals(DefaultSourceState.Idle, s.defaultState)
            assertTrue(s.defaultEnabled)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, tv.ensureCalls)
    }

    @Test
    fun `tv built-in download failure is shown and can be retried`() = runTest {
        val tv = FakeTvRepository(playlists = emptyList()).apply { defaultResult = AppError.NoNetwork }
        val vm = TvViewModel(tv, FakeSafetyController(), FakeSettingsRepository())
        vm.state.test {
            var s = awaitItem()
            while (s.defaultState !is DefaultSourceState.Failed) s = awaitItem()
            assertEquals(DefaultSourceState.Failed(AppError.NoNetwork), s.defaultState)
            assertFalse(s.hasPlaylists)
            tv.defaultResult = null
            vm.ensureDefaultSource()
            while (s.defaultState != DefaultSourceState.Idle) s = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(2, tv.ensureCalls)
    }

    @Test
    fun `media sources toggle hides and shows the built-in list`() = runTest {
        val tv = FakeTvRepository()
        val vm = MediaSourcesViewModel(tv, FakeLocalMediaRepository(), FakeRadioRepository())
        vm.state.test {
            var s = awaitItem()
            while (s.defaultSourceEnabled != true) s = awaitItem()
            vm.setDefaultSource(false)
            while (s.defaultSourceEnabled != false) s = awaitItem()
            assertFalse(MediaSourcesViewModel.KEY_DEFAULT in s.busy)
            tv.defaultResult = AppError.NoNetwork
            vm.setDefaultSource(true)
            while (s.message == null) s = awaitItem()
            assertEquals(SourceMessage.Failed(AppError.NoNetwork), s.message)
            assertEquals(false, s.defaultSourceEnabled)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf(false, true), tv.defaultToggles)
    }

    // ---------------- YouTube ----------------

    @Test
    fun `youtube without key reports no key and loads the channel feed`() = runTest {
        val yt = FakeYouTubeRepository(hasKey = false, subscribed = listOf(channel)).apply {
            feedResult = DataResult.Success(listOf(video), TestData.provenance)
        }
        val vm = YouTubeViewModel(yt, FakeSafetyController(), FakeSettingsRepository())
        vm.state.test {
            var s = awaitItem()
            while (s.feed !is UiState.Ready || s.subscriptions.isEmpty()) s = awaitItem()
            assertFalse(s.hasKey)
            assertEquals(listOf(video), (s.feed as UiState.Ready).data)
            assertEquals(listOf(channel), s.subscriptions)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, yt.feedCalls)
    }

    @Test
    fun `youtube pasted link plays the resolved video`() = runTest {
        val yt = FakeYouTubeRepository().apply { linkResult = DataResult.Success(video, TestData.provenance) }
        val vm = YouTubeViewModel(yt, FakeSafetyController(), FakeSettingsRepository())
        vm.state.test {
            awaitItem()
            vm.setLink("https://youtu.be/dQw4w9WgXcQ?si=abc")
            vm.playLink()
            var s = awaitItem()
            while (s.selected == null) s = awaitItem()
            assertEquals(video, s.selected)
            assertEquals(ActionState.Done, s.linkAction)
            assertEquals("", s.link)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `youtube non-link text is rejected without a network call`() = runTest {
        val yt = FakeYouTubeRepository()
        val vm = YouTubeViewModel(yt, FakeSafetyController(), FakeSettingsRepository())
        vm.state.test {
            awaitItem()
            vm.setLink("merhaba dünya")
            vm.playLink()
            var s = awaitItem()
            while (s.linkAction !is ActionState.Failed) s = awaitItem()
            assertEquals(ActionState.Failed(AppError.Parse(YouTubeLinks.NOT_A_LINK)), s.linkAction)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(yt.linkInputs.isEmpty())
    }

    @Test
    fun `youtube add channel success clears input and failure is kept`() = runTest {
        val yt = FakeYouTubeRepository().apply { addResult = DataResult.Error(AppError.Unsupported(YouTubeLinks.HANDLE_NEEDS_KEY)) }
        val vm = YouTubeViewModel(yt, FakeSafetyController(), FakeSettingsRepository())
        vm.state.test {
            awaitItem()
            vm.setChannelInput("@ornek")
            vm.addChannel()
            var s = awaitItem()
            while (s.channelAction !is ActionState.Failed) s = awaitItem()
            assertEquals("@ornek", s.channelInput)
            yt.addResult = DataResult.Success(channel, TestData.provenance)
            vm.setChannelInput(channel.channelId)
            vm.addChannel()
            while (s.channelAdded == null || s.subscriptions.isEmpty()) s = awaitItem()
            assertEquals("Örnek Kanal", s.channelAdded)
            assertEquals("", s.channelInput)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ---------------- Share target ----------------

    @Test
    fun `shared text with a youtube link resolves to a playable video`() = runTest {
        val yt = FakeYouTubeRepository().apply { linkResult = DataResult.Success(video, TestData.provenance) }
        val vm = SharedVideoViewModel(yt, FakeSafetyController())
        vm.open("Şuna bak: https://www.youtube.com/shorts/dQw4w9WgXcQ")
        assertEquals(SharedVideoState.Ready(video, 0f), vm.state.value)
    }

    @Test
    fun `shared text without a youtube link fails without a network call`() = runTest {
        val yt = FakeYouTubeRepository()
        val vm = SharedVideoViewModel(yt, FakeSafetyController())
        vm.open("https://example.com/video")
        assertEquals(SharedVideoState.Failed(AppError.Parse(YouTubeLinks.NOT_A_LINK)), vm.state.value)
        vm.open(null)
        assertTrue(vm.state.value is SharedVideoState.Failed)
        assertTrue(yt.linkInputs.isEmpty())
        assertNull((vm.state.value as? SharedVideoState.Ready))
    }
}
