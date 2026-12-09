package com.innova.drive.data.tv

import com.innova.drive.core.model.ChannelGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class TurkishTextTest {

    @Test
    fun `dotted and dotless i fold together`() {
        assertEquals("istanbul", TurkishText.fold("İSTANBUL"))
        assertEquals("istanbul", TurkishText.fold("ISTANBUL"))
        assertEquals("istanbul", TurkishText.fold("ıstanbul"))
        assertEquals("iptv", TurkishText.fold("IPTV"))
    }

    @Test
    fun `diacritics and whitespace are normalized`() {
        assertEquals("trt cocuk", TurkishText.fold("  TRT   Çocuk "))
        assertEquals("muzik sogus", TurkishText.fold("Müzik Şoğuş"))
        // Decomposed input (i + combining dot above) folds the same as precomposed İ.
        assertEquals("izmir", TurkishText.fold("İzmir"))
    }

    @Test
    fun `channel key drops punctuation and quality suffixes`() {
        assertEquals("trt1", TurkishText.channelKey("TRT 1 HD"))
        assertEquals("trt1", TurkishText.channelKey("trt-1"))
        assertEquals("muzikkanali", TurkishText.channelKey("MÜZİK KANALI FHD"))
        assertEquals("hd", TurkishText.channelKey("HD")) // never reduced to empty
    }

    @Test
    fun `like escaping`() {
        assertEquals("100\\% \\_x\\\\", TurkishText.escapeLike("100% _x\\"))
    }

    @Test
    fun `group mapping covers Turkish and English titles`() {
        assertEquals(ChannelGroup.NEWS, ChannelGroupMapper.map("HABER"))
        assertEquals(ChannelGroup.NEWS, ChannelGroupMapper.map("Haberler"))
        assertEquals(ChannelGroup.NEWS, ChannelGroupMapper.map("World News"))
        assertEquals(ChannelGroup.SPORTS, ChannelGroupMapper.map("SPOR"))
        assertEquals(ChannelGroup.SPORTS, ChannelGroupMapper.map("Sports"))
        assertEquals(ChannelGroup.MUSIC, ChannelGroupMapper.map("MÜZİK"))
        assertEquals(ChannelGroup.MUSIC, ChannelGroupMapper.map("Music"))
        assertEquals(ChannelGroup.KIDS, ChannelGroupMapper.map("ÇOCUK"))
        assertEquals(ChannelGroup.KIDS, ChannelGroupMapper.map("Kids"))
        assertEquals(ChannelGroup.DOCUMENTARY, ChannelGroupMapper.map("BELGESEL"))
        assertEquals(ChannelGroup.DOCUMENTARY, ChannelGroupMapper.map("Documentary"))
        assertEquals(ChannelGroup.GENERAL, ChannelGroupMapper.map("Ulusal"))
        assertEquals(ChannelGroup.GENERAL, ChannelGroupMapper.map(null))
        assertEquals(ChannelGroup.GENERAL, ChannelGroupMapper.map("  "))
        assertEquals(ChannelGroup.OTHER, ChannelGroupMapper.map("Film"))
        assertEquals(ChannelGroup.OTHER, ChannelGroupMapper.map("Kidnapping Stories"))
    }
}
