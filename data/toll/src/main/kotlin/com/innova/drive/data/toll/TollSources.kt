package com.innova.drive.data.toll

import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.fetchJson
import com.innova.drive.core.network.fetchText
import java.math.BigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** One price row of the Avrasya Tüneli table for class 1 (Otomobil); times as printed ("05:00", "23:59"). */
@Serializable
data class AvrasyaBand(val from: String, val to: String, val kurus: Long)

/**
 * Avrasya Tüneli (operator site; not on KGM's list). The tariff table on https://www.avrasyatuneli.com/ucretlendirme/
 * is loaded by the page itself from `GET /api/toll/priceHtml` (header `X-Bone-Language: TR`, without it HTTP 500):
 * `{"EuropeToAsia":"<table>…</table>","IsTabForm":false}`. Verified 2026-12-10: Otomobil 330,00 TL (05:00–23:59),
 * 165,00 TL (00:00–04:59). The page states no effective date.
 */
class AvrasyaClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val url: HttpUrl = DEFAULT_URL.toHttpUrl(),
) {
    @Serializable
    data class Dto(
        @SerialName("EuropeToAsia") val europeToAsia: String? = null,
        @SerialName("AsiaToEurope") val asiaToEurope: String? = null,
        @SerialName("IsTabForm") val isTabForm: Boolean = false,
    )

    suspend fun fetch(): List<AvrasyaBand> {
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("X-Bone-Language", "TR")
            .build()
        return parse(okHttp.fetchJson(request, json, Dto.serializer()))
    }

    companion object {
        const val DEFAULT_URL = "https://www.avrasyatuneli.com/api/toll/priceHtml"
        const val PAGE_URL = "https://www.avrasyatuneli.com/ucretlendirme/"

        private val ROW = Regex("(?s)<tr[^>]*>(.*?)</tr>")
        private val CELL = Regex("(?s)<td[^>]*>(.*?)</td>")
        private val TAG = Regex("<[^>]+>")
        private val SPACE = Regex("\\s+")
        private val TIME_RANGE = Regex("(\\d{2}:\\d{2})\\s*[-–]\\s*(\\d{2}:\\d{2})")
        private val PRICE = Regex("(\\d{1,3}(?:\\.\\d{3})*|\\d+),(\\d{2})")

        /** Class-1 (Otomobil) bands. Throws [UnexpectedResponseException] if the table is not the expected shape. */
        fun parse(dto: Dto): List<AvrasyaBand> {
            val primary = parseTable(dto.europeToAsia ?: throw UnexpectedResponseException("no tariff table"))
            if (dto.isTabForm && dto.asiaToEurope != null && parseTable(dto.asiaToEurope) != primary) {
                // Direction-dependent prices cannot be shown as one price → keep the last good / bundled value.
                throw UnexpectedResponseException("direction-dependent tariff")
            }
            return primary
        }

        internal fun parseTable(html: String): List<AvrasyaBand> {
            val rows = ROW.findAll(html).map { r -> CELL.findAll(r.groupValues[1]).map { text(it.groupValues[1]) }.toList() }.toList()
            val header = rows.firstOrNull() ?: throw UnexpectedResponseException("empty tariff table")
            val car = header.indexOfFirst { it.equals("Otomobil", ignoreCase = true) || it.equals("Car", ignoreCase = true) }
            if (car < 0) throw UnexpectedResponseException("no Otomobil column")
            val bands = rows.drop(1).map { cells ->
                val range = TIME_RANGE.find(cells.firstOrNull().orEmpty()) ?: throw UnexpectedResponseException("no time range")
                val price = PRICE.find(cells.getOrNull(car).orEmpty()) ?: throw UnexpectedResponseException("no price")
                val kurus = price.groupValues[1].replace(".", "").toLong() * 100 + price.groupValues[2].toLong()
                if (kurus <= 0 || kurus > 10_000_000) throw UnexpectedResponseException("implausible price $kurus")
                AvrasyaBand(range.groupValues[1], range.groupValues[2], kurus)
            }
            if (bands.isEmpty()) throw UnexpectedResponseException("no price rows")
            return bands
        }

        private fun text(html: String): String =
            SPACE.replace(TAG.replace(html, " ").replace("&nbsp;", " ").replace("&amp;", "&"), " ").trim()

        fun kurusToTry(kurus: Long): BigDecimal = BigDecimal.valueOf(kurus, 2)
    }
}

/**
 * KGM "Otoyol ve Köprü Geçiş Ücretleri" index page. Used only to notice that KGM publishes a different set of tariff
 * documents than the bundled table was built from (new tariff period). Never parses prices at runtime.
 */
class KgmTariffIndexClient(
    private val okHttp: OkHttpClient,
    private val url: HttpUrl = DEFAULT_URL.toHttpUrl(),
) {
    /** Absolute URLs of the tariff PDFs linked from the page. */
    suspend fun documentUrls(): List<String> {
        val html = okHttp.fetchText(Request.Builder().url(url).build(), maxBytes = 2L * 1024 * 1024)
        return parse(html, url)
    }

    companion object {
        const val DEFAULT_URL = "https://www.kgm.gov.tr/Sayfalar/KGM/SiteTr/Otoyollar/UcretlerYeni.aspx"
        private val HREF = Regex("href=\"([^\"]*OtoyolKopruUcret[^\"]*\\.pdf)\"", RegexOption.IGNORE_CASE)

        fun parse(html: String, base: HttpUrl): List<String> {
            val urls = HREF.findAll(html).mapNotNull { base.resolve(it.groupValues[1].replace("&amp;", "&"))?.toString() }
                .distinct().toList()
            if (urls.isEmpty()) throw UnexpectedResponseException("no tariff documents on the KGM page")
            return urls
        }
    }
}
