package com.innova.drive.data.fuel.text

import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale

/** Turkish-aware folding so "İstanbul", "ISTANBUL" and "istanbul" compare equal. */
object TurkishText {
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^A-Z0-9]+")

    /** Upper-case ASCII key: "Kadıköy" → "KADIKOY", "İstanbul / Anadolu" → "ISTANBUL ANADOLU". */
    fun fold(s: String): String {
        val mapped = buildString(s.length) {
            for (c in s) append(
                when (c) {
                    'ı', 'İ', 'i' -> 'I'
                    'ş', 'Ş' -> 'S'
                    'ğ', 'Ğ' -> 'G'
                    'ü', 'Ü' -> 'U'
                    'ö', 'Ö' -> 'O'
                    'ç', 'Ç' -> 'C'
                    else -> c
                },
            )
        }
        val ascii = MARKS.replace(Normalizer.normalize(mapped, Normalizer.Form.NFD), "")
        return NON_ALNUM.replace(ascii.uppercase(Locale.ROOT), " ").trim()
    }

    /** URL slug used by distributor sites: "Şanlıurfa" → "sanliurfa", "Kahramanmaraş" → "kahramanmaras". */
    fun slug(s: String): String = fold(s).lowercase(Locale.ROOT).replace(' ', '-')

    /** Parses "72,47" / "72.80" / " 85.6 " to a TRY/L price; rejects "-" and implausible values. */
    fun parsePrice(raw: String?): BigDecimal? {
        val t = raw?.trim()?.replace(',', '.')?.takeIf { it.isNotEmpty() && it != "-" } ?: return null
        val v = t.toBigDecimalOrNull() ?: return null
        return v.takeIf { it > MIN_PRICE && it < MAX_PRICE }?.setScale(2, java.math.RoundingMode.HALF_UP)
    }

    private val MIN_PRICE = BigDecimal("5")
    private val MAX_PRICE = BigDecimal("1000")
}

/** Decodes the HTML/XML entities that appear in the scraped pages and SOAP payloads. */
object Entities {
    private val NUMERIC = Regex("&#(x?)([0-9a-fA-F]+);")
    private val NAMED = mapOf(
        "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&nbsp;" to " ",
        "&Ccedil;" to "Ç", "&ccedil;" to "ç", "&Ouml;" to "Ö", "&ouml;" to "ö", "&Uuml;" to "Ü", "&uuml;" to "ü",
    )

    fun decode(s: String): String {
        var out = NUMERIC.replace(s) { m ->
            val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isNotEmpty()) 16 else 10)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        // &amp; last so "&amp;lt;" decodes to "&lt;" (single pass semantics).
        NAMED.filterKeys { it != "&amp;" }.forEach { (k, v) -> out = out.replace(k, v) }
        return out.replace("&amp;", "&")
    }
}

/**
 * Tolerant HTML table reader for the distributor price pages. Works with well-formed markup and with minified
 * HTML that omits closing tags (Aytemiz). Not a general HTML parser.
 */
object HtmlTable {
    private val TAG = Regex("<[^>]*>")
    private val WITH_TAX = Regex("""<span[^>]*class="with-tax"[^>]*>([^<]*)</span>""")

    data class Row(val attributes: String, val cells: List<String>)

    /** Rows of the first `<table ...>` whose opening tag contains [tableMarker] (or the first table). */
    fun rows(html: String, tableMarker: String? = null): List<Row> {
        val start = if (tableMarker == null) html.indexOf("<table") else {
            val i = html.indexOf(tableMarker)
            if (i < 0) return emptyList() else html.lastIndexOf("<table", i).takeIf { it >= 0 } ?: i
        }
        if (start < 0) return emptyList()
        val end = html.indexOf("</table>", start).let { if (it < 0) html.length else it }
        val table = html.substring(start, end)
        return table.split(Regex("<tr(?=[\\s>])")).drop(1).map { chunk ->
            val attrEnd = chunk.indexOf('>')
            val attrs = if (attrEnd >= 0) chunk.substring(0, attrEnd) else ""
            val body = if (attrEnd >= 0) chunk.substring(attrEnd + 1) else chunk
            val cells = body.split(Regex("<t[dh](?=[\\s>])")).drop(1).map { cell ->
                val inner = cell.substringAfter('>', "").substringBefore("</tr").substringBefore("</t")
                val withTax = WITH_TAX.find(inner)?.groupValues?.get(1)
                text(withTax ?: inner)
            }
            Row(attrs, cells)
        }.filter { it.cells.isNotEmpty() }
    }

    fun text(html: String): String = Entities.decode(TAG.replace(html, " ")).replace(Regex("\\s+"), " ").trim()
}
