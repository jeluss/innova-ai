package com.innova.drive.data.youtube

import com.innova.drive.core.model.YouTubeChannel

/**
 * Optional one-tap suggestions (nothing is followed automatically). Each id was checked on 2026-12-09 18:29 UTC:
 * `https://www.youtube.com/feeds/videos.xml?channel_id=<id>` returned HTTP 200 with 15 entries and the feed `<title>`
 * below, which matches the broadcaster. Titles are exactly what the feed reported. See `docs/API_RESEARCH-tv.md`.
 */
internal object SuggestedChannels {
    const val VERIFIED_ON = "2026-12-09"

    val verified: List<YouTubeChannel> = listOf(
        YouTubeChannel("UCBgTP2LOFVPmq15W-RH-WXA", "TRT Haber", null),
        YouTubeChannel("UC9TDTjbOjFB9jADmPhSAPsw", "NTV", null),
        YouTubeChannel("UCV6zcRug6Hqp1UX_FdyUeBg", "CNN TÜRK", null),
        YouTubeChannel("UCn6dNfiRE_Xunu7iMyvD7AA", "Habertürk TV", null),
        YouTubeChannel("UCOulx_rep5O4i9y6AyDqVvw", "SÖZCÜ Televizyonu", null),
        YouTubeChannel("UCndsdUW_oPLqpQJY9J8oIRg", "TV100", null),
        YouTubeChannel("UCKQhfw-lzz0uKnE1fY1PsAA", "A Haber", null),
    )
}
