package com.innova.drive.data.pharmacy

import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.fetchJson
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Source-neutral on-duty row, cached per province/day. Only values the source states; nothing inferred. */
@Serializable
data class OnDutyRow(
    val name: String,
    val address: String? = null,
    val phone: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val district: String? = null,
    val note: String? = null,
    /** ISO date of the duty as given by the source. */
    val dutyDate: String,
    /** ISO local date-time when the source states a start time. */
    val dutyStart: String? = null,
    /** Raw date/time text from the source. */
    val sourceText: String? = null,
)

/** One verified on-duty source (adapter per provider). */
interface OnDutySource {
    val coverage: PharmacyCoverage

    /** Rows for [date] (sources that only publish "today" ignore it and report their own date in the rows). */
    suspend fun fetch(date: LocalDate): List<OnDutyRow>
}

/**
 * İzmir Büyükşehir Belediyesi open data — "Nöbetçi Eczaneler ve Eczane Listesi" (CKAN dataset
 * `nobetci-eczaneler-ve-eczane-listesi`, CC BY 4.0). Official, documented, keyless JSON API. Verified 2026-12-09:
 * 73 rows, `Tarih` = duty start ("2026-12-09T08:00:00"), `LokasyonX` = latitude, `LokasyonY` = longitude.
 */
class IzmirOnDutySource(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val url: HttpUrl = DEFAULT_URL.toHttpUrl(),
) : OnDutySource {
    @Serializable
    data class Dto(
        @SerialName("Tarih") val tarih: String? = null,
        @SerialName("LokasyonX") val lokasyonX: String? = null,
        @SerialName("LokasyonY") val lokasyonY: String? = null,
        @SerialName("BolgeAciklama") val bolgeAciklama: String? = null,
        @SerialName("Adi") val adi: String? = null,
        @SerialName("Telefon") val telefon: String? = null,
        @SerialName("Adres") val adres: String? = null,
        @SerialName("Bolge") val bolge: String? = null,
    )

    override val coverage = COVERAGE

    override suspend fun fetch(date: LocalDate): List<OnDutyRow> {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        return okHttp.fetchJson(request, json, ListSerializer(Dto.serializer())).mapNotNull(::map)
    }

    companion object {
        const val DEFAULT_URL = "https://openapi.izmir.bel.tr/api/ibb/nobetcieczaneler"
        val COVERAGE = PharmacyCoverage(
            plateCode = 35,
            provinceName = "İzmir",
            sourceName = "İzmir Büyükşehir Belediyesi Açık Veri Portalı",
            sourceUrl = "https://acikveri.bizizmir.com/dataset/nobetci-eczaneler-ve-eczane-listesi",
            attribution = "İzmir Büyükşehir Belediyesi açık verisi, CC BY 4.0",
        )

        /** Rows without a name or a parseable duty date are dropped, never patched. */
        fun map(d: Dto): OnDutyRow? {
            val name = d.adi?.trim()?.ifBlank { null } ?: return null
            val start = d.tarih?.trim()?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return null
            val lat = d.lokasyonX?.trim()?.toDoubleOrNull()
            val lon = d.lokasyonY?.trim()?.toDoubleOrNull()
            val (la, lo) = if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)) {
                lat to lon
            } else {
                null to null
            }
            return OnDutyRow(
                name = name,
                address = d.adres?.trim()?.ifBlank { null },
                phone = normalizePhone(d.telefon),
                latitude = la,
                longitude = lo,
                district = d.bolge?.trim()?.ifBlank { null },
                note = d.bolgeAciklama?.trim()?.ifBlank { null },
                dutyDate = start.toLocalDate().toString(),
                dutyStart = start.toString(),
                sourceText = d.tarih?.trim(),
            )
        }
    }
}

/**
 * Ankara Eczacı Odası — the JSON endpoint its own public "Nöbetçi Eczaneler" page calls
 * (`/getPharmacies/{yyyy-MM-dd}` → `{"status":"success","html":"…"}`). No key, no token, no captcha; robots.txt
 * `Allow: /`. Undocumented, so the HTML fragment may change: any layout we cannot parse becomes a Parse error (cache
 * or OSM fallback), never invented rows. The source gives a date but no duty hours. Verified 2026-12-09 (52 rows;
 * the chamber's list also contains Kırıkkale districts).
 */
class AnkaraOnDutySource(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val baseUrl: HttpUrl = DEFAULT_BASE_URL.toHttpUrl(),
) : OnDutySource {
    @Serializable
    data class Envelope(val status: String? = null, val html: String? = null)

    override val coverage = COVERAGE

    override suspend fun fetch(date: LocalDate): List<OnDutyRow> {
        val url = baseUrl.newBuilder().addPathSegment("getPharmacies").addPathSegment(date.toString()).build()
        val envelope = okHttp.fetchJson(Request.Builder().url(url).header("Accept", "application/json").build(), json, Envelope.serializer())
        if (envelope.status != "success" || envelope.html == null) throw UnexpectedResponseException("aeo: status=${envelope.status}")
        return parse(envelope.html, date)
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://www.aeo.org.tr/"
        val COVERAGE = PharmacyCoverage(
            plateCode = 6,
            provinceName = "Ankara",
            sourceName = "Ankara Eczacı Odası",
            sourceUrl = "https://www.aeo.org.tr/nobetci-eczaneler",
            attribution = "Kaynak: Ankara Eczacı Odası (aeo.org.tr)",
        )

        private val DISTRICT = Regex("""data-district="([^"]*)"""")
        private val NAME = Regex("""<h4>(.*?)</h4>""", RegexOption.DOT_MATCHES_ALL)
        private val PARAGRAPH = Regex("""<p>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
        private val PHONE = Regex("""<span>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
        private val COORDS = Regex("""query=(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
        private val TAGS = Regex("<[^>]+>")
        private val SPACES = Regex("\\s+")
        private val BR = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)

        /**
         * Parses the HTML fragment. A fragment with "Nöbetçi Eczane Bulunamadı" and no boxes → empty list (the
         * source says there is none). A fragment that has neither → layout changed → [UnexpectedResponseException].
         */
        fun parse(html: String, date: LocalDate): List<OnDutyRow> {
            val boxes = html.split("class=\"inline-box\"").drop(1)
            if (boxes.isEmpty()) {
                if (html.contains("petition-list")) return emptyList()
                throw UnexpectedResponseException("aeo: unknown layout")
            }
            val rows = boxes.mapNotNull { box ->
                val name = NAME.find(box)?.groupValues?.get(1)?.let(::text) ?: return@mapNotNull null
                val p = PARAGRAPH.find(box)?.groupValues?.get(1).orEmpty()
                val phone = PHONE.find(p)?.groupValues?.get(1)?.let(::text)
                val withoutPhone = PHONE.replace(p, "")
                val parts = BR.split(withoutPhone).map(::text)
                val coords = COORDS.find(box)?.groupValues
                val lat = coords?.get(1)?.toDoubleOrNull()
                val lon = coords?.get(2)?.toDoubleOrNull()
                val valid = lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0
                OnDutyRow(
                    name = name,
                    address = parts.getOrNull(0)?.ifBlank { null },
                    phone = normalizePhone(phone),
                    latitude = if (valid) lat else null,
                    longitude = if (valid) lon else null,
                    district = DISTRICT.find(box)?.groupValues?.get(1)?.let(::text)
                        ?.takeUnless { it.isBlank() || it.equals("Ilcesi Belirlenmemis", ignoreCase = true) },
                    note = parts.drop(1).joinToString(" ").ifBlank { null },
                    dutyDate = date.toString(),
                    dutyStart = null,
                    sourceText = null,
                )
            }
            if (rows.isEmpty()) throw UnexpectedResponseException("aeo: boxes without names")
            return rows
        }

        private fun text(raw: String): String = SPACES.replace(decodeEntities(TAGS.replace(raw, " ")), " ").trim()

        private fun decodeEntities(s: String): String = s
            .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&#039;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    }
}

/** Keeps digits and a leading '+'; null when nothing dialable remains. */
internal fun normalizePhone(raw: String?): String? {
    val s = raw?.trim().orEmpty()
    val digits = s.filter { it.isDigit() }
    if (digits.length < 7) return null
    return if (s.startsWith("+")) "+$digits" else digits
}
