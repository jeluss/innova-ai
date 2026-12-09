package com.innova.drive.data.speedlimit

import com.innova.drive.core.model.SpeedLimit
import com.innova.drive.core.model.SpeedLimitKind
import kotlin.math.roundToInt

/** Travel direction relative to the OSM way's node order. */
enum class TravelDirection { FORWARD, BACKWARD, UNKNOWN }

/**
 * OSM `maxspeed` interpretation for Türkiye. Returns null whenever the tags do not give one clear number — never a
 * value derived from the highway class.
 */
object MaxSpeedParser {
    /**
     * Car (M1) limits from Karayolları Trafik Yönetmeliği md. 100 (RG 1/9/2010-27689 table), read from the consolidated
     * text on mevzuat.gov.tr (MevzuatNo 8182) on 2026-12-09: yerleşim yeri içinde 50, şehirlerarası çift yönlü
     * karayolu 90, bölünmüş yol 110, otoyol 120 km/s. Mapping of OSM zone codes: TR:urban → yerleşim yeri içi,
     * TR:rural → şehirlerarası çift yönlü, TR:trunk → bölünmüş yol (OSM "rural dual carriageway"),
     * TR:motorway → otoyol. The regulation lets authorities raise/lower limits by sign, so these are labelled
     * "varsayılan" and signs always win.
     */
    val TR_LEGAL_DEFAULTS_KMH: Map<String, Int> = mapOf(
        "TR:urban" to 50,
        "TR:rural" to 90,
        "TR:trunk" to 110,
        "TR:motorway" to 120,
    )

    private val NUMERIC = Regex("""^(\d{1,3})(?:\s*(km/h|kmh|kph|mph))?$""", RegexOption.IGNORE_CASE)

    /** "50", "50 km/h", "30 mph" → km/h; anything else (none, signals, walk, "50;70", "TR:urban") → null. */
    fun parseNumericKmh(raw: String?): Int? {
        val m = NUMERIC.matchEntire(raw?.trim() ?: return null) ?: return null
        val n = m.groupValues[1].toInt()
        if (n <= 0 || n > 200) return null
        return if (m.groupValues[2].equals("mph", ignoreCase = true)) (n * 1.609344).roundToInt() else n
    }

    /** Zone code from `maxspeed:type` / `source:maxspeed` / `zone:maxspeed` if it is a Turkish default zone. */
    fun zone(tags: Map<String, String>): String? =
        listOf("maxspeed:type", "source:maxspeed", "zone:maxspeed")
            .mapNotNull { tags[it]?.trim() }
            .firstOrNull { it in TR_LEGAL_DEFAULTS_KMH }

    /** Limit for one raw value + zone, or null. */
    fun fromValue(raw: String?, zone: String?, conditional: String?): SpeedLimit? {
        val value = raw?.trim()?.ifBlank { null }
        if (value != null) {
            TR_LEGAL_DEFAULTS_KMH[value]?.let { return SpeedLimit(it, SpeedLimitKind.LEGAL_DEFAULT, value, conditional) }
            val kmh = parseNumericKmh(value) ?: return null
            val kind = if (zone != null && TR_LEGAL_DEFAULTS_KMH[zone] == kmh) SpeedLimitKind.OSM_TAGGED_LEGAL_DEFAULT else SpeedLimitKind.OSM_TAGGED
            return SpeedLimit(kmh, kind, value, conditional)
        }
        val z = zone ?: return null
        return SpeedLimit(TR_LEGAL_DEFAULTS_KMH.getValue(z), SpeedLimitKind.LEGAL_DEFAULT, z, conditional)
    }

    /**
     * Limit of a way for [direction]. Direction-specific tags (`maxspeed:forward/backward`) win; with an unknown
     * direction they are used only if both directions agree.
     */
    fun resolve(tags: Map<String, String>, direction: TravelDirection): SpeedLimit? {
        val zone = zone(tags)
        val conditional = tags["maxspeed:conditional"]
        val general = tags["maxspeed"]
        val forward = tags["maxspeed:forward"]
        val backward = tags["maxspeed:backward"]
        return when (direction) {
            TravelDirection.FORWARD -> fromValue(forward ?: general, zone, conditional)
            TravelDirection.BACKWARD -> fromValue(backward ?: general, zone, conditional)
            TravelDirection.UNKNOWN -> {
                if (forward == null && backward == null) return fromValue(general, zone, conditional)
                val f = fromValue(forward ?: general, zone, conditional)
                val b = fromValue(backward ?: general, zone, conditional)
                if (f != null && b != null && f.kmh == b.kmh) f else null
            }
        }
    }
}
