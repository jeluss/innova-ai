package com.innova.drive.data.youtube

import com.innova.drive.core.model.YouTubeLinks
import com.innova.drive.core.model.YouTubeLinks.ChannelRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinksTest {
    private val id = "DiTABxPbMow"

    @Test
    fun `video ids from every supported link shape`() {
        for (link in listOf(
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=Xyz123",
            "https://www.youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?feature=share&v=$id&t=42",
            "https://youtube.com/shorts/$id?si=abc",
            "https://www.youtube.com/live/$id?feature=shared",
            "https://www.youtube.com/embed/$id",
            "youtube.com/watch?v=$id",
            "Bu videoyu izle: https://youtu.be/$id\nYouTube ile paylaşıldı",
            id,
        )) {
            assertEquals(link, id, YouTubeLinks.videoId(link))
        }
    }

    @Test
    fun `non youtube or malformed links give null`() {
        assertNull(YouTubeLinks.videoId("https://example.com/watch?v=$id"))
        assertNull(YouTubeLinks.videoId("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeLinks.videoId("https://www.youtube.com/@trthaber"))
        assertNull(YouTubeLinks.videoId("merhaba dünya"))
        assertNull(YouTubeLinks.videoId(""))
    }

    @Test
    fun `channel references`() {
        val cid = "UCBgTP2LOFVPmq15W-RH-WXA"
        assertEquals(ChannelRef.Id(cid), YouTubeLinks.channelRef(cid))
        assertEquals(ChannelRef.Id(cid), YouTubeLinks.channelRef("https://www.youtube.com/channel/$cid"))
        assertEquals(ChannelRef.Id(cid), YouTubeLinks.channelRef("https://m.youtube.com/channel/$cid/videos"))
        assertEquals(ChannelRef.Id(cid), YouTubeLinks.channelRef("youtube.com/channel/$cid"))
        assertEquals(ChannelRef.Id(cid), YouTubeLinks.channelRef("https://www.youtube.com/feeds/videos.xml?channel_id=$cid"))
        assertEquals(ChannelRef.Handle("@trthaber"), YouTubeLinks.channelRef("@trthaber"))
        assertEquals(ChannelRef.Handle("@trthaber"), YouTubeLinks.channelRef("https://youtube.com/@trthaber?si=abc"))
        assertNull(YouTubeLinks.channelRef("https://www.youtube.com/watch?v=$id"))
        assertNull(YouTubeLinks.channelRef("https://example.com/channel/$cid"))
        assertNull(YouTubeLinks.channelRef("TRT Haber"))
    }
}
