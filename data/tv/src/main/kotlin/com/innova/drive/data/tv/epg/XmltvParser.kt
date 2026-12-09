package com.innova.drive.data.tv.epg

import android.util.Xml
import java.io.BufferedInputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import org.xmlpull.v1.XmlPullParser

data class XmltvChannel(val id: String, val displayNames: List<String>)

data class XmltvProgramme(
    val channelId: String,
    val start: Instant,
    /** Never null: programmes without `stop` get the next programme's start of the same channel. */
    val end: Instant,
    val title: String,
    val description: String?,
)

/**
 * Streaming XMLTV parser based on [XmlPullParser]. Accepts plain `.xml` or gzip-compressed `.xml.gz` input
 * (detected by the gzip magic bytes, not by file name). Memory use is independent of file size, except for one
 * pending programme per channel when `stop` attributes are missing.
 */
class XmltvParser(private val preferredLanguage: String = "tr") {

    sealed interface Event {
        data class Channel(val channel: XmltvChannel) : Event
        data class Programme(val programme: XmltvProgramme) : Event
    }

    class Stats {
        var channels = 0
            internal set
        var programmes = 0
            internal set
        var skippedInvalid = 0
            internal set
    }

    suspend fun parse(input: InputStream, stats: Stats = Stats(), handler: suspend (Event) -> Unit) {
        val stream = maybeGunzip(input)
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        // Programmes lacking `stop`, waiting for the next programme of the same channel.
        val openEnded = HashMap<String, PendingProgramme>()
        var counter = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> {
                        val ch = readChannel(parser)
                        if (ch != null) {
                            stats.channels++
                            handler(Event.Channel(ch))
                        } else {
                            stats.skippedInvalid++
                        }
                    }
                    "programme" -> {
                        val p = readProgramme(parser)
                        if (p == null) {
                            stats.skippedInvalid++
                        } else {
                            openEnded.remove(p.channelId)?.let { prev ->
                                if (p.start.isAfter(prev.start)) {
                                    stats.programmes++
                                    handler(Event.Programme(prev.complete(p.start)))
                                }
                            }
                            if (p.stop == null) {
                                openEnded[p.channelId] = p
                            } else if (p.stop.isAfter(p.start)) {
                                stats.programmes++
                                handler(Event.Programme(p.complete(p.stop)))
                            } else {
                                stats.skippedInvalid++
                            }
                        }
                        if (++counter % 500 == 0) coroutineContext.ensureActive()
                    }
                }
            }
            event = parser.next()
        }
        // The last open-ended programme of each channel has no known end: it is dropped rather than invented.
        stats.skippedInvalid += openEnded.size
    }

    private class PendingProgramme(
        val channelId: String,
        val start: Instant,
        val stop: Instant?,
        val title: String,
        val description: String?,
    ) {
        fun complete(end: Instant) = XmltvProgramme(channelId, start, end, title, description)
    }

    private fun readChannel(p: XmlPullParser): XmltvChannel? {
        val id = p.getAttributeValue(null, "id")?.trim()
        val names = ArrayList<String>(2)
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
            if (e == XmlPullParser.START_TAG && p.name == "display-name") {
                readText(p).trim().takeIf { it.isNotEmpty() }?.let(names::add)
            }
        }
        return if (id.isNullOrEmpty()) null else XmltvChannel(id, names)
    }

    private fun readProgramme(p: XmlPullParser): PendingProgramme? {
        val channel = p.getAttributeValue(null, "channel")?.trim()
        val start = XmltvTime.parse(p.getAttributeValue(null, "start"))
        val stop = XmltvTime.parse(p.getAttributeValue(null, "stop"))
        var title: String? = null
        var titleLang: String? = null
        var desc: String? = null
        var descLang: String? = null
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) break
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
            if (e == XmlPullParser.START_TAG && p.depth == depth + 1) {
                when (p.name) {
                    "title" -> {
                        val lang = p.getAttributeValue(null, "lang")
                        val text = readText(p).trim()
                        if (text.isNotEmpty() && (title == null || (titleLang != preferredLanguage && lang == preferredLanguage))) {
                            title = text; titleLang = lang
                        }
                    }
                    "desc" -> {
                        val lang = p.getAttributeValue(null, "lang")
                        val text = readText(p).trim()
                        if (text.isNotEmpty() && (desc == null || (descLang != preferredLanguage && lang == preferredLanguage))) {
                            desc = text; descLang = lang
                        }
                    }
                    else -> skip(p)
                }
            }
        }
        if (channel.isNullOrEmpty() || start == null || title == null) return null
        return PendingProgramme(channel, start, stop, title, desc)
    }

    /** Reads the text content of the current element and moves to its END_TAG. */
    private fun readText(p: XmlPullParser): String {
        val sb = StringBuilder()
        val depth = p.depth
        while (true) {
            val e = p.next()
            when {
                e == XmlPullParser.TEXT || e == XmlPullParser.CDSECT -> sb.append(p.text)
                e == XmlPullParser.END_TAG && p.depth == depth -> return sb.toString()
                e == XmlPullParser.END_DOCUMENT -> return sb.toString()
            }
        }
    }

    private fun skip(p: XmlPullParser) {
        var level = 1
        while (level > 0) {
            when (p.next()) {
                XmlPullParser.START_TAG -> level++
                XmlPullParser.END_TAG -> level--
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    companion object {
        fun maybeGunzip(input: InputStream): InputStream {
            val buffered = if (input is BufferedInputStream) input else BufferedInputStream(input, 64 * 1024)
            buffered.mark(2)
            val b0 = buffered.read()
            val b1 = buffered.read()
            buffered.reset()
            return if (b0 == 0x1f && b1 == 0x8b) BufferedInputStream(GZIPInputStream(buffered, 64 * 1024), 64 * 1024) else buffered
        }
    }
}

/** XMLTV date format: `yyyyMMddHHmmss ±HHMM` (seconds/minutes/hours optional, offset optional = UTC). */
object XmltvTime {
    private val PATTERN = Regex("^(\\d{4})(\\d{2})(\\d{2})(\\d{2})?(\\d{2})?(\\d{2})?\\s*(?:([+-])(\\d{2}):?(\\d{2})|(Z|UTC|GMT))?\\s*$")

    fun parse(value: String?): Instant? {
        val m = PATTERN.matchEntire(value?.trim() ?: return null) ?: return null
        val g = m.groupValues
        return runCatching {
            val local = LocalDateTime.of(
                g[1].toInt(), g[2].toInt(), g[3].toInt(),
                g[4].ifEmpty { "0" }.toInt(), g[5].ifEmpty { "0" }.toInt(), g[6].ifEmpty { "0" }.toInt(),
            )
            val offset = if (g[7].isNotEmpty()) {
                val sign = if (g[7] == "-") -1 else 1
                ZoneOffset.ofHoursMinutes(sign * g[8].toInt(), sign * g[9].toInt())
            } else {
                ZoneOffset.UTC
            }
            local.toInstant(offset)
        }.getOrNull()
    }
}
