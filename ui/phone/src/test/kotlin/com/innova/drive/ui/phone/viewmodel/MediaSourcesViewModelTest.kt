package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.fakes.FakeLocalMediaRepository
import com.innova.drive.ui.phone.fakes.FakeRadioRepository
import com.innova.drive.ui.phone.fakes.FakeTvRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.sources.MediaSourcesViewModel
import com.innova.drive.ui.phone.sources.PlaylistForm
import com.innova.drive.ui.phone.sources.PlaylistFormError
import com.innova.drive.ui.phone.sources.SourceMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MediaSourcesViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val tv = FakeTvRepository()
    private val local = FakeLocalMediaRepository()
    private val radio = FakeRadioRepository()
    private val vm by lazy { MediaSourcesViewModel(tv, local, radio) }

    @Test
    fun `lists come from the repositories`() = runTest {
        vm.state.test {
            var s = awaitItem()
            while (s.playlists == null || s.folders == null || s.favorites == null) s = awaitItem()
            assertEquals(TestData.playlists, s.playlists)
            assertEquals(TestData.folders, s.folders)
            assertEquals(TestData.radioFavorites, s.favorites)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `invalid url form never reaches the repository`() = runTest {
        val errors = vm.importUrl("", "ftp://example", "not a url")
        assertEquals(setOf(PlaylistFormError.NAME_EMPTY, PlaylistFormError.URL_INVALID, PlaylistFormError.EPG_INVALID), errors)
        assertTrue(tv.imports.isEmpty())
    }

    @Test
    fun `valid url imports with optional epg`() = runTest {
        vm.state.test {
            awaitItem()
            assertTrue(vm.importUrl(" Liste ", " https://test.invalid/a.m3u ", "").isEmpty())
            var s = awaitItem()
            while (s.message == null) s = awaitItem()
            assertEquals(SourceMessage.PlaylistImported("Liste", 12), s.message)
            assertFalse(MediaSourcesViewModel.KEY_IMPORT in s.busy)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(Triple("Liste", "https://test.invalid/a.m3u", null), tv.imports.single())
    }

    @Test
    fun `import failure is shown as an error message`() = runTest {
        tv.importResult = DataResult.Error(AppError.Parse("m3u"))
        vm.state.test {
            awaitItem()
            vm.importFile("dosya", "content://test/x.m3u")
            var s = awaitItem()
            while (s.message == null) s = awaitItem()
            assertEquals(SourceMessage.Failed(AppError.Parse("m3u")), s.message)
            vm.messageShown()
            while (s.message != null) s = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `delete, folder removal, rescan and favourite removal call the repositories`() = runTest {
        vm.state.test {
            awaitItem()
            vm.deletePlaylist(TestData.playlists[0])
            vm.removeFolder(TestData.folders[1])
            vm.removeFavorite(TestData.radioFavorites[0])
            vm.rescan()
            var s = awaitItem()
            while (s.message != SourceMessage.Rescanned(42)) s = awaitItem()
            while (s.playlists?.size != 1 || s.folders?.size != 1 || s.favorites?.size != 1) s = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf(1L), tv.deleted)
        assertEquals(listOf(TestData.folders[1].uri), local.removed)
    }

    @Test
    fun `url rules`() {
        assertTrue(PlaylistForm.isHttpUrl("https://example.org/list.m3u8"))
        assertTrue(PlaylistForm.isHttpUrl("HTTP://example.org"))
        assertFalse(PlaylistForm.isHttpUrl("https://"))
        assertFalse(PlaylistForm.isHttpUrl("content://x"))
        assertFalse(PlaylistForm.isHttpUrl("example.org"))
    }
}
