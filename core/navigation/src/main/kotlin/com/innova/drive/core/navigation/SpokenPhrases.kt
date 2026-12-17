package com.innova.drive.core.navigation

import com.innova.drive.core.model.RouteCameraKind
import com.innova.drive.core.model.RouteInstruction
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Natural Turkish guidance phrases, built from the maneuver code and the next road's name instead of TomTom's raw text
 * (TomTom's Turkish messages read like "Bağlantı Yolu yoluna doğru sağa dönün"). Short, the way a person says them:
 * "300 metre sonra, sağa dönerek Atatürk Caddesi'ne girin", "Şimdi sola dönün, ardından sağa dönün", "Dönel kavşakta
 * ikinci çıkıştan çıkın", "Hedefinize ulaştınız". Road codes are read as words ("O-4" → "O dört"). Pure, unit tested.
 */
object SpokenPhrases {
    private val tr: Locale = Locale.forLanguageTag("tr-TR")

    /** The phrase for [a]; null when TomTom gave no text for the instruction (nothing to guide by). */
    fun announcement(a: Announcement): String? {
        val ins = a.instruction
        if (ins.message.isNullOrBlank()) return null
        val m = ins.maneuver
        val stop = isArrival(m) || m.startsWith("waypoint")
        // Reaching the destination / a stop is said once by the session ("Hedefinize ulaştınız"), not here too.
        if (a.band == 0 && stop && !m.endsWith("Left") && !m.endsWith("Right")) return null
        val action = action(ins, withStreet = a.band != 0) ?: cleanMessage(ins.message!!)
        val then = a.then?.takeIf { !stop }?.let { action(it, withStreet = false) }
        val head = when (a.band) {
            0 -> if (stop) capitalize(action) else "Şimdi $action"
            else -> "${distance(a.distanceMeters)} sonra, $action"
        }
        return if (then != null) "$head, ardından $then" else head
    }

    /**
     * What to do at [ins] in lower case ("sağa dönün", "dönel kavşakta ikinci çıkıştan çıkın"), with the next road's
     * name for turns when known; null for maneuvers without an own phrase (TomTom's text is used then).
     */
    fun action(ins: RouteInstruction, withStreet: Boolean): String? {
        val m = ins.maneuver
        val street = ins.streetName?.let(::speakableRoad)?.takeIf { withStreet && it.isNotBlank() }
        fun turn(dir: String): String = if (street != null) "$dir dönerek ${dative(street)} girin" else "$dir dönün"
        return when {
            m == "turnLeft" -> turn("sola")
            m == "turnRight" -> turn("sağa")
            m == "turnSlightLeft" -> turn("hafif sola")
            m == "turnSlightRight" -> turn("hafif sağa")
            m == "turnSharpLeft" -> turn("keskin sola")
            m == "turnSharpRight" -> turn("keskin sağa")
            m == "keepLeft" -> toward(ins)?.let { "$it yönüne solda kalın" } ?: "solda kalın"
            m == "keepRight" -> toward(ins)?.let { "$it yönüne sağda kalın" } ?: "sağda kalın"
            m == "mergeLeftLane" -> "sol şeride geçin"
            m == "mergeRightLane" -> "sağ şeride geçin"
            m == "passTollgate" -> "gişeden geçin"
            m == "makeUTurn" || m == "uTurn" -> "U dönüşü yapın"
            m == "continueStraight" || m == "straight" || m == "followStraight" -> "düz devam edin"
            m == "exitMotorwayLeft" -> exit("sol", ins)
            m == "exitMotorwayRight" -> exit("sağ", ins)
            m == "switchMotorwayLeft" -> "soldaki yola geçin"
            m == "switchMotorwayRight" -> "sağdaki yola geçin"
            m == "exitRoundabout" -> "dönel kavşaktan çıkın"
            m.startsWith("roundabout") -> {
                val n = ins.roundaboutExit
                when {
                    n != null && n in 1..10 -> "dönel kavşakta ${ORDINALS[n - 1]} çıkıştan çıkın"
                    m == "roundaboutBack" -> "dönel kavşakta geri dönün"
                    else -> "dönel kavşağa girin"
                }
            }
            m == "arriveLeft" -> "hedefiniz solda"
            m == "arriveRight" -> "hedefiniz sağda"
            m.startsWith("arrive") -> "hedefinize ulaşacaksınız"
            m == "waypointLeft" -> "durağınız solda"
            m == "waypointRight" -> "durağınız sağda"
            m.startsWith("waypoint") -> "durağınıza ulaşacaksınız"
            else -> null
        }
    }

    /** "500 metre sonra hız kamerası, sınır 70" / "… kırmızı ışık kamerası" (limit only when mapped). */
    fun camera(kind: RouteCameraKind, limitKmh: Int?, meters: Double): String {
        val what = if (kind == RouteCameraKind.RED_LIGHT) "kırmızı ışık kamerası" else "hız kamerası"
        val limit = limitKmh?.takeIf { kind != RouteCameraKind.RED_LIGHT }?.let { ", sınır $it" } ?: ""
        return "${distance(meters)} sonra $what$limit"
    }

    /** "Ortalama hız koridoru başladı, sınır 70". */
    fun sectionStart(limitKmh: Int?): String = "Ortalama hız koridoru başladı" + (limitKmh?.let { ", sınır $it" } ?: "")

    const val SECTION_END = "Koridor bitti"

    private fun exit(side: String, ins: RouteInstruction): String {
        val toward = toward(ins)
        val exitNo = ins.signpost?.exitNumber?.let { " $it numaralı" } ?: ""
        return if (toward != null) "${side}daki$exitNo çıkıştan $toward yönüne çıkın" else "${side}daki$exitNo çıkıştan çıkın"
    }

    /** Signpost direction ("Beşiktaş") ready for speech, when TomTom has one. */
    private fun toward(ins: RouteInstruction): String? =
        (ins.signpost?.toward ?: ins.signpost?.exitName)?.trim()?.takeIf { it.isNotEmpty() }?.let(::speakableRoad)

    private fun isArrival(m: String) = m.startsWith("arrive")

    /** TomTom's own text, tidied for speech (no trailing dot, road codes as words), lower-case first letter. */
    fun cleanMessage(message: String): String =
        speakableRoad(message.trim().trimEnd('.')).replaceFirstChar { it.lowercase(tr) }

    private fun capitalize(s: String) = s.replaceFirstChar { it.titlecase(tr) }

    /**
     * Distance as drivers say it: 50 / 100 / 150 / 200 / 300 / 400 / 500 / 600 / 800 metre, then 1 kilometre,
     * "1 buçuk kilometre", 2, "2 buçuk" … and whole kilometres from 5 km.
     */
    fun distance(meters: Double): String {
        if (meters < 900) {
            val m = METRE_STEPS.minBy { abs(it - meters) }
            return "$m metre"
        }
        val km = meters / 1000.0
        if (km >= 5) return "${km.roundToInt()} kilometre"
        val halves = (km * 2).roundToInt()
        val whole = halves / 2
        return if (halves % 2 == 0) "$whole kilometre" else "$whole buçuk kilometre"
    }

    private val METRE_STEPS = listOf(50, 100, 150, 200, 300, 400, 500, 600, 800)
    private val ORDINALS = listOf("birinci", "ikinci", "üçüncü", "dördüncü", "beşinci", "altıncı", "yedinci", "sekizinci", "dokuzuncu", "onuncu")

    private val ABBREVIATIONS = listOf(
        Regex("""\bCd\.?(?=\s|$)""") to "Caddesi",
        Regex("""\bCad\.(?=\s|$)""") to "Caddesi",
        Regex("""\bSk\.?(?=\s|$)""") to "Sokak",
        Regex("""\bSok\.(?=\s|$)""") to "Sokak",
        Regex("""\bBlv\.?(?=\s|$)""") to "Bulvarı",
        Regex("""\bBul\.(?=\s|$)""") to "Bulvarı",
        Regex("""\bMah\.(?=\s|$)""") to "Mahallesi",
        Regex("""\bMh\.(?=\s|$)""") to "Mahallesi",
    )

    /** "O-4", "D100", "E-80" → letters and the number in words, so TTS does not spell them. */
    private val ROAD_CODE = Regex("""\b([A-ZÇĞİÖŞÜ]{1,3})[- ]?(\d{1,3})\b\.?""")

    /** Street / road text ready for speech: abbreviations expanded, road codes as words. */
    fun speakableRoad(text: String): String {
        var t = text.trim()
        ABBREVIATIONS.forEach { (r, full) -> t = t.replace(r, full) }
        return t.replace(ROAD_CODE) { mr -> "${mr.groupValues[1]} ${number(mr.groupValues[2].toInt())}" }
    }

    /** 0–999 in Turkish words ("yüz", "iki yüz otuz dört"). */
    fun number(n: Int): String {
        if (n == 0) return "sıfır"
        val ones = listOf("", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
        val tens = listOf("", "on", "yirmi", "otuz", "kırk", "elli", "altmış", "yetmiş", "seksen", "doksan")
        val h = n / 100
        val t = (n / 10) % 10
        val o = n % 10
        return listOfNotNull(
            when (h) { 0 -> null; 1 -> "yüz"; else -> "${ones[h]} yüz" },
            tens[t].ifEmpty { null },
            ones[o].ifEmpty { null },
        ).joinToString(" ")
    }

    /**
     * Dative of a road name with an apostrophe: "Atatürk Caddesi'ne", "Bağdat Yolu'na", "Moda'ya", "Sokak'a",
     * "Bulvar'a" (two-way vowel harmony; buffer n after a possessive -ı/-i/-u/-ü ending, y after other vowels).
     */
    fun dative(name: String): String {
        val n = name.trim()
        val lower = n.lowercase(tr)
        val lastVowel = lower.lastOrNull { it in VOWELS } ?: 'e'
        val suffix = if (lastVowel in BACK_VOWELS) "a" else "e"
        val last = lower.lastOrNull() ?: return n
        val buffer = when {
            last in "ıiuü" && lower.split(' ').size > 1 -> "n"
            last in VOWELS -> "y"
            else -> ""
        }
        return "$n'$buffer$suffix"
    }

    private const val VOWELS = "aeıioöuü"
    private const val BACK_VOWELS = "aıou"
}
