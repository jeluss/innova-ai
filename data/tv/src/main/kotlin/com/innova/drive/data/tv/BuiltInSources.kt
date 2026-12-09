package com.innova.drive.data.tv

import com.innova.drive.core.model.ChannelGroup

/**
 * Optional built-in playlists. Nothing here is added automatically: the UI offers
 * "Resmî yayınlar" and the user adds it with one tap via
 * `tvRepository.importPlaylist(context.getString(BuiltInSources.OFFICIAL_NAME_RES), BuiltInSources.OFFICIAL_URI)`.
 *
 * Every stream below:
 *  - is published by the broadcaster itself (TRT) on its own website/platform,
 *  - is not DRM protected and its official player does not attach client-side video ads
 *    (TRT 1 uses server-side ad insertion, so ads remain part of the stream),
 *  - was verified with curl on [VERIFIED_ON] (master playlist + variant playlist + first media segment).
 * Details, sources and rejected candidates: `docs/API_RESEARCH-tv.md`.
 */
object BuiltInSources {
    /** Pseudo-URI understood by `TvRepositoryImpl.importPlaylist`/`refreshPlaylist`. */
    const val OFFICIAL_URI = "innova-builtin://resmi-yayinlar"

    /** String resource with the Turkish playlist name "Resmî yayınlar". */
    val OFFICIAL_NAME_RES: Int = R.string.tv_builtin_official_name

    const val VERIFIED_ON = "2026-12-09"

    data class BuiltInChannel(
        val name: String,
        val streamUrl: String,
        val group: ChannelGroup,
        val groupTitle: String,
        /** Official page where the broadcaster publishes this stream. */
        val sourcePage: String,
    )

    val official: List<BuiltInChannel> = listOf(
        BuiltInChannel(
            name = "TRT 1",
            streamUrl = "https://trt.daioncdn.net/trt-1/master.m3u8?app=clean",
            group = ChannelGroup.GENERAL,
            groupTitle = "Ulusal",
            sourcePage = "https://www.tabii.com/tr/watch/live/trt1",
        ),
        BuiltInChannel(
            name = "TRT Haber",
            streamUrl = "https://tv-trthaber.medya.trt.com.tr/master.m3u8",
            group = ChannelGroup.NEWS,
            groupTitle = "Haber",
            sourcePage = "https://www.trthaber.com/canli-yayin-izle.html",
        ),
        BuiltInChannel(
            name = "TRT World",
            streamUrl = "https://tv-trtworld.medya.trt.com.tr/master.m3u8",
            group = ChannelGroup.NEWS,
            groupTitle = "Haber",
            sourcePage = "https://www.trtworld.com/live",
        ),
        BuiltInChannel(
            name = "TRT Arabi",
            streamUrl = "https://tv-trtarabi.medya.trt.com.tr/master.m3u8",
            group = ChannelGroup.NEWS,
            groupTitle = "Haber",
            sourcePage = "https://www.trtarabi.com/live",
        ),
    )

    fun isBuiltIn(uri: String): Boolean = uri.startsWith("innova-builtin://")

    /** Renders a built-in list as M3U so it goes through the same parser/import path as user playlists. */
    fun m3uFor(uri: String): String? = when (uri) {
        OFFICIAL_URI -> buildString {
            append("#EXTM3U\n")
            for (c in official) {
                append("#EXTINF:-1 tvg-name=\"").append(c.name).append("\" group-title=\"").append(c.groupTitle)
                    .append("\",").append(c.name).append('\n')
                append(c.streamUrl).append('\n')
            }
        }
        else -> null
    }
}
