package com.innova.drive.data.tv.m3u

import java.io.BufferedReader
import java.io.Reader
import java.net.URI

/** `#EXTM3U` header attributes. */
data class M3uHeader(
    /** XMLTV guide URLs from `url-tvg`, `x-tvg-url` or `tvg-url` (comma separated lists are split). */
    val epgUrls: List<String>,
    val attributes: Map<String, String>,
)

/** One playable entry of an M3U/M3U8 channel list. */
data class M3uEntry(
    val name: String,
    val url: String,
    val tvgId: String?,
    val tvgName: String?,
    val tvgLogo: String?,
    val groupTitle: String?,
    val httpHeaders: Map<String, String>,
    /** All `#EXTINF` attributes, keys lower-cased. */
    val attributes: Map<String, String>,
)

/** Thrown when the input is an HLS media/master playlist (a single stream), not a channel list. */
class HlsPlaylistDetectedException : IllegalArgumentException("Input is an HLS stream playlist, not a channel list")

/**
 * Streaming parser for IPTV channel lists (M3U / M3U8, "extended M3U" dialect used by IPTV players).
 *
 * - Never loads the whole document: entries are produced lazily line by line, so lists with tens of thousands of
 *   channels can be persisted in batches.
 * - Handles UTF-8 BOM, CRLF/CR line endings, quoted attribute values containing commas or spaces, single quotes,
 *   unquoted values, `#EXTGRP`, `#EXTVLCOPT:http-user-agent|http-referrer|http-origin`, `#EXTHTTP:{json}` and
 *   relative URLs (resolved against [baseUrl] when it is http(s)).
 * - Entries protected by DRM (`#KODIPROP:inputstream.adaptive.license_*`) are skipped: the app never handles DRM keys.
 * - Only http(s), rtsp and rtmp(s) URLs are accepted.
 */
class M3uParser {

    /** Result counters, filled while the sequence is consumed. */
    class Stats {
        var entries: Int = 0
            internal set
        var skippedDrm: Int = 0
            internal set
        var skippedInvalidUrl: Int = 0
            internal set
    }

    /**
     * Returns a lazy sequence of entries. [onHeader] is invoked (at most once) when the `#EXTM3U` line is read.
     * The sequence throws [HlsPlaylistDetectedException] if the input is an HLS stream playlist.
     * The caller owns [reader] and must close it after consuming the sequence.
     */
    fun entries(
        reader: Reader,
        baseUrl: String? = null,
        stats: Stats = Stats(),
        onHeader: (M3uHeader) -> Unit = {},
    ): Sequence<M3uEntry> = sequence {
        val br = reader as? BufferedReader ?: BufferedReader(reader, 64 * 1024)
        val base = baseUrl?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            ?.let { runCatching { URI(it) }.getOrNull() }

        var first = true
        var pendingInfo: ExtInf? = null
        var pendingGroup: String? = null
        val pendingHeaders = LinkedHashMap<String, String>()
        var pendingDrm = false

        fun reset() {
            pendingInfo = null; pendingGroup = null; pendingHeaders.clear(); pendingDrm = false
        }

        while (true) {
            var line = br.readLine() ?: break
            if (first) {
                line = line.removePrefix("﻿")
                first = false
            }
            line = line.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#")) {
                val upper = line.uppercase()
                when {
                    upper.startsWith("#EXTM3U") -> onHeader(parseHeader(line.substring(7)))
                    upper.startsWith("#EXTINF:") -> pendingInfo = parseExtInf(line.substring(8))
                    upper.startsWith("#EXTGRP:") -> pendingGroup = line.substring(8).trim().ifEmpty { null }
                    upper.startsWith("#EXTVLCOPT:") -> parseVlcOpt(line.substring(11), pendingHeaders)
                    upper.startsWith("#EXTHTTP:") -> parseExtHttp(line.substring(9), pendingHeaders)
                    upper.startsWith("#KODIPROP:") -> {
                        val prop = line.substring(10).lowercase()
                        if (prop.startsWith("inputstream.adaptive.license_type") || prop.startsWith("inputstream.adaptive.license_key")) {
                            pendingDrm = true
                        }
                    }
                    upper.startsWith("#EXT-X-STREAM-INF") || upper.startsWith("#EXT-X-TARGETDURATION") ||
                        upper.startsWith("#EXT-X-MEDIA-SEQUENCE") -> throw HlsPlaylistDetectedException()
                }
                continue
            }

            // URL line.
            val info = pendingInfo
            val resolved = resolveUrl(line, base)
            when {
                pendingDrm -> stats.skippedDrm++
                resolved == null -> stats.skippedInvalidUrl++
                else -> {
                    val attrs = info?.attributes.orEmpty()
                    val tvgName = attrs["tvg-name"]?.trim()?.ifEmpty { null }
                    val name = info?.title?.trim()?.ifEmpty { null } ?: tvgName ?: fallbackName(resolved)
                    stats.entries++
                    yield(
                        M3uEntry(
                            name = name,
                            url = resolved,
                            tvgId = attrs["tvg-id"]?.trim()?.ifEmpty { null },
                            tvgName = tvgName,
                            tvgLogo = attrs["tvg-logo"]?.trim()?.ifEmpty { null }?.let { resolveUrl(it, base) },
                            groupTitle = attrs["group-title"]?.trim()?.ifEmpty { null } ?: pendingGroup,
                            httpHeaders = LinkedHashMap(pendingHeaders),
                            attributes = attrs,
                        ),
                    )
                }
            }
            reset()
        }
    }

    /** Parses a whole in-memory playlist (tests, built-in lists). */
    fun parseAll(text: String, baseUrl: String? = null): Pair<M3uHeader?, List<M3uEntry>> {
        var header: M3uHeader? = null
        val list = entries(text.reader(), baseUrl) { header = it }.toList()
        return header to list
    }

    internal data class ExtInf(val duration: String?, val attributes: Map<String, String>, val title: String?)

    internal companion object {
        private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
        private val ALLOWED_SCHEMES = setOf("http", "https", "rtsp", "rtmp", "rtmps")

        fun parseHeader(rest: String): M3uHeader {
            val attrs = parseAttributes(rest, 0, stopAtComma = false).first
            val urls = listOfNotNull(attrs["url-tvg"], attrs["x-tvg-url"], attrs["tvg-url"])
                .flatMap { it.split(',') }
                .map { it.trim() }
                .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
                .distinct()
            return M3uHeader(urls, attrs)
        }

        /** `#EXTINF:` payload: `<duration> key="v" key2=v2 ...,<title>` */
        fun parseExtInf(rest: String): ExtInf {
            var i = 0
            val n = rest.length
            while (i < n && rest[i].isWhitespace()) i++
            val durStart = i
            while (i < n && !rest[i].isWhitespace() && rest[i] != ',') i++
            val duration = rest.substring(durStart, i).ifEmpty { null }
            val (attrs, end) = parseAttributes(rest, i, stopAtComma = true)
            val title = if (end < n && rest[end] == ',') rest.substring(end + 1).trim() else null
            return ExtInf(duration, attrs, title)
        }

        /**
         * Parses `key="value"` / `key='value'` / `key=value` pairs starting at [start].
         * Returns the map and the index where parsing stopped (a top-level comma when [stopAtComma], else end).
         */
        fun parseAttributes(s: String, start: Int, stopAtComma: Boolean): Pair<Map<String, String>, Int> {
            val out = LinkedHashMap<String, String>()
            var i = start
            val n = s.length
            while (i < n) {
                while (i < n && s[i].isWhitespace()) i++
                if (i >= n) break
                if (s[i] == ',') {
                    if (stopAtComma) return out to i
                    i++
                    continue
                }
                val keyStart = i
                while (i < n && s[i] != '=' && !s[i].isWhitespace() && s[i] != ',') i++
                val key = s.substring(keyStart, i).lowercase()
                if (i < n && s[i] == '=') {
                    i++
                    val value: String
                    if (i < n && (s[i] == '"' || s[i] == '\'')) {
                        val quote = s[i]
                        val close = s.indexOf(quote, i + 1)
                        if (close < 0) {
                            // Unterminated quote: take the value up to the next attribute-looking token or the end.
                            value = s.substring(i + 1)
                            i = n
                        } else {
                            value = s.substring(i + 1, close)
                            i = close + 1
                        }
                    } else {
                        val vStart = i
                        while (i < n && !s[i].isWhitespace() && s[i] != ',') i++
                        value = s.substring(vStart, i)
                    }
                    if (key.isNotEmpty()) out[key] = value
                }
                // A bare token without '=' is ignored.
            }
            return out to n
        }

        fun parseVlcOpt(opt: String, headers: MutableMap<String, String>) {
            val eq = opt.indexOf('=')
            if (eq <= 0) return
            val key = opt.substring(0, eq).trim().lowercase()
            val value = opt.substring(eq + 1).trim().trim('"').ifEmpty { return }
            when (key) {
                "http-user-agent" -> headers["User-Agent"] = value
                "http-referrer", "http-referer" -> headers["Referer"] = value
                "http-origin" -> headers["Origin"] = value
            }
        }

        private val JSON_PAIR = Regex("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        private val EXTHTTP_ALLOWED = mapOf(
            "user-agent" to "User-Agent", "referer" to "Referer", "referrer" to "Referer", "origin" to "Origin", "cookie" to "Cookie",
        )

        fun parseExtHttp(json: String, headers: MutableMap<String, String>) {
            for (m in JSON_PAIR.findAll(json)) {
                val canonical = EXTHTTP_ALLOWED[m.groupValues[1].trim().lowercase()] ?: continue
                headers[canonical] = m.groupValues[2].replace("\\/", "/").replace("\\\"", "\"")
            }
        }

        fun resolveUrl(raw: String, base: URI?): String? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            if (SCHEME.containsMatchIn(s)) {
                val scheme = s.substringBefore(':').lowercase()
                return if (scheme in ALLOWED_SCHEMES) s else null
            }
            base ?: return null
            return runCatching { base.resolve(s.replace(" ", "%20")).toString() }.getOrNull()
        }

        fun fallbackName(url: String): String {
            val path = url.substringBefore('?').trimEnd('/')
            return path.substringAfterLast('/').ifEmpty { url }
        }
    }
}
