package com.innova.drive.data.tv.community

import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.data.tv.community.TurkishFreeChannels.Category
import com.innova.drive.data.tv.community.TurkishFreeChannels.Decision
import com.innova.drive.data.tv.community.TurkishFreeChannels.Hint
import com.innova.drive.data.tv.community.TurkishFreeChannels.Rejection
import com.innova.drive.data.tv.m3u.M3uEntry
import com.innova.drive.data.tv.m3u.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishFreeChannelsTest {

    /** Unmodified iptv-org `countries/tr.m3u` downloaded on 2026-12-09 (187 entries). */
    private fun snapshot(): List<M3uEntry> {
        val stream = requireNotNull(javaClass.classLoader!!.getResourceAsStream("m3u/iptv_org_tr_20261209.m3u"))
        return stream.reader().use { M3uParser().entries(it).toList() }
    }

    private fun entry(name: String, url: String, tvgId: String? = null, headers: Map<String, String> = emptyMap()) =
        M3uEntry(name, url, tvgId, null, null, null, headers, emptyMap())

    @Test
    fun `real iptv-org snapshot keeps only allowlisted free-to-air channels`() {
        val accepted = TurkishFreeChannels.filter(snapshot().asSequence())
        val names = accepted.map { it.name }
        println("ACCEPTED ${accepted.size}: " + accepted.joinToString(" | ") { "${it.name} [${it.groupTitle}] ${it.url}" })
        for (n in listOf("TRT 1", "TRT Haber", "ATV", "A Haber", "Halk TV", "Bloomberg HT", "TBMM TV", "Diyanet TV", "Tele1")) {
            assertTrue("$n missing from $names", n in names)
        }
        assertEquals(names.size, names.toSet().size)
        accepted.forEach { assertTrue(it.url, TurkishFreeChannels.isAcceptableUrl(it.url)) }
        assertTrue(accepted.all { a -> TurkishFreeChannels.ALLOWLIST.values.any { it.displayName == a.name } })
    }

    @Test
    fun `pay and subscription channels are dropped`() {
        val accepted = TurkishFreeChannels.filter(snapshot().asSequence()).map { it.name.lowercase() }
        for (pay in listOf("bein", "eurosport", "bbc", "disney", "cartoon", "babytv", "national geographic", "fx", "tivibu", "viasat", "moviesmart")) {
            assertFalse("$pay leaked into $accepted", accepted.any { it.contains(pay) })
        }
        val decisions = snapshot().associate { it.name to TurkishFreeChannels.decide(it) }
        assertEquals(Decision.Reject(Rejection.PAY_CHANNEL), decisions.getValue("beIN Sports 1 Turk (1080p)"))
        assertEquals(Decision.Reject(Rejection.PAY_CHANNEL), decisions.getValue("Disney Jr. (Turkiye) (1080p) [Geo-blocked]"))
        assertEquals(Decision.Reject(Rejection.PAY_CHANNEL), decisions.getValue("FX (Turkiye) [Geo-blocked]"))
        assertEquals(Decision.Reject(Rejection.PAY_CHANNEL), decisions.getValue("Cartoon Network (Turkiye)"))
        assertEquals(Decision.Reject(Rejection.PAY_CHANNEL), decisions.getValue("Tivibu Spor (1080p)"))
    }

    @Test
    fun `pay brand is dropped even with an allowlisted tvg-id`() {
        val d = TurkishFreeChannels.decide(entry("beIN Sports Haber", "https://cdn.example.com/a.m3u8", tvgId = "TRTHaber.tr@SD"))
        assertEquals(Decision.Reject(Rejection.PAY_CHANNEL), d)
    }

    @Test
    fun `channels rejected earlier for tokens stay excluded`() {
        val d = TurkishFreeChannels.decide(entry("Show TV (1080p)", "https://cdn.example.com/showtv/showtv.m3u8", tvgId = "ShowTV.tr@SD"))
        assertEquals(Decision.Reject(Rejection.PREVIOUSLY_REJECTED), d)
        val names = TurkishFreeChannels.filter(snapshot().asSequence()).map { it.name }
        for (n in listOf("Show TV", "Kanal D", "TV8", "Star TV", "NTV", "CNN Türk")) assertFalse("$n accepted", n in names)
    }

    @Test
    fun `url policy rejects tokens relays proxies and bare ips`() {
        val ok = TurkishFreeChannels::isAcceptableUrl
        assertTrue(ok("https://tv-trthaber.medya.trt.com.tr/master.m3u8"))
        assertTrue(ok("http://stream.example.com.tr:1935/tv41/bant1/TV41.m3u8"))
        assertFalse(ok("https://dogus.daioncdn.net/ntv/ntv.m3u8?app=ntv_web"))
        assertFalse(ok("https://tv8.daioncdn.net/tv8/tv8.m3u8?app=7ddc&ce=3"))
        assertFalse(ok("http://85.117.61.84/cnnturk/index.m3u8"))
        assertFalse(ok("https://raw.githubusercontent.com/someone/stream/main/szchd.m3u8"))
        assertFalse(ok("https://x.y.workers.dev/?url=https%3A%2F%2Fvavoo.to%2Fplay"))
        assertFalse(ok("https://tv.ensonhaber.com/haberturk/haberturk.m3u8"))
        assertFalse(ok("rtmp://example.com/live"))
        assertFalse(ok("https://user:pw@example.com/a.m3u8"))
        assertFalse(ok("not a url"))
    }

    @Test
    fun `entries needing spoofed headers are dropped`() {
        val d = TurkishFreeChannels.decide(entry("TRT 1", "https://example.com/trt1.m3u8", "TRT1.tr@HD", mapOf("User-Agent" to "Mozilla/5.0")))
        assertEquals(Decision.Reject(Rejection.NEEDS_HEADERS), d)
    }

    @Test
    fun `labels map hints categories and groups`() {
        val geo = TurkishFreeChannels.decide(entry("TRT 2 (1440p) [Geo-blocked]", "https://tv-trt2.medya.trt.com.tr/master.m3u8", "TRT2.tr@SD"))
        val a = (geo as Decision.Accept).channel
        assertEquals("TRT 2", a.name)
        assertEquals(listOf(Hint.GEO_BLOCKED), a.hints)
        assertEquals("Ulusal · Bölge kısıtlı", a.groupTitle)
        assertEquals(ChannelGroup.GENERAL, a.category.group)

        val n247 = TurkishFreeChannels.decide(entry("360 (720p) [Not 24/7]", "https://turkmedya-live.ercdn.net/tv360/tv360.m3u8", "360.tr@SD")) as Decision.Accept
        assertEquals("Haber · 7/24 değil", n247.channel.groupTitle)
        assertEquals(ChannelGroup.NEWS, n247.channel.category.group)

        assertEquals(ChannelGroup.NEWS, Category.ECONOMY.group)
        assertEquals(ChannelGroup.KIDS, Category.KIDS.group)
        assertEquals(ChannelGroup.DOCUMENTARY, Category.DOCUMENTARY.group)
    }

    @Test
    fun `name fallback only without tvg-id`() {
        val byName = TurkishFreeChannels.decide(entry("Halk TV SD (1080p)", "https://halktv-live.daioncdn.net/halktv/halktv.m3u8")) as? Decision.Accept
        // "Halk TV SD" keys to "halktv" once the quality token is dropped.
        assertEquals("Halk TV", byName?.channel?.name)
        assertEquals(
            Decision.Reject(Rejection.NOT_ALLOWLISTED),
            TurkishFreeChannels.decide(entry("ATV", "https://example.com/atv.m3u8", "ATVAvrupa.tr@SD")),
        )
    }

    @Test
    fun `result is sorted by category`() {
        val accepted = TurkishFreeChannels.filter(snapshot().asSequence())
        assertEquals(accepted.sortedBy { it.category.ordinal }.map { it.category }, accepted.map { it.category })
        assertEquals("TRT 1", accepted.first().name)
    }
}
