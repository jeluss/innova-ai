package com.innova.drive.data.localmedia

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.data.localmedia.db.LocalMediaDatabase
import com.innova.drive.data.localmedia.scan.MediaMetadata
import com.innova.drive.data.localmedia.scan.MetadataReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalMediaRepositoryImplTest {

    private lateinit var db: LocalMediaDatabase
    private lateinit var repo: LocalMediaRepositoryImpl
    private val tree = FakeDocumentTree()
    private val tags = ConcurrentHashMap<String, MediaMetadata>()
    private val reads = AtomicInteger()
    private val inFlight = AtomicInteger()
    private val maxInFlight = AtomicInteger()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var now = 1_000L

    private val reader = MetadataReader { uri ->
        val n = inFlight.incrementAndGet()
        maxInFlight.accumulateAndGet(n) { a, b -> maxOf(a, b) }
        Thread.sleep(5)
        reads.incrementAndGet()
        inFlight.decrementAndGet()
        tags.entries.firstOrNull { uri.endsWith(it.key) }?.value
    }

    private lateinit var music: String

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LocalMediaDatabase::class.java).allowMainThreadQueries().build()
        repo = LocalMediaRepositoryImpl(db, tree, reader, Dispatchers.IO, scope, TimeSource { now }).apply { autoEnrich = false }
        music = tree.tree("primary:Music")
        tree.file(music, "Barış Manço - Gülpembe.mp3")
        tree.file(music, "Albüm/01.flac")
        tree.file(music, "Video/Klip.mp4")
        tree.file(music, "Video/Klip.srt")
        tree.file(music, "notlar.txt", "text/plain")
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    @Test
    fun `add folder takes persistable permission and indexes media`() = runTest {
        val r = repo.addFolder(music) as DataResult.Success
        assertTrue(music in tree.granted)
        assertEquals("Music", r.data.name)
        assertEquals(3, r.data.itemCount)
        assertEquals(listOf(r.data), repo.folders.first())

        val audio = (repo.items(music, LocalMediaKind.AUDIO) as DataResult.Success).data
        assertEquals(listOf("01", "Barış Manço - Gülpembe"), audio.map { it.title }) // ordered by relative path
        assertTrue(audio.all { it.folderUri == music && it.artist == null && it.durationMs == null })
        val video = (repo.items(music, LocalMediaKind.VIDEO) as DataResult.Success).data.single()
        assertEquals("Klip", video.title)
        assertTrue(video.subtitleUri!!.endsWith("Klip.srt"))
        assertEquals(3, (repo.items(music) as DataResult.Success).data.size)
    }

    @Test
    fun `permission refused on add`() = runTest {
        tree.denyTake += music
        val r = repo.addFolder(music) as DataResult.Error
        assertEquals(AppError.PermissionDenied(music), r.error)
        assertTrue(repo.folders.first().isEmpty())
    }

    @Test
    fun `revoked permission marks folder unavailable and keeps it listed`() = runTest {
        repo.addFolder(music)
        tree.granted -= music
        assertEquals(AppError.PermissionDenied(music), (repo.items(music) as DataResult.Error).error)
        assertEquals(AppError.PermissionDenied(music), (repo.rescan() as DataResult.Error).error)
        assertEquals(1, repo.folders.first().size)
        assertFalse(db.dao().folder(music)!!.available)

        // re-granted (user picked the folder again)
        repo.addFolder(music)
        assertTrue(db.dao().folder(music)!!.available)
        assertEquals(3, (repo.items(music) as DataResult.Success).data.size)
    }

    @Test
    fun `unknown folder is NoData`() = runTest {
        assertEquals(AppError.NoData, (repo.items("content://nope") as DataResult.Error).error)
    }

    @Test
    fun `metadata is read lazily bounded and falls back to file name`() = runTest {
        repo.addFolder(music)
        tags["Gülpembe.mp3"] = MediaMetadata("Gülpembe", "Barış Manço", "2023", 245_000)
        tags["01.flac"] = MediaMetadata(null, "Sanatçı", null, 180_000)

        assertEquals(0, reads.get()) // nothing read during the scan
        assertEquals(2, repo.enrichMetadata(music, limit = 2))
        assertEquals(1, repo.enrichMetadata(music, limit = 2))
        assertEquals(0, repo.enrichMetadata(music, limit = 2))
        assertEquals(3, reads.get())
        assertTrue(maxInFlight.get() <= LocalMediaRepositoryImpl.METADATA_PARALLELISM)

        val items = (repo.items(music) as DataResult.Success).data.associateBy { it.uri.substringAfterLast("%2F") }
        val song = items.getValue("Barış Manço - Gülpembe.mp3")
        assertEquals("Gülpembe", song.title)
        assertEquals("Barış Manço", song.artist)
        assertEquals("2023", song.album)
        assertEquals(245_000L, song.durationMs)
        val flac = items.getValue("01.flac")
        assertEquals("01", flac.title) // no title tag → file name
        assertEquals("Sanatçı", flac.artist)
        val klip = items.getValue("Klip.mp4")
        assertEquals("Klip", klip.title) // unreadable → file name, never invented
        assertNull(klip.artist)
    }

    @Test
    fun `background enrichment runs after scan when enabled`() = runTest {
        repo.autoEnrich = true
        tags["Gülpembe.mp3"] = MediaMetadata("Gülpembe", "Barış Manço", null, 1000)
        repo.addFolder(music)
        repo.awaitEnrichment(music)
        assertEquals(3, reads.get())
        val song = (repo.items(music, LocalMediaKind.AUDIO) as DataResult.Success).data.first { it.artist != null }
        assertEquals("Gülpembe", song.title)
    }

    @Test
    fun `rescan keeps tags of unchanged files and drops deleted ones`() = runTest {
        repo.addFolder(music)
        tags["Gülpembe.mp3"] = MediaMetadata("Gülpembe", "Barış Manço", null, 1000)
        tags["01.flac"] = MediaMetadata("Bir", "X", null, 2000)
        repo.enrichMetadata(music, 10)
        val readsBefore = reads.get()

        tree.delete(music, "Video/Klip.mp4")
        tree.file(music, "Albüm/01.flac", modified = 99) // changed on disk
        tree.file(music, "Yeni.ogg")
        now += 10_000
        assertEquals(3, (repo.rescan() as DataResult.Success).data)
        assertEquals(3, repo.folders.first().single().itemCount)

        val byName = (repo.items(music) as DataResult.Success).data.associateBy { it.uri.substringAfterLast("%2F") }
        assertEquals(setOf("Barış Manço - Gülpembe.mp3", "01.flac", "Yeni.ogg"), byName.keys)
        assertEquals("Barış Manço", byName.getValue("Barış Manço - Gülpembe.mp3").artist) // kept
        assertEquals("01", byName.getValue("01.flac").title) // changed → pending again
        assertEquals(2, repo.enrichMetadata(music, 10)) // only the changed + new file are re-read
        assertEquals(readsBefore + 2, reads.get())
    }

    @Test
    fun `folderOf via index and via tree prefix`() = runTest {
        repo.addFolder(music)
        val item = (repo.items(music) as DataResult.Success).data.first()
        assertEquals(music, repo.folderOf(item.uri)!!.uri)
        // not indexed (e.g. added after the last scan) but inside the granted tree
        assertEquals(music, repo.folderOf("$music/document/primary%3AMusic%2Fnew.mp3")!!.uri)
        assertNull(repo.folderOf("content://com.android.externalstorage.documents/tree/primary%3AOther/document/x"))
    }

    @Test
    fun `positions persist and are removed with the folder`() = runTest {
        repo.addFolder(music)
        val uri = (repo.items(music) as DataResult.Success).data.first().uri
        assertEquals(0L, repo.lastPosition(uri))
        repo.savePosition(uri, 42_000)
        assertEquals(42_000L, repo.lastPosition(uri))
        repo.savePosition(uri, -5)
        assertEquals(0L, repo.lastPosition(uri))
        repo.savePosition(uri, 7_000)

        repo.removeFolder(music)
        assertFalse(music in tree.granted)
        assertTrue(repo.folders.first().isEmpty())
        assertEquals(0L, repo.lastPosition(uri))
        assertNull(repo.folderOf(uri))
    }

    @Test
    fun `rescan without folders`() = runTest {
        assertEquals(0, (repo.rescan() as DataResult.Success).data)
    }
}
