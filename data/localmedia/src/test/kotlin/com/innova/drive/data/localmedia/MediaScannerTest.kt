package com.innova.drive.data.localmedia

import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.data.localmedia.scan.DocEntry
import com.innova.drive.data.localmedia.scan.MediaScanner
import com.innova.drive.data.localmedia.scan.MediaTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaScannerTest {

    @Test
    fun `classification by extension then by known mime`() {
        assertEquals(LocalMediaKind.AUDIO, MediaTypes.classify("a.MP3", null))
        listOf("flac", "aac", "m4a", "ogg", "opus", "wav").forEach {
            assertEquals(it, LocalMediaKind.AUDIO, MediaTypes.classify("x.$it", "application/octet-stream"))
        }
        listOf("mp4", "mkv", "webm", "3gp").forEach { assertEquals(it, LocalMediaKind.VIDEO, MediaTypes.classify("x.$it", null)) }
        assertEquals(LocalMediaKind.AUDIO, MediaTypes.classify("noext", "audio/mpeg"))
        assertEquals(LocalMediaKind.VIDEO, MediaTypes.classify("noext", "video/x-matroska"))
        assertEquals(LocalMediaKind.AUDIO, MediaTypes.classify("noext", "audio/ogg; codecs=opus"))
        // not playable / not media
        assertNull(MediaTypes.classify("list.m3u", "audio/x-mpegurl"))
        assertNull(MediaTypes.classify("song.wma", "audio/x-ms-wma"))
        assertNull(MediaTypes.classify("cover.jpg", "image/jpeg"))
        assertNull(MediaTypes.classify("film.srt", "application/x-subrip"))
        assertNull(MediaTypes.classify(".hidden", null))
        assertTrue(MediaTypes.isSubtitle("A.VTT"))
    }

    private fun sub(name: String) = DocEntry("id/$name", name, "application/x-subrip", 10, 1)

    @Test
    fun `subtitle matching prefers exact name then Turkish then srt`() {
        val subs = listOf(sub("Film.en.srt"), sub("Film.tr.vtt"), sub("Film.tr.srt"), sub("Other.srt"))
        assertEquals("Film.tr.srt", MediaScanner.matchSubtitle("Film.mkv", subs)!!.name)
        assertEquals("Film.vtt", MediaScanner.matchSubtitle("film.MP4", subs + sub("Film.vtt"))!!.name)
        assertEquals("Film.srt", MediaScanner.matchSubtitle("Film.mp4", subs + sub("Film.vtt") + sub("Film.srt"))!!.name)
        assertEquals("Film.en.srt", MediaScanner.matchSubtitle("Film.mp4", listOf(sub("Film.en.srt")))!!.name)
        assertNull(MediaScanner.matchSubtitle("Film 2.mp4", subs))
        assertNull(MediaScanner.matchSubtitle("Fil.mp4", subs)) // "Film.tr.srt" must not match base "Fil"
    }

    @Test
    fun `recursive scan with subtitles hidden folders depth and ordering`() {
        val tree = FakeDocumentTree()
        val uri = tree.tree("primary:Media")
        tree.granted += uri
        tree.file(uri, "b.mp3")
        tree.file(uri, "A.flac")
        tree.file(uri, "Albüm/01 - Giriş.m4a")
        tree.file(uri, "Albüm/cover.jpg", "image/jpeg")
        tree.file(uri, "Filmler/Yol.mkv")
        tree.file(uri, "Filmler/Yol.tr.srt")
        tree.file(uri, "Filmler/Yol.en.srt")
        tree.file(uri, "Filmler/Klip.mp4")
        tree.file(uri, ".thumbnails/x.mp4")
        tree.file(uri, "a/b/c/deep.mp3")

        val result = MediaScanner(tree, maxDepth = 2).scan(uri)
        assertFalse(result.truncated)
        assertEquals(
            listOf("a.flac", "albüm/01 - giriş.m4a", "b.mp3", "filmler/klip.mp4", "filmler/yol.mkv"),
            result.items.map { it.sortKey }.sorted(),
        )
        val yol = result.items.single { it.displayName == "Yol.mkv" }
        assertEquals(LocalMediaKind.VIDEO, yol.kind)
        assertTrue(yol.subtitleUri!!.endsWith("Yol.tr.srt"))
        assertTrue(yol.uri.startsWith("$uri/document/"))
        assertNull(result.items.single { it.displayName == "Klip.mp4" }.subtitleUri)
        // one query per directory visited: root, Albüm, Filmler, a, a/b (depth 2) — not per file
        assertEquals(5, tree.childrenQueries)
    }

    @Test
    fun `scan is bounded`() {
        val tree = FakeDocumentTree()
        val uri = tree.tree("primary:Many")
        tree.granted += uri
        repeat(30) { tree.file(uri, "t$it.mp3") }
        val result = MediaScanner(tree, maxItems = 10).scan(uri)
        assertTrue(result.truncated)
        assertEquals(10, result.items.size)
    }
}
