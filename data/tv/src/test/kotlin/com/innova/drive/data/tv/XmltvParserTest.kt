package com.innova.drive.data.tv

import com.innova.drive.data.tv.epg.XmltvParser
import com.innova.drive.data.tv.epg.XmltvTime
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class XmltvParserTest {

    private fun fixtureBytes(): ByteArray =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("epg/guide.xml")).use { it.readBytes() }

    private suspend fun parse(bytes: ByteArray): Triple<List<XmltvParser.Event.Channel>, List<XmltvParser.Event.Programme>, XmltvParser.Stats> {
        val channels = mutableListOf<XmltvParser.Event.Channel>()
        val programmes = mutableListOf<XmltvParser.Event.Programme>()
        val stats = XmltvParser.Stats()
        XmltvParser().parse(ByteArrayInputStream(bytes), stats) { e ->
            when (e) {
                is XmltvParser.Event.Channel -> channels += e
                is XmltvParser.Event.Programme -> programmes += e
            }
        }
        return Triple(channels, programmes, stats)
    }

    @Test
    fun `time format with positive negative and missing offsets`() {
        assertEquals(Instant.parse("2026-12-09T07:00:00Z"), XmltvTime.parse("20261209100000 +0300"))
        assertEquals(Instant.parse("2026-12-09T14:00:00Z"), XmltvTime.parse("20261209090000 -0500"))
        assertEquals(Instant.parse("2026-12-09T09:00:00Z"), XmltvTime.parse("20261209090000"))
        assertEquals(Instant.parse("2026-12-09T06:30:00Z"), XmltvTime.parse("202612091000 +03:30"))
        assertEquals(Instant.parse("2026-12-09T09:00:00Z"), XmltvTime.parse("20261209090000 Z"))
        assertNull(XmltvTime.parse("garbage"))
        assertNull(XmltvTime.parse("20261340000000 +0000")) // month 13
        assertNull(XmltvTime.parse(null))
    }

    @Test
    fun `channels with display names are parsed`() = runTest {
        val (channels, _, _) = parse(fixtureBytes())
        assertEquals(listOf("TRT1.tr", "xmltv.haber", "muzik.xmltv", "unrelated.channel"), channels.map { it.channel.id })
        assertEquals(listOf("Haber, Kanal", "HABER"), channels[1].channel.displayNames)
    }

    @Test
    fun `programmes converted to UTC instants with preferred language title`() = runTest {
        val (_, programmes, _) = parse(fixtureBytes())
        val first = programmes.first { it.programme.channelId == "TRT1.tr" }.programme
        assertEquals("Sabah Haberleri", first.title)
        assertEquals("Günün haberleri & hava durumu", first.description)
        assertEquals(Instant.parse("2026-12-09T07:00:00Z"), first.start)
        assertEquals(Instant.parse("2026-12-09T09:00:00Z"), first.end)
        val utc = programmes.single { it.programme.channelId == "xmltv.haber" }.programme
        assertEquals(Instant.parse("2026-12-09T09:00:00Z"), utc.start)
    }

    @Test
    fun `missing stop uses next start and last open ended programme is dropped`() = runTest {
        val (_, programmes, _) = parse(fixtureBytes())
        val muzik = programmes.filter { it.programme.channelId == "muzik.xmltv" }.map { it.programme }
        assertEquals(1, muzik.size)
        assertEquals("Open Ended 1", muzik[0].title)
        assertEquals(Instant.parse("2026-12-09T14:00:00Z"), muzik[0].start)
        assertEquals(Instant.parse("2026-12-09T16:00:00Z"), muzik[0].end)
    }

    @Test
    fun `invalid programmes are counted not emitted`() = runTest {
        val (_, programmes, stats) = parse(fixtureBytes())
        // invalid start, stop before start, trailing open-ended
        assertEquals(3, stats.skippedInvalid)
        assertEquals(programmes.size, stats.programmes)
        assertEquals(7, programmes.size)
    }

    @Test
    fun `gzip input detected by magic bytes`() = runTest {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(fixtureBytes()) }
        val (channels, programmes, _) = parse(bos.toByteArray())
        assertEquals(4, channels.size)
        assertEquals(7, programmes.size)
    }
}
