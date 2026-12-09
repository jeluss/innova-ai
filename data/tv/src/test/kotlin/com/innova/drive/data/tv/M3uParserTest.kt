package com.innova.drive.data.tv

import com.innova.drive.data.tv.m3u.HlsPlaylistDetectedException
import com.innova.drive.data.tv.m3u.M3uHeader
import com.innova.drive.data.tv.m3u.M3uParser
import java.io.Reader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    private val parser = M3uParser()

    private fun fixture(): Reader =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("m3u/edge_cases.m3u")).reader(Charsets.UTF_8)

    private fun parseFixture(): Triple<M3uHeader?, List<com.innova.drive.data.tv.m3u.M3uEntry>, M3uParser.Stats> {
        var header: M3uHeader? = null
        val stats = M3uParser.Stats()
        val list = fixture().use { parser.entries(it, "https://lists.example.org/tr/list.m3u", stats) { h -> header = h }.toList() }
        return Triple(header, list, stats)
    }

    @Test
    fun `header with BOM and CRLF exposes deduplicated EPG urls`() {
        val (header, _, _) = parseFixture()
        assertEquals(listOf("https://epg.example.org/guide.xml.gz", "https://epg.example.org/alt.xml"), header!!.epgUrls)
    }

    @Test
    fun `quoted attributes with commas and title with commas`() {
        val (_, list, _) = parseFixture()
        val trt = list[0]
        assertEquals("TRT 1 HD", trt.name)
        assertEquals("TRT1.tr", trt.tvgId)
        assertEquals("Ulusal, Genel", trt.groupTitle)
        assertEquals("https://logo.example.org/trt1.png", trt.tvgLogo)
        assertEquals("https://stream.example.org/trt1/index.m3u8", trt.url)

        val haber = list[1]
        assertEquals("Haber, Kanal: Canlı", haber.name)
        assertEquals("Haber, Kanal", haber.tvgName)
        assertEquals("haber.tr", haber.tvgId)
        assertEquals("HABER", haber.groupTitle)
        assertEquals("https://stream.example.org/haber.m3u8?token=abc,def", haber.url)
    }

    @Test
    fun `EXTVLCOPT user agent and referrer become http headers for that entry only`() {
        val (_, list, _) = parseFixture()
        assertEquals(mapOf("User-Agent" to "Mozilla/5.0 (X11; Linux) Test", "Referer" to "https://www.example.org/"), list[1].httpHeaders)
        assertTrue(list[0].httpHeaders.isEmpty())
        assertTrue(list[2].httpHeaders.isEmpty())
    }

    @Test
    fun `unquoted attributes and relative urls resolved against base`() {
        val (_, list, _) = parseFixture()
        val spor = list[2]
        assertEquals("spor1", spor.tvgId)
        assertEquals("Spor", spor.groupTitle)
        assertEquals("https://lists.example.org/tr/live/spor1.m3u8", spor.url)
        assertEquals("https://lists.example.org/abs/muzik.m3u8", list[3].url)
    }

    @Test
    fun `EXTGRP used when group-title missing`() {
        val (_, list, _) = parseFixture()
        assertEquals("Müzik Kanalı", list[3].name)
        assertEquals("Müzik", list[3].groupTitle)
    }

    @Test
    fun `DRM entries and unsupported schemes are skipped and counted`() {
        val (_, list, stats) = parseFixture()
        assertTrue(list.none { it.url.endsWith("drm.mpd") })
        assertTrue(list.none { it.url.startsWith("plugin://") })
        assertEquals(1, stats.skippedDrm)
        assertEquals(1, stats.skippedInvalidUrl)
        assertEquals(list.size, stats.entries)
    }

    @Test
    fun `url without EXTINF gets name from path`() {
        val (_, list, _) = parseFixture()
        val bare = list.single { it.url.contains("no-extinf") }
        assertEquals("channel.m3u8", bare.name)
        assertNull(bare.groupTitle)
    }

    @Test
    fun `empty title falls back to tvg-name and EXTHTTP headers are whitelisted`() {
        val (_, list, _) = parseFixture()
        val izmir = list.single { it.url.endsWith("izmir.ts") }
        assertEquals("İzmir TV", izmir.name)
        assertEquals("İZMİR.tr", izmir.tvgId)
        assertEquals(mapOf("User-Agent" to "ExtHttpAgent/1.0", "Referer" to "https://ref.example.org/"), izmir.httpHeaders)
        val rtmp = list.single { it.url.startsWith("rtmp://") }
        assertEquals("Belgesel", rtmp.name)
    }

    @Test
    fun `fixture yields exactly the playable entries in order`() {
        val (_, list, _) = parseFixture()
        assertEquals(
            listOf("TRT 1 HD", "Haber, Kanal: Canlı", "Spor 1", "Müzik Kanalı", "channel.m3u8", "İzmir TV", "Belgesel"),
            list.map { it.name },
        )
    }

    @Test
    fun `relative url without http base is skipped`() {
        val (_, list) = parser.parseAll("#EXTM3U\n#EXTINF:-1,Rel\nlive/rel.m3u8\n#EXTINF:-1,Abs\nhttp://a.example/x.m3u8\n", baseUrl = "content://x/y")
        assertEquals(listOf("Abs"), list.map { it.name })
    }

    @Test
    fun `CR only line endings and missing EXTM3U header`() {
        val (header, list) = parser.parseAll("#EXTINF:-1 group-title=\"Haber\",A\rhttp://a.example/a\r#EXTINF:-1,B\rhttp://a.example/b")
        assertNull(header)
        assertEquals(listOf("A", "B"), list.map { it.name })
    }

    @Test
    fun `unterminated quote does not crash`() {
        val (_, list) = parser.parseAll("#EXTM3U\n#EXTINF:-1 tvg-name=\"Broken,Name\nhttp://a.example/a\n")
        assertEquals(1, list.size)
        assertEquals("Broken,Name", list[0].name)
    }

    @Test(expected = HlsPlaylistDetectedException::class)
    fun `HLS master playlist is detected`() {
        parser.parseAll("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000\nlow.m3u8\n")
    }

    @Test
    fun `large list is streamed lazily`() {
        // 100k entries generated on the fly; the parser must produce the first entry before reading everything.
        var produced = 0
        val reader = object : Reader() {
            private var line = 0
            private var buf = "#EXTM3U\n"
            private var pos = 0
            override fun read(cbuf: CharArray, off: Int, len: Int): Int {
                if (pos >= buf.length) {
                    if (line >= 100_000) return -1
                    buf = "#EXTINF:-1 group-title=\"G\",Ch $line\nhttp://h.example/$line.m3u8\n"
                    pos = 0
                    line++
                    produced = line
                }
                val n = minOf(len, buf.length - pos)
                buf.toCharArray(cbuf, off, pos, pos + n)
                pos += n
                return n
            }
            override fun close() = Unit
        }
        val it = parser.entries(reader).iterator()
        assertEquals("Ch 0", it.next().name)
        assertTrue("reader consumed too much: $produced", produced < 2_000)
        var rest = 0
        while (it.hasNext()) { it.next(); rest++ }
        assertEquals(99_999, rest)
    }
}
