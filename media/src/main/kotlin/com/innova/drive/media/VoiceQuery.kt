package com.innova.drive.media

import android.os.Bundle
import android.provider.MediaStore
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioStation
import java.util.Locale

/**
 * Normalisation of spoken / typed queries ("Hey Google, Kral FM radyosunu aç").
 *
 * Google Assistant usually passes only the station name, but transcriptions such as "kral fm radyosunu" or
 * "power türk'ü çal" also occur. Matching is done on a folded form (Turkish-aware lower case, no diacritics,
 * no punctuation) so "Kral FM", "kral fm" and "KRAL-FM" are equal. Pure Kotlin, unit-tested.
 */
object VoiceQuery {
    private val TR = Locale.forLanguageTag("tr-TR")

    /** Filler words removed from the end/start of a spoken query (folded form). */
    private val FILLERS = setOf(
        "radyosunu", "radyosu", "radyoyu", "radyo", "radyoda", "istasyonunu", "istasyonu", "istasyon",
        "ac", "cal", "dinle", "dinlet", "oynat", "baslat", "lutfen", "bana", "biraz",
        "play", "radio", "station", "on", "in", "innova", "drive", "de", "da", "uygulamasinda",
    )

    /** Exact (folded) keywords that mean a category rather than a station name. */
    private val CATEGORY_WORDS: Map<String, RadioCategory> = mapOf(
        "haber" to RadioCategory.NEWS, "haberler" to RadioCategory.NEWS, "news" to RadioCategory.NEWS,
        "pop" to RadioCategory.POP, "pop muzik" to RadioCategory.POP,
        "rock" to RadioCategory.ROCK, "rok" to RadioCategory.ROCK,
        "caz" to RadioCategory.JAZZ, "jazz" to RadioCategory.JAZZ,
        "klasik" to RadioCategory.CLASSICAL, "klasik muzik" to RadioCategory.CLASSICAL, "classical" to RadioCategory.CLASSICAL,
        "turkce" to RadioCategory.TURKISH, "turkce muzik" to RadioCategory.TURKISH, "turk muzigi" to RadioCategory.TURKISH,
        "yabanci" to RadioCategory.FOREIGN, "yabanci muzik" to RadioCategory.FOREIGN,
    )

    /** Turkish-aware fold: lower case, ı→i, ş→s, ğ→g, ü→u, ö→o, ç→c, apostrophes dropped, punctuation → space. */
    fun fold(text: String): String {
        val lower = text.lowercase(TR)
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            when (ch) {
                'ı', 'i', 'î', 'ì', 'í' -> sb.append('i')
                'ş' -> sb.append('s')
                'ğ' -> sb.append('g')
                'ü', 'û', 'ù', 'ú' -> sb.append('u')
                'ö', 'ô', 'ò', 'ó' -> sb.append('o')
                'ç' -> sb.append('c')
                'â', 'à', 'á', 'ä' -> sb.append('a')
                'é', 'è', 'ê' -> sb.append('e')
                '\'', '’', '`', '̇' -> Unit // "türk'ü" → "turku"; combining dot of "i̇" dropped
                else -> sb.append(if (ch.isLetterOrDigit()) ch else ' ')
            }
        }
        return sb.toString().trim().replace(WHITESPACE, " ")
    }

    /** Folded query without filler words; may be empty when the query was only fillers ("radyo aç"). */
    fun clean(query: String): String {
        // Turkish writes case suffixes of names after an apostrophe: "Power Türk'ü", "Kral FM'i" → name only.
        val words = fold(query.replace(APOSTROPHE_SUFFIX, "")).split(' ').filter { it.isNotEmpty() }.toMutableList()
        // Turkish accusative/possessive suffixes glued to the last word: "kralfm'i" → folded "kralfmi" is
        // ambiguous, so only whole filler words are removed, from both ends.
        while (words.isNotEmpty() && words.last() in FILLERS) words.removeAt(words.lastIndex)
        while (words.isNotEmpty() && words.first() in FILLERS) words.removeAt(0)
        return words.joinToString(" ")
    }

    /** Category for a query that is exactly a genre word ("haber", "caz radyosu aç"), else null. */
    fun categoryFor(query: String): RadioCategory? = CATEGORY_WORDS[clean(query)]

    /**
     * Category from the structured voice extras (MediaStore.EXTRA_MEDIA_FOCUS = genre + EXTRA_MEDIA_GENRE),
     * which Media3 hands over in `MediaItem.requestMetadata.extras`.
     */
    fun categoryFromExtras(extras: Bundle?): RadioCategory? {
        if (extras == null) return null
        val focus = extras.getString(MediaStore.EXTRA_MEDIA_FOCUS)
        val genre = extras.getString(MediaStore.EXTRA_MEDIA_GENRE) ?: return null
        if (focus != null && focus != MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE) return null
        return categoryFor(genre)
    }

    /**
     * Best local (favourites / recents) match: exact folded name, then name without spaces ("kralfm"),
     * then "contains" in either direction for queries of at least [MIN_CONTAINS] characters.
     */
    fun bestMatch(query: String, candidates: List<RadioStation>): RadioStation? {
        val q = clean(query).ifEmpty { fold(query) }
        if (q.isEmpty()) return null
        val qCompact = q.replace(" ", "")
        val folded = candidates.map { it to fold(it.name) }
        folded.firstOrNull { it.second == q }?.let { return it.first }
        folded.firstOrNull { it.second.replace(" ", "") == qCompact }?.let { return it.first }
        if (qCompact.length < MIN_CONTAINS) return null
        folded.firstOrNull { it.second.replace(" ", "").contains(qCompact) }?.let { return it.first }
        return folded.firstOrNull { (_, name) ->
            val n = name.replace(" ", "")
            n.length >= MIN_CONTAINS && qCompact.contains(n)
        }?.first
    }

    private const val MIN_CONTAINS = 3
    private val WHITESPACE = Regex("\\s+")
    private val APOSTROPHE_SUFFIX = Regex("['’`]\\p{L}+")
}
