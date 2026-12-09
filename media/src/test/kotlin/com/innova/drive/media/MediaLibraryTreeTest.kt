package com.innova.drive.media

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import androidx.media3.session.SessionError
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.RadioCategory
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaLibraryTreeTest {

    private lateinit var context: Context
    private lateinit var radio: FakeRadioRepository
    private lateinit var local: FakeLocalMediaRepository
    private lateinit var history: PlaybackHistoryStore
    private lateinit var tree: MediaLibraryTree
    private var artwork = true

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        radio = FakeRadioRepository()
        local = FakeLocalMediaRepository()
        history = PlaybackHistoryStore.create(context).also { it.clear() }
        artwork = true
        tree = MediaLibraryTree(context, radio, local, history, artworkEnabled = { artwork }, clock = { 1_000L })
    }

    private fun <T> TreeResult<T>.ok(): T = (this as? TreeResult.Ok<T>)?.value ?: error("expected Ok but was $this")

    @Test
    fun rootHasRadioLocalAndHistory() = runTest {
        val children = tree.children(MediaId.ROOT).ok()
        assertEquals(listOf(MediaId.RADIO, MediaId.LOCAL, MediaId.HISTORY), children.map { it.mediaId })
        assertEquals(listOf("Radyo", "Yerel müzik", "Son çalınanlar"), children.map { it.mediaMetadata.title.toString() })
        assertTrue(children.all { it.mediaMetadata.isBrowsable == true && it.mediaMetadata.isPlayable == false })
    }

    @Test
    fun radioNodeHasFavoritesRecentsAndAllCategories() = runTest {
        val children = tree.children(MediaId.RADIO).ok()
        assertEquals(2 + RadioCategory.entries.size, children.size)
        assertEquals("Favoriler", children[0].mediaMetadata.title.toString())
        assertEquals("Son dinlenenler", children[1].mediaMetadata.title.toString())
        assertEquals(MediaId.RadioCategoryNode(RadioCategory.ROCK).raw, children[2 + RadioCategory.ROCK.ordinal].mediaId)
    }

    @Test
    fun stationListsUseGridStyleFoldersUseList() = runTest {
        val radioNode = tree.item(MediaId.RADIO).ok()
        assertEquals(
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            radioNode.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE),
        )
        assertEquals(
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            radioNode.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE),
        )
        val category = tree.item(MediaId.RadioCategoryNode(RadioCategory.POP).raw).ok()
        assertEquals(
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            category.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE),
        )
        val localNode = tree.item(MediaId.LOCAL).ok()
        assertEquals(
            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
            localNode.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE),
        )
    }

    @Test
    fun categoryChildrenArePlayableStationsWithArtworkAndUri() = runTest {
        radio.setCategory(RadioCategory.POP, listOf(station("a", "Alpha FM"), station("b")))
        val items = tree.children(MediaId.RadioCategoryNode(RadioCategory.POP).raw).ok()
        assertEquals(listOf("radio:station:a", "radio:station:b"), items.map { it.mediaId })
        val first = items.first()
        assertEquals("Alpha FM", first.mediaMetadata.title.toString())
        assertEquals(true, first.mediaMetadata.isPlayable)
        assertEquals(MediaMetadata.MEDIA_TYPE_RADIO_STATION, first.mediaMetadata.mediaType)
        assertEquals("https://img.example.test/a.png", first.mediaMetadata.artworkUri.toString())
        assertEquals("https://stream.example.test/a", first.localConfiguration!!.uri.toString())
        assertEquals("pop, türkçe • 128 kbps", first.mediaMetadata.subtitle.toString())
    }

    @Test
    fun lowDataModeDropsArtwork() = runTest {
        artwork = false
        radio.setCategory(RadioCategory.POP, listOf(station("a")))
        val item = tree.children(MediaId.RadioCategoryNode(RadioCategory.POP).raw).ok().single()
        assertNull(item.mediaMetadata.artworkUri)
    }

    @Test
    fun repositoryErrorWithoutCacheBecomesTurkishLibraryError() = runTest {
        radio.byCategory[RadioCategory.NEWS] = DataResult.Error(AppError.NoNetwork)
        val r = tree.children(MediaId.RadioCategoryNode(RadioCategory.NEWS).raw)
        assertTrue(r is TreeResult.Failed)
        val error = (r as TreeResult.Failed).error
        assertEquals(SessionError.ERROR_IO, error.code)
        assertEquals("İnternet bağlantısı yok. Kayıtlı veri de bulunamadı.", error.message)
    }

    @Test
    fun repositoryErrorWithCacheServesCachedStations() = runTest {
        radio.byCategory[RadioCategory.NEWS] = DataResult.Error(
            AppError.Timeout,
            cached = listOf(station("cached")),
            cachedProvenance = DataProvenance("test", Instant.EPOCH, fromCache = true),
        )
        val items = tree.children(MediaId.RadioCategoryNode(RadioCategory.NEWS).raw).ok()
        assertEquals(listOf("radio:station:cached"), items.map { it.mediaId })
    }

    @Test
    fun unknownIdsAreRejected() = runTest {
        assertTrue(tree.children("nonsense") is TreeResult.Failed)
        assertTrue(tree.item("radio:station:") is TreeResult.Failed)
        assertNull(tree.resolve(MediaItem.Builder().setMediaId("radio:station:missing").build()))
        assertNull(tree.resolve(MediaItem.Builder().setMediaId(MediaId.RADIO).build()))
    }

    @Test
    fun resolvesBrowsedStationFromIdOnly() = runTest {
        radio.setCategory(RadioCategory.ROCK, listOf(station("r1", "Rock One")))
        tree.children(MediaId.RadioCategoryNode(RadioCategory.ROCK).raw)
        val resolved = tree.resolve(MediaItem.Builder().setMediaId("radio:station:r1").build())
        assertNotNull(resolved)
        assertEquals("https://stream.example.test/r1", resolved!!.localConfiguration!!.uri.toString())
        assertEquals("Rock One", resolved.mediaMetadata.title.toString())
        assertTrue(tree.isLive(resolved))
    }

    @Test
    fun resolvesFavoriteStationWithoutPriorBrowse() = runTest {
        radio.favorites.value = listOf(station("fav"))
        val resolved = tree.resolve(MediaItem.Builder().setMediaId("radio:station:fav").build())
        assertEquals("https://stream.example.test/fav", resolved!!.localConfiguration!!.uri.toString())
    }

    @Test
    fun resolvesStationFromHistoryAfterProcessDeath() = runTest {
        radio.setCategory(RadioCategory.POP, listOf(station("h")))
        val browsed = tree.children(MediaId.RadioCategoryNode(RadioCategory.POP).raw).ok().single()
        history.record(tree.historyEntryFor(browsed)!!)
        val fresh = MediaLibraryTree(context, FakeRadioRepository(), local, history)
        val resolved = fresh.resolve(MediaItem.Builder().setMediaId("radio:station:h").build())
        assertEquals("https://stream.example.test/h", resolved!!.localConfiguration!!.uri.toString())
    }

    @Test
    fun localFoldersAndAudioItemsOnly() = runTest {
        local.folders.value = listOf(LocalFolder("content://tree/music", "Müzik", 3))
        local.setItems(
            "content://tree/music",
            listOf(localItem("content://tree/music", 1), localItem("content://tree/music", 2, LocalMediaKind.VIDEO), localItem("content://tree/music", 3)),
        )
        val folders = tree.children(MediaId.LOCAL).ok()
        assertEquals(listOf("local:folder:content://tree/music"), folders.map { it.mediaId })
        assertEquals("Müzik", folders.single().mediaMetadata.title.toString())
        assertEquals("3 parça", folders.single().mediaMetadata.subtitle.toString())

        val items = tree.children(folders.single().mediaId).ok()
        assertEquals(2, items.size)
        assertTrue(items.all { it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_MUSIC })
        val resolved = tree.resolve(MediaItem.Builder().setMediaId(items[1].mediaId).build())
        assertEquals("content://media.test/content://tree/music/3", resolved!!.localConfiguration!!.uri.toString())
        assertFalse(tree.isLive(resolved))
    }

    @Test
    fun singleStationIsExpandedToItsListForSteeringWheelSkip() = runTest {
        radio.setCategory(RadioCategory.JAZZ, listOf(station("j1"), station("j2"), station("j3")))
        tree.children(MediaId.RadioCategoryNode(RadioCategory.JAZZ).raw)
        val single = tree.resolve(MediaItem.Builder().setMediaId("radio:station:j2").build())!!
        val expanded = tree.expandForPlayback(listOf(single), 0, C.TIME_UNSET)
        assertEquals(listOf("radio:station:j1", "radio:station:j2", "radio:station:j3"), expanded.mediaItems.map { it.mediaId })
        assertEquals(1, expanded.startIndex)
    }

    @Test
    fun singleLocalTrackIsExpandedToFolderAndResumesSavedPosition() = runTest {
        val folder = "content://tree/f"
        local.setItems(folder, listOf(localItem(folder, 1), localItem(folder, 2)))
        local.positions[localItem(folder, 2).uri] = 42_000L
        tree.children(MediaId.LocalFolder(folder).raw)
        val single = tree.resolve(MediaItem.Builder().setMediaId(MediaId.LocalItem(localItem(folder, 2).uri).raw).build())!!
        val expanded = tree.expandForPlayback(listOf(single), 0, C.TIME_UNSET)
        assertEquals(2, expanded.mediaItems.size)
        assertEquals(1, expanded.startIndex)
        assertEquals(42_000L, expanded.startPositionMs)
    }

    @Test
    fun unknownLocalItemFromOtherAppsIsRejectedUnlessInsideGrantedFolder() = runTest {
        val foreign = MediaItem.Builder().setMediaId(MediaId.LocalItem("http://attacker.example/t").raw).build()
        assertNull(tree.resolve(foreign))
        assertNull(tree.resolve(MediaItem.Builder().setMediaId(MediaId.LocalItem("content://other/doc").raw).build()))
        assertNotNull(tree.resolve(foreign, trustedCaller = true))
    }

    @Test
    fun searchCachesResultsForGetSearchResult() = runTest {
        radio.searchResult = FakeRadioRepository.ok(listOf(station("s1"), station("s2")))
        assertEquals(2, tree.search("kral").ok())
        val results = tree.searchResults("kral", page = 0, pageSize = 1).ok()
        assertEquals(listOf("radio:station:s1"), results.map { it.mediaId })
        assertEquals(1, radio.searches.size)
        // Found stations are resolvable by id afterwards (AA plays search hits by id).
        assertNotNull(tree.resolve(MediaItem.Builder().setMediaId("radio:station:s2").build()))
    }

    @Test
    fun voiceSearchPrefersHealthyStations() = runTest {
        radio.searchResult = FakeRadioRepository.ok(listOf(station("broken", ok = false), station("good")))
        val item = tree.resolveSearchPlay("haber")
        assertEquals("radio:station:good", item!!.mediaId)
    }

    @Test
    fun emptyVoiceQueryPlaysLastItemOrNothing() = runTest {
        assertNull(tree.resolveSearchPlay(""))
        radio.favorites.value = listOf(station("f1"))
        assertEquals("radio:station:f1", tree.resolveSearchPlay("")!!.mediaId)
    }

    @Test
    fun historyNodeAndResumption() = runTest {
        assertTrue(tree.children(MediaId.HISTORY).ok().isEmpty())
        assertNull(tree.resumptionItems())

        val folder = "content://tree/f"
        local.setItems(folder, listOf(localItem(folder, 1)))
        val item = tree.children(MediaId.LocalFolder(folder).raw).ok().single()
        history.record(tree.historyEntryFor(item, positionMs = 0)!!)
        history.updatePosition(item.mediaId, 5_000)

        val historyItems = tree.children(MediaId.HISTORY).ok()
        assertEquals(listOf(item.mediaId), historyItems.map { it.mediaId })
        val resumption = tree.resumptionItems()!!
        assertEquals(item.mediaId, resumption.mediaItems.single().mediaId)
        assertEquals(5_000L, resumption.startPositionMs)
        assertEquals(item.localConfiguration!!.uri, resumption.mediaItems.single().localConfiguration!!.uri)
    }

    @Test
    fun liveResumptionStartsAtLiveEdge() = runTest {
        radio.setCategory(RadioCategory.POP, listOf(station("p")))
        val item = tree.children(MediaId.RadioCategoryNode(RadioCategory.POP).raw).ok().single()
        history.record(tree.historyEntryFor(item)!!)
        assertEquals(C.TIME_UNSET, tree.resumptionItems()!!.startPositionMs)
    }

    @Test
    fun pagingSlicesChildren() = runTest {
        radio.setCategory(RadioCategory.POP, (1..5).map { station("p$it") })
        val id = MediaId.RadioCategoryNode(RadioCategory.POP).raw
        assertEquals(listOf("radio:station:p3", "radio:station:p4"), tree.children(id, page = 1, pageSize = 2).ok().map { it.mediaId })
        assertTrue(tree.children(id, page = 5, pageSize = 2).ok().isEmpty())
    }
}
