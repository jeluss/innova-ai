package com.innova.drive.data.tv

import com.innova.drive.core.model.ChannelGroup
import java.text.Normalizer
import java.util.Locale

/**
 * Turkish-aware text folding for search and EPG name matching.
 *
 * `"İSTANBUL"`, `"istanbul"`, `"Istanbul"` and `"ıstanbul"` all fold to `"istanbul"`; diacritics are removed so
 * `"TRT Çocuk"` matches a query typed as `"trt cocuk"`.
 */
object TurkishText {
    private val TR: Locale = Locale.forLanguageTag("tr")
    private val COMBINING = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")
    private val QUALITY_TOKENS = setOf("hd", "fhd", "uhd", "sd", "4k", "hq", "1080p", "720p", "576p", "480p", "hevc", "h265")

    /** Lower-cases with Turkish rules (I→ı, İ→i), strips diacritics, maps ı→i and collapses whitespace. */
    fun fold(text: String): String {
        val lower = text.lowercase(TR)
        val stripped = COMBINING.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
        return SPACES.replace(stripped.replace('ı', 'i'), " ").trim()
    }

    /**
     * Key used to match a playlist channel name with an XMLTV display-name:
     * folded, punctuation removed, quality suffixes ("HD", "FHD", "4K") dropped, no spaces.
     * `"TRT 1 HD"` and `"trt1"` both become `"trt1"`.
     */
    fun channelKey(name: String): String {
        val tokens = NON_ALNUM.replace(fold(name), " ").trim().split(' ').filter { it.isNotEmpty() }
        val meaningful = tokens.filterNot { it in QUALITY_TOKENS }.ifEmpty { tokens }
        return meaningful.joinToString("")
    }

    /** Escapes `%`, `_` and `\` for a `LIKE ... ESCAPE '\'` clause. */
    fun escapeLike(text: String): String = buildString(text.length) {
        for (c in text) {
            if (c == '%' || c == '_' || c == '\\') append('\\')
            append(c)
        }
    }
}

/** Maps a free-form M3U group-title (Turkish or English) to the coarse [ChannelGroup] used by the UI. */
object ChannelGroupMapper {
    private val rules: List<Pair<ChannelGroup, List<String>>> = listOf(
        ChannelGroup.KIDS to listOf("cocuk", "kids", "kid", "children", "child", "cartoon", "cizgi"),
        ChannelGroup.DOCUMENTARY to listOf("belgesel", "documentar", "docu", "nature", "doga"),
        ChannelGroup.SPORTS to listOf("spor", "sport"),
        ChannelGroup.MUSIC to listOf("muzik", "music", "musik"),
        ChannelGroup.NEWS to listOf("haber", "news", "gundem"),
        ChannelGroup.GENERAL to listOf("genel", "general", "ulusal", "national", "entertainment", "eglence", "yerel", "local"),
    )

    fun map(groupTitle: String?): ChannelGroup {
        if (groupTitle.isNullOrBlank()) return ChannelGroup.GENERAL
        val folded = TurkishText.fold(groupTitle)
        val words = folded.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        for ((group, keys) in rules) {
            // 3-letter keys must match a whole word ("kid" must not hit "kidnap"); longer keys are word prefixes
            // ("haber" → "haberler", "spor" → "sports", "docu" → "documentary").
            if (keys.any { key -> words.any { w -> if (key.length <= 3) w == key || w == key + "s" else w.startsWith(key) } }) return group
        }
        return ChannelGroup.OTHER
    }
}
