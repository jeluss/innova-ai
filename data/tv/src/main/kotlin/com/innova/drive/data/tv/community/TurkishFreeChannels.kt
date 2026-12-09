package com.innova.drive.data.tv.community

import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.data.tv.TurkishText
import com.innova.drive.data.tv.m3u.M3uEntry
import java.net.URI

/**
 * Keyless built-in source "Türkiye ücretsiz kanallar": the public iptv-org country playlist for Turkey, reduced to an
 * ALLOWLIST of free-to-air Turkish broadcasters.
 *
 * Policy (see `docs/API_RESEARCH-tv.md`, section "Türkiye ücretsiz kanallar"):
 *  - Only channels that are free-to-air in Turkey (national, news, public, local). Pay/subscription channels
 *    (beIN, S Sport, Eurosport, BBC, Disney, Cartoon Network, FX, BabyTV, Nat Geo, Discovery except DMAX/TLC,
 *    Tivibu/TOD/Exxen/Digiturk/D-Smart exclusives, pay movie channels) are never accepted, even if a future list
 *    tags them with an allowlisted id ([PAY_NAME_MARKERS]).
 *  - Stream URLs must point at a named host (no bare IP addresses), carry no query string (no tokens, app ids,
 *    session ids or signatures), need no spoofed User-Agent/Referer headers and must not be a re-streaming relay or
 *    proxy ([RELAY_HOST_SUFFIXES]). DRM entries are already dropped by the M3U parser.
 *  - Channels rejected earlier for DRM or token reasons stay excluded ([EXCLUDED_IDS]).
 *  - iptv-org's own hints "[Geo-blocked]" and "[Not 24/7]" are kept as honest Turkish labels ([Hint]).
 *
 * Nothing here is a stream URL: URLs come only from the downloaded list at runtime.
 */
object TurkishFreeChannels {

    /** Public iptv-org playlist (verified reachable on 2026-12-09, 187 entries). */
    const val SOURCE_URL = "https://iptv-org.github.io/iptv/countries/tr.m3u"

    /** Shown as data provenance. */
    const val SOURCE_NAME = "iptv-org"

    /** Category of an allowlisted channel. Order = order in the channel list. */
    enum class Category(val group: ChannelGroup, val title: String) {
        NATIONAL(ChannelGroup.GENERAL, "Ulusal"),
        NEWS(ChannelGroup.NEWS, "Haber"),
        ECONOMY(ChannelGroup.NEWS, "Ekonomi haberleri"),
        PUBLIC(ChannelGroup.OTHER, "Kamu"),
        DOCUMENTARY(ChannelGroup.DOCUMENTARY, "Belgesel"),
        KIDS(ChannelGroup.KIDS, "Çocuk"),
        MUSIC(ChannelGroup.MUSIC, "Müzik"),
        SPORTS(ChannelGroup.SPORTS, "Spor"),
        RELIGION(ChannelGroup.OTHER, "Din"),
        EDUCATION(ChannelGroup.OTHER, "Eğitim"),
        LOCAL(ChannelGroup.GENERAL, "Yerel"),
    }

    /** iptv-org name hints, mapped to honest Turkish labels shown next to the category. */
    enum class Hint(val marker: String, val label: String) {
        GEO_BLOCKED("[geo-blocked]", "Bölge kısıtlı"),
        NOT_24_7("[not 24/7]", "7/24 değil"),
    }

    data class Allowed(val displayName: String, val category: Category)

    /**
     * Key: iptv-org tvg-id without the `@feed` suffix. Display names use the broadcaster's own Turkish spelling.
     * Channels that are FTA but whose current list URL fails the URL policy (token, relay, IP) stay in the
     * allowlist: they come back automatically when iptv-org lists an acceptable URL.
     */
    val ALLOWLIST: Map<String, Allowed> = linkedMapOf(
        // --- national, free-to-air ---
        "TRT1.tr" to Allowed("TRT 1", Category.NATIONAL),
        "TRT2.tr" to Allowed("TRT 2", Category.NATIONAL),
        "TRT3.tr" to Allowed("TRT 3", Category.NATIONAL),
        "TRTTurk.tr" to Allowed("TRT Türk", Category.NATIONAL),
        "TRTAvaz.tr" to Allowed("TRT Avaz", Category.NATIONAL),
        "TRTKurdi.tr" to Allowed("TRT Kurdî", Category.NATIONAL),
        "TRTGenc.tr" to Allowed("TRT Genç", Category.NATIONAL),
        "ATV.tr" to Allowed("ATV", Category.NATIONAL),
        "A2TV.tr" to Allowed("A2", Category.NATIONAL),
        "ShowTV.tr" to Allowed("Show TV", Category.NATIONAL),
        "StarTV.tr" to Allowed("Star TV", Category.NATIONAL),
        "KanalD.tr" to Allowed("Kanal D", Category.NATIONAL),
        "NOW.tr" to Allowed("NOW", Category.NATIONAL),
        "TV8.tr" to Allowed("TV8", Category.NATIONAL),
        "TV85.tr" to Allowed("TV8,5", Category.NATIONAL),
        "Kanal7.tr" to Allowed("Kanal 7", Category.NATIONAL),
        "BeyazTV.tr" to Allowed("Beyaz TV", Category.NATIONAL),
        "Teve2.tr" to Allowed("teve2", Category.NATIONAL),
        "TV4.tr" to Allowed("TV4", Category.NATIONAL),
        "CNBCe.tr" to Allowed("CNBC-e", Category.NATIONAL),
        "DMAX.tr" to Allowed("DMAX", Category.DOCUMENTARY),
        "TLC.tr" to Allowed("TLC", Category.DOCUMENTARY),
        // --- news ---
        "TRTHaber.tr" to Allowed("TRT Haber", Category.NEWS),
        "AHaber.tr" to Allowed("A Haber", Category.NEWS),
        "CNNTurk.tr" to Allowed("CNN Türk", Category.NEWS),
        "NTV.tr" to Allowed("NTV", Category.NEWS),
        "HaberturkTV.tr" to Allowed("Habertürk", Category.NEWS),
        "HalkTV.tr" to Allowed("Halk TV", Category.NEWS),
        "SozcuTV.tr" to Allowed("Sözcü TV", Category.NEWS),
        "TGRTHaber.tr" to Allowed("TGRT Haber", Category.NEWS),
        "HaberGlobal.tr" to Allowed("Haber Global", Category.NEWS),
        "TV100.tr" to Allowed("tv100", Category.NEWS),
        "UlkeTV.tr" to Allowed("Ülke TV", Category.NEWS),
        "24TV.tr" to Allowed("24 TV", Category.NEWS),
        "360.tr" to Allowed("360", Category.NEWS),
        "Tele1.tr" to Allowed("Tele1", Category.NEWS),
        "FlashHaberTV.tr" to Allowed("Flash Haber", Category.NEWS),
        "KRT.tr" to Allowed("KRT", Category.NEWS),
        "TVNET.tr" to Allowed("tvnet", Category.NEWS),
        "Kanal24.tr" to Allowed("Kanal 24", Category.NEWS),
        // --- economy ---
        "APara.tr" to Allowed("A Para", Category.ECONOMY),
        "BloombergHT.tr" to Allowed("Bloomberg HT", Category.ECONOMY),
        "Ekoturk.tr" to Allowed("Ekotürk", Category.ECONOMY),
        // --- public ---
        "TBMMTV.tr" to Allowed("TBMM TV", Category.PUBLIC),
        // --- documentary ---
        "TRTBelgesel.tr" to Allowed("TRT Belgesel", Category.DOCUMENTARY),
        "TGRTBelgesel.tr" to Allowed("TGRT Belgesel", Category.DOCUMENTARY),
        // --- kids ---
        "TRTCocuk.tr" to Allowed("TRT Çocuk", Category.KIDS),
        "TRTDiyanetCocuk.tr" to Allowed("TRT Diyanet Çocuk", Category.KIDS),
        "MinikaCocuk.tr" to Allowed("Minika Çocuk", Category.KIDS),
        "MinikaGo.tr" to Allowed("Minika GO", Category.KIDS),
        // --- music ---
        "TRTMuzik.tr" to Allowed("TRT Müzik", Category.MUSIC),
        "KralPopTV.tr" to Allowed("Kral Pop TV", Category.MUSIC),
        "DreamTurk.tr" to Allowed("Dream Türk", Category.MUSIC),
        "PowerTV.tr" to Allowed("Power TV", Category.MUSIC),
        "PowerTurkTV.tr" to Allowed("PowerTürk TV", Category.MUSIC),
        "Number1TV.tr" to Allowed("Number1 TV", Category.MUSIC),
        // --- sports (free-to-air only) ---
        "TRTSpor.tr" to Allowed("TRT Spor", Category.SPORTS),
        "TRTSporYildiz.tr" to Allowed("TRT Spor Yıldız", Category.SPORTS),
        "ASpor.tr" to Allowed("A Spor", Category.SPORTS),
        // --- religion ---
        "DiyanetTV.tr" to Allowed("Diyanet TV", Category.RELIGION),
        // --- education ---
        "TRTEBA.tr" to Allowed("TRT EBA", Category.EDUCATION),
        "TRTEBAIlkokul.tr" to Allowed("TRT EBA İlkokul", Category.EDUCATION),
        "TRTEBALise.tr" to Allowed("TRT EBA Lise", Category.EDUCATION),
        // --- local / regional free-to-air broadcasters ---
        "AksuTV.tr" to Allowed("Aksu TV", Category.LOCAL),
        "AlanyaPostaTV.tr" to Allowed("Alanya Posta TV", Category.LOCAL),
        "AltasTV.tr" to Allowed("Altaş TV", Category.LOCAL),
        "AnadoluNetTV.tr" to Allowed("Anadolu Net TV", Category.LOCAL),
        "ATVAlanya.tr" to Allowed("ATV Alanya", Category.LOCAL),
        "BursaTV.tr" to Allowed("Bursa TV", Category.LOCAL),
        "CayTV.tr" to Allowed("Çay TV", Category.LOCAL),
        "CekmekoyTV.tr" to Allowed("Çekmeköy TV", Category.LOCAL),
        "ETVKayseri.tr" to Allowed("ETV Kayseri", Category.LOCAL),
        "ETVManisa.tr" to Allowed("ETV Manisa", Category.LOCAL),
        "GuneydoguTV.tr" to Allowed("Güneydoğu TV", Category.LOCAL),
        "Haber61TV.tr" to Allowed("Haber61 TV", Category.LOCAL),
        "IcelTV.tr" to Allowed("İçel TV", Category.LOCAL),
        "Kanal3.tr" to Allowed("Kanal 3", Category.LOCAL),
        "Kanal12.tr" to Allowed("Kanal 12", Category.LOCAL),
        "Kanal15.tr" to Allowed("Kanal 15", Category.LOCAL),
        "Kanal23.tr" to Allowed("Kanal 23", Category.LOCAL),
        "Kanal26.tr" to Allowed("Kanal 26", Category.LOCAL),
        "Kanal32.tr" to Allowed("Kanal 32", Category.LOCAL),
        "Kanal33.tr" to Allowed("Kanal 33", Category.LOCAL),
        "Kanal58.tr" to Allowed("Kanal 58", Category.LOCAL),
        "KanalFirat.tr" to Allowed("Kanal Fırat", Category.LOCAL),
        "KanalV.tr" to Allowed("Kanal V", Category.LOCAL),
        "KentTurk.tr" to Allowed("Kent Türk", Category.LOCAL),
        "KocaeliTV.tr" to Allowed("Kocaeli TV", Category.LOCAL),
        "KonyaOlayTV.tr" to Allowed("Konya Olay TV", Category.LOCAL),
        "MaviKaradenizTV.tr" to Allowed("Mavi Karadeniz TV", Category.LOCAL),
        "MTurkTV.tr" to Allowed("MTürk TV", Category.LOCAL),
        "On4TV.tr" to Allowed("On4 TV", Category.LOCAL),
        "Tivi6.tr" to Allowed("Tivi 6", Category.LOCAL),
        "TV1.tr" to Allowed("TV 1", Category.LOCAL),
        "TV41.tr" to Allowed("TV 41", Category.LOCAL),
        "TV42.tr" to Allowed("TV 42", Category.LOCAL),
        "TV52.tr" to Allowed("TV 52", Category.LOCAL),
        "TV264.tr" to Allowed("TV 264", Category.LOCAL),
        "Van65TV.tr" to Allowed("Van 65 TV", Category.LOCAL),
    )

    /**
     * Allowlisted broadcasters that stay excluded: rejected earlier because their streams carry a signed/expiring
     * token or the broadcaster's web-player app id (`docs/API_RESEARCH-tv.md`, "Rejected").
     */
    val EXCLUDED_IDS: Set<String> = setOf("ShowTV.tr", "KanalD.tr", "Teve2.tr", "TV8.tr")

    /** Pay/subscription brands in Turkey. Matched on the folded channel name and tvg-id; always dropped. */
    private val PAY_NAME_MARKERS = listOf(
        "bein", "s sport", "ssport", "eurosport", "bbc", "disney", "cartoon", "babytv", "baby tv", "nat geo",
        "natgeo", "national geographic", "discovery", "tivibu", "tod ", "tod.", "exxen", "digiturk", "d-smart", "dsmart",
        "moviesmart", "movie smart", "viasat", "fx ", "fx.", "sinema tv", "filmbox", "cinemax", "hbo",
    )

    /** Hosts of re-streaming relays/proxies and code hosting: these are not the broadcaster's own servers. */
    private val RELAY_HOST_SUFFIXES = listOf(
        "githubusercontent.com", "github.io", "workers.dev", "onrender.com", "herokuapp.com", "vercel.app",
        "netlify.app", "pages.dev", "glitch.me", "vavoo.to", "alwaysdata.net", "siteyaptim.live", "ensonhaber.com",
        "ngrok.io", "ngrok-free.app",
    )

    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val BRACKETED = Regex("\\[[^]]*]|\\([^)]*\\)")

    /** Why an entry was not accepted (for tests and diagnostics; never shown with URLs). */
    enum class Rejection { NOT_ALLOWLISTED, PAY_CHANNEL, PREVIOUSLY_REJECTED, URL_POLICY, NEEDS_HEADERS }

    /** An accepted channel, ready to be stored. */
    data class Accepted(
        val tvgId: String?,
        val name: String,
        val url: String,
        val logo: String?,
        val category: Category,
        val hints: List<Hint>,
    ) {
        /** `"Haber · Bölge kısıtlı"`: category plus honest iptv-org hints. Mapped to [ChannelGroup] by [category]. */
        val groupTitle: String get() = (listOf(category.title) + hints.map { it.label }).joinToString(" · ")
    }

    sealed interface Decision {
        data class Accept(val channel: Accepted) : Decision
        data class Reject(val reason: Rejection) : Decision
    }

    /** Applies allowlist + pay denylist + URL policy to one parsed entry. */
    fun decide(entry: M3uEntry): Decision {
        val idBase = entry.tvgId?.substringBefore('@')?.trim()?.ifEmpty { null }
        val foldedName = " " + TurkishText.fold(entry.name) + " "
        val foldedId = idBase?.let { " " + TurkishText.fold(it) + " " }.orEmpty()
        // Markers match at a word start (" bein" hits "beIN Sports" and the id "beINSports1Turk", not "Albeinx").
        if (PAY_NAME_MARKERS.any { m -> foldedName.contains(" $m") || foldedId.contains(" $m") }) {
            return Decision.Reject(Rejection.PAY_CHANNEL)
        }
        // Name matching only when the list has no tvg-id, so an unknown id never borrows an allowlisted name.
        val key = (if (idBase != null) idBase.takeIf { it in ALLOWLIST } else byNameKey[nameKey(entry.name)])
            ?: return Decision.Reject(Rejection.NOT_ALLOWLISTED)
        if (key in EXCLUDED_IDS) return Decision.Reject(Rejection.PREVIOUSLY_REJECTED)
        if (entry.httpHeaders.isNotEmpty()) return Decision.Reject(Rejection.NEEDS_HEADERS)
        if (!isAcceptableUrl(entry.url)) return Decision.Reject(Rejection.URL_POLICY)
        val allowed = ALLOWLIST.getValue(key)
        val lower = entry.name.lowercase()
        return Decision.Accept(
            Accepted(
                tvgId = entry.tvgId,
                name = allowed.displayName,
                url = entry.url,
                logo = entry.tvgLogo?.takeIf { it.startsWith("https://", ignoreCase = true) },
                category = allowed.category,
                hints = Hint.entries.filter { lower.contains(it.marker) },
            ),
        )
    }

    /**
     * Filters a whole list: accepted channels, one per broadcaster (first acceptable entry wins), sorted by category
     * then by allowlist order.
     */
    fun filter(entries: Sequence<M3uEntry>): List<Accepted> {
        val order = ALLOWLIST.keys.withIndex().associate { (i, k) -> ALLOWLIST.getValue(k).displayName to i }
        val seen = HashSet<String>()
        return entries.mapNotNull { (decide(it) as? Decision.Accept)?.channel }
            .filter { seen.add(it.name) }
            .sortedWith(compareBy({ it.category.ordinal }, { order[it.name] ?: Int.MAX_VALUE }))
            .toList()
    }

    /** URL policy: http(s), named host, no query/fragment, not a relay/proxy host. */
    fun isAcceptableUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isEmpty() || IPV4.matches(host) || host.contains(':') || host == "localhost") return false
        if (RELAY_HOST_SUFFIXES.any { host == it || host.endsWith(".$it") }) return false
        if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) return false
        if (uri.rawUserInfo != null) return false
        return true
    }

    private fun nameKey(name: String): String = TurkishText.channelKey(BRACKETED.replace(name, " "))

    private val byNameKey: Map<String, String> by lazy {
        ALLOWLIST.entries.associate { (id, a) -> nameKey(a.displayName) to id }
    }
}
