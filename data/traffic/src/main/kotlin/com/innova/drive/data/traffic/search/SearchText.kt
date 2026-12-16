package com.innova.drive.data.traffic.search

import com.innova.drive.core.model.SearchResult
import java.util.Locale

/** Turkish-insensitive text helpers for judging and merging place-search answers. Pure. */
object SearchText {
    private val TR = Locale.forLanguageTag("tr-TR")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    /**
     * Words that name the kind of place, not the place ("Şenser Sitesi" → "Şenser"). OSM often tags the same site as
     * "Konutları" or with no suffix at all, so these are dropped for the distinctive token and the fallback query.
     */
    private val GENERIC = setOf(
        "site", "sitesi", "siteleri", "konut", "konutu", "konutlari", "konutlar", "toplu", "evleri", "evler",
        "apartmani", "apartman", "apt", "rezidans", "residence", "blok", "bloklari", "kooperatifi", "koop",
        "mahallesi", "mah", "mh", "caddesi", "cad", "cd", "sokak", "sokagi", "sk", "bulvari", "no",
    )

    /** Lower case without Turkish diacritics: "Şenser SİTESİ" → "senser sitesi". */
    fun fold(text: String): String {
        val lower = text.lowercase(TR)
        val sb = StringBuilder(lower.length)
        for (c in lower) {
            sb.append(
                when (c) {
                    'ş' -> 's'
                    'ı' -> 'i'
                    'ç' -> 'c'
                    'ğ' -> 'g'
                    'ö' -> 'o'
                    'ü' -> 'u'
                    'â' -> 'a'
                    'î' -> 'i'
                    'û' -> 'u'
                    '\u0307' -> continue // combining dot left by a non-Turkish lowercase of "İ"
                    else -> c
                },
            )
        }
        return sb.toString().replace(NON_WORD, " ").trim()
    }

    private fun words(text: String): List<String> = fold(text).split(' ').filter { it.isNotEmpty() }

    /** The longest non-generic word (≥ 3 letters) of [query], folded; null when the query is only generic words. */
    fun distinctiveToken(query: String): String? =
        words(query).filter { it !in GENERIC && it.length >= 3 }.maxByOrNull { it.length }

    /** [query] without generic words, original spelling kept; null when nothing would change or nothing is left. */
    fun withoutGenericWords(query: String): String? {
        val kept = query.trim().split(Regex("\\s+")).filter { w -> w.isNotEmpty() && fold(w) !in GENERIC }
        val out = kept.joinToString(" ")
        return out.takeIf { it.isNotEmpty() && kept.size < query.trim().split(Regex("\\s+")).size }
    }

    fun matches(result: SearchResult, token: String): Boolean = fold(result.name).contains(token)

    /**
     * A primary answer is weak when it is empty, or when the query has a distinctive word and no result's name
     * contains it ("Şenser sitesi" answered only with "Şener …" places).
     */
    fun isWeak(query: String, results: List<SearchResult>): Boolean {
        if (results.isEmpty()) return true
        val token = distinctiveToken(query) ?: return false
        return results.none { matches(it, token) }
    }
}
