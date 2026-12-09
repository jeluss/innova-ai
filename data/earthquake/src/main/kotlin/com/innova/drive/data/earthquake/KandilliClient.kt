package com.innova.drive.data.earthquake

import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.await
import java.nio.charset.Charset
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Parsed row of Kandilli's "son depremler" list (cached as-is). Times are Europe/Istanbul local. */
@Serializable
data class KandilliRow(
    /** "2026.12.09 19:38:04" (local time, Türkiye UTC+3). */
    val localDateTime: String,
    val latitude: Double,
    val longitude: Double,
    val depthKm: Double,
    val md: Double?,
    val ml: Double?,
    val mw: Double?,
    val place: String,
    /** "İlksel" or "REVIZE01 (…)" as printed. */
    val quality: String,
)

/**
 * Boğaziçi Üniversitesi Kandilli Rasathanesi ve DAE — Bölgesel Deprem-Tsunami İzleme ve Değerlendirme Merkezi,
 * "Son 500 deprem" list (http://www.koeri.boun.edu.tr/scripts/lst0.asp). A fixed-width text table inside `<pre>`,
 * windows-1254 encoded, HTTP only (HTTPS resets the connection). No key, no robots.txt (404). Terms printed on the
 * page: free to use with source attribution; NOT for commercial use without written permission of Boğaziçi
 * Üniversitesi Rektörlüğü. See docs/API_RESEARCH.md §9.2.
 */
class KandilliClient(
    private val okHttp: OkHttpClient,
    private val url: HttpUrl = DEFAULT_URL.toHttpUrl(),
) {
    suspend fun fetch(): List<KandilliRow> {
        val bytes = withContext(Dispatchers.IO) {
            okHttp.newCall(Request.Builder().url(url).build()).await().use { response ->
                if (!response.isSuccessful) {
                    throw HttpStatusException(response.code, response.header("Retry-After")?.trim()?.toLongOrNull())
                }
                val body = response.body ?: throw UnexpectedResponseException("empty body")
                body.source().use { source ->
                    source.request(MAX_BYTES + 1)
                    if (source.buffer.size > MAX_BYTES) throw UnexpectedResponseException("body too large")
                    source.buffer.readByteArray()
                }
            }
        }
        return parse(String(bytes, PAGE_CHARSET))
    }

    companion object {
        const val DEFAULT_URL = "http://www.koeri.boun.edu.tr/scripts/lst0.asp"
        private const val MAX_BYTES = 2L * 1024 * 1024
        val ZONE: ZoneId = ZoneId.of("Europe/Istanbul")

        /** windows-1254 per the page's meta tag; ISO-8859-9 (Latin-5) has the same Turkish letters if unavailable. */
        private val PAGE_CHARSET: Charset =
            runCatching { Charset.forName("windows-1254") }.getOrElse { Charset.forName("ISO-8859-9") }

        private val ROW = Regex(
            """^(\d{4}\.\d{2}\.\d{2} \d{2}:\d{2}:\d{2})\s+(-?\d+\.\d+)\s+(-?\d+\.\d+)\s+(\d+(?:\.\d+)?)\s+(\S+)\s+(\S+)\s+(\S+)\s+(\S.*?)\s{2,}(\S.*?)\s*$""",
        )
        private val LOCAL_FORMAT = java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm:ss")

        /**
         * Parses the `<pre>` table. Throws [UnexpectedResponseException] when the page has no table (layout change,
         * error page) so callers fall back to cache instead of showing "no earthquakes".
         */
        fun parse(page: String): List<KandilliRow> {
            val start = page.indexOf("<pre>", ignoreCase = true)
            val end = page.indexOf("</pre>", startIndex = maxOf(start, 0), ignoreCase = true)
            if (start < 0 || end < 0) throw UnexpectedResponseException("kandilli: no <pre> table")
            val rows = page.substring(start + 5, end).lineSequence().mapNotNull { line ->
                val m = ROW.matchEntire(line.trimEnd()) ?: return@mapNotNull null
                val g = m.groupValues
                KandilliRow(
                    localDateTime = g[1],
                    latitude = g[2].toDouble(),
                    longitude = g[3].toDouble(),
                    depthKm = g[4].toDouble(),
                    md = magnitude(g[5]),
                    ml = magnitude(g[6]),
                    mw = magnitude(g[7]),
                    place = g[8].trim(),
                    quality = g[9].replace(Regex("\\s+"), " ").trim(),
                )
            }.toList()
            if (rows.isEmpty()) throw UnexpectedResponseException("kandilli: table has no rows")
            return rows
        }

        /** "-.-" = not computed. */
        private fun magnitude(raw: String): Double? = raw.toDoubleOrNull()?.takeIf { it > 0.0 }

        /** Preferred magnitude: Mw, then ML, then MD. Rows with none are dropped. */
        fun map(row: KandilliRow): EarthquakeReport? {
            val (mag, type) = when {
                row.mw != null -> row.mw to "Mw"
                row.ml != null -> row.ml to "ML"
                row.md != null -> row.md to "MD"
                else -> return null
            }
            val time = runCatching { LocalDateTime.parse(row.localDateTime, LOCAL_FORMAT).atZone(ZONE).toInstant() }.getOrNull()
                ?: return null
            val point = runCatching { GeoPoint(row.latitude, row.longitude) }.getOrNull() ?: return null
            return EarthquakeReport(
                source = EarthquakeSource.KANDILLI,
                sourceEventId = "${row.localDateTime}@${row.latitude},${row.longitude}",
                time = time,
                location = point,
                depthKm = row.depthKm,
                magnitude = mag,
                magnitudeType = type,
                place = row.place,
                solutionStatus = row.quality,
            )
        }
    }
}
