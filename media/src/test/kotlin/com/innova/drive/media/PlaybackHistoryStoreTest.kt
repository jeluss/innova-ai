package com.innova.drive.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackHistoryStoreTest {

    private val prefs = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("history-test", Context.MODE_PRIVATE)

    private fun entry(id: String, at: Long = 0) = HistoryEntry(
        mediaId = id, title = "T $id", subtitle = null, artworkUri = null, playbackUri = "https://x.test/$id",
        isLive = true, folderUri = null, mimeType = null, positionMs = 0, playedAtMillis = at,
    )

    @Test
    fun mostRecentFirstWithoutDuplicatesAndBounded() {
        val store = PlaybackHistoryStore(prefs, maxEntries = 3)
        store.clear()
        listOf("a", "b", "c", "a", "d").forEach { store.record(entry(it)) }
        assertEquals(listOf("d", "a", "c"), store.entries().map { it.mediaId })
        assertEquals("d", store.last()!!.mediaId)
    }

    @Test
    fun positionUpdatesAndPersistsAcrossInstances() {
        val store = PlaybackHistoryStore(prefs)
        store.clear()
        store.record(entry("x").copy(subtitle = "Sanatçı", isLive = false, folderUri = "content://f"))
        store.updatePosition("x", 12_345)
        store.updatePosition("unknown", 1)
        val reloaded = PlaybackHistoryStore(prefs).find("x")!!
        assertEquals(12_345L, reloaded.positionMs)
        assertEquals("Sanatçı", reloaded.subtitle)
        assertEquals("content://f", reloaded.folderUri)
        assertNull(reloaded.artworkUri)
    }

    @Test
    fun corruptDataIsIgnored() {
        prefs.edit().putString("entries", "{not json").commit()
        assertEquals(emptyList<HistoryEntry>(), PlaybackHistoryStore(prefs).entries())
    }
}
