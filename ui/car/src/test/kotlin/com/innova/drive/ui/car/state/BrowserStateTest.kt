package com.innova.drive.ui.car.state

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Browser / kiosk state: full-screen levels, own search with recent searches, TV picture scaling. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class BrowserStateTest {

    private val scope = TestScope(UnconfinedTestDispatcher())

    private fun browser(home: String = BrowserDefaults.GOOGLE_HOME) = BrowserScreenState(scope, InMemoryBookmarkStore(), home)

    @Test
    fun exitFullscreen_leavesPageVideoFirst_thenPageFullscreen() {
        val s = browser()
        var videoExited = 0
        s.setWebFullscreen(true)
        s.onFullscreenChanged(true) { videoExited++ }
        assertTrue(s.fullscreen.value)

        s.exitFullscreen()
        assertEquals(1, videoExited)
        assertFalse(s.videoFullscreen.value)
        assertTrue(s.webFullscreen.value)
        assertTrue(s.fullscreen.value)

        s.exitFullscreen()
        assertFalse(s.webFullscreen.value)
        assertFalse(s.fullscreen.value)
    }

    @Test
    fun pageVideoFullscreen_alone_isFullscreen() {
        val s = browser()
        s.onFullscreenChanged(true, null)
        assertTrue(s.fullscreen.value)
        s.onFullscreenChanged(false, null)
        assertFalse(s.fullscreen.value)
    }

    @Test
    fun kioskSearch_opensYouTubeResults_andKeepsRecentSearches() {
        val s = browser(BrowserDefaults.YOUTUBE_HOME)
        val before = s.loadRequest.value
        s.search("  haber   bülteni ")
        assertEquals("https://m.youtube.com/results?search_query=haber%20b%C3%BClteni", s.url.value)
        assertEquals(before + 1, s.loadRequest.value)
        s.search("maç özeti")
        s.search("Haber Bülteni")
        // Newest first, no case-insensitive duplicates.
        assertEquals(listOf("Haber Bülteni", "maç özeti"), s.recentSearches.value)
        s.removeRecentSearch("maç özeti")
        assertEquals(listOf("Haber Bülteni"), s.recentSearches.value)
    }

    @Test
    fun search_blankIsIgnored_andHistoryIsBounded() {
        val s = browser()
        s.search("   ")
        assertTrue(s.recentSearches.value.isEmpty())
        repeat(BrowserDefaults.MAX_RECENT_SEARCHES + 3) { s.search("q$it") }
        assertEquals(BrowserDefaults.MAX_RECENT_SEARCHES, s.recentSearches.value.size)
        assertEquals("q${BrowserDefaults.MAX_RECENT_SEARCHES + 2}", s.recentSearches.value.first())
        // The plain browser searches Google.
        assertTrue(s.url.value.startsWith("https://www.google.com/search?q="))
    }
}
