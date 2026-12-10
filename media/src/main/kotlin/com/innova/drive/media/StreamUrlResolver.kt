package com.innova.drive.media

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import java.util.Locale

/**
 * Some station URLs point to a playlist file (`.pls`, plain `.m3u`) instead of the audio stream. ExoPlayer cannot
 * play those (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED), so the first http(s) entry is played instead. An `.m3u`
 * that turns out to be HLS (`#EXT-X-` tags) is kept as is and marked as HLS.
 *
 * [fetch] returns the (small) playlist text or null; it is the service's OkHttp client with tight limits.
 */
class StreamUrlResolver(private val fetch: suspend (url: String) -> String?) {

    suspend fun resolve(item: MediaItem): MediaItem {
        val config = item.localConfiguration ?: return item
        if (config.mimeType == MimeTypes.APPLICATION_M3U8) return item
        val uri = config.uri
        val kind = playlistKind(uri) ?: return item
        val body = runCatching { fetch(uri.toString()) }.getOrNull() ?: return item
        return when (kind) {
            Kind.PLS -> parsePls(body)?.let { item.buildUpon().setUri(it).setMimeType(null).build() } ?: item
            Kind.M3U -> if (isHls(body)) {
                item.buildUpon().setMimeType(MimeTypes.APPLICATION_M3U8).build()
            } else {
                parseM3u(body)?.let { item.buildUpon().setUri(it).setMimeType(null).build() } ?: item
            }
        }
    }

    enum class Kind { PLS, M3U }

    companion object {
        /** Playlist responses larger than this are not playlists we can use. */
        const val MAX_PLAYLIST_BYTES = 64 * 1024L

        fun playlistKind(uri: Uri): Kind? {
            if (uri.scheme != "http" && uri.scheme != "https") return null
            val path = (uri.path ?: return null).lowercase(Locale.ROOT)
            return when {
                path.endsWith(".pls") -> Kind.PLS
                path.endsWith(".m3u") -> Kind.M3U
                else -> null
            }
        }

        fun isHls(body: String): Boolean = body.contains("#EXT-X-")

        /** `[playlist]` / `File1=http://…` → first http(s) URL by entry number. */
        fun parsePls(body: String): String? = body.lineSequence()
            .map { it.trim() }
            .mapNotNull { line ->
                val m = PLS_FILE.matchEntire(line) ?: return@mapNotNull null
                m.groupValues[1].toIntOrNull()?.let { it to m.groupValues[2].trim() }
            }
            .filter { isHttp(it.second) }
            .sortedBy { it.first }
            .firstOrNull()?.second

        /** First non-comment http(s) line of an extended or plain M3U. */
        fun parseM3u(body: String): String? = body.lineSequence()
            .map { it.trim().removePrefix("﻿") }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("#") && isHttp(it) }

        private fun isHttp(s: String): Boolean = s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true)

        private val PLS_FILE = Regex("(?i)^File(\\d+)\\s*=\\s*(.+)$")
    }
}
