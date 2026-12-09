package com.innova.drive.data.fuel

import com.innova.drive.data.fuel.text.TurkishText

/** Normalized fuel brand keys (see FuelStation.brand). */
object FuelBrands {
    const val SHELL = "shell"
    const val OPET = "opet"
    const val PO = "po"
    const val BP = "bp"
    const val TOTAL = "totalenergies"
    const val TP = "tp"
    const val AYTEMIZ = "aytemiz"
    const val LUKOIL = "lukoil"
    const val SOCAR = "socar"
    const val GO = "go"
    const val ALPET = "alpet"
    const val MOIL = "moil"
    const val SUNPET = "sunpet"

    val DISPLAY = mapOf(
        SHELL to "Shell", OPET to "Opet", PO to "Petrol Ofisi", BP to "BP", TOTAL to "TotalEnergies", TP to "TP",
        AYTEMIZ to "Aytemiz", LUKOIL to "Lukoil", SOCAR to "SOCAR", GO to "GO", ALPET to "Alpet", MOIL to "Moil",
        SUNPET to "Sunpet",
    )

    /** Folded multi-word names checked as substrings; single tokens checked as whole words. */
    private val PHRASES = listOf(
        "PETROL OFISI" to PO,
        "TURKIYE PETROLLERI" to TP,
        "TOTAL ENERGIES" to TOTAL,
        "M OIL" to MOIL,
    )
    private val TOKENS = mapOf(
        "SHELL" to SHELL, "OPET" to OPET, "PO" to PO, "BP" to BP, "TOTAL" to TOTAL, "TOTALENERGIES" to TOTAL,
        "TP" to TP, "AYTEMIZ" to AYTEMIZ, "LUKOIL" to LUKOIL, "SOCAR" to SOCAR, "GO" to GO, "ALPET" to ALPET,
        "MOIL" to MOIL, "SUNPET" to SUNPET,
    )

    /** Brand key from one free-text value (OSM brand/name/operator). */
    fun fromText(text: String?): String? {
        val folded = text?.let(TurkishText::fold)?.takeIf { it.isNotEmpty() } ?: return null
        PHRASES.firstOrNull { folded.contains(it.first) }?.let { return it.second }
        return folded.split(' ').firstNotNullOfOrNull { TOKENS[it] }
    }

    /**
     * Brand from OSM tags: `brand` wins, then `name`, then `operator` (operators are often the dealer company
     * or even a different distributor, so they are the weakest signal).
     */
    fun fromOsmTags(tags: Map<String, String>): String? =
        fromText(tags["brand"]) ?: fromText(tags["name"]) ?: fromText(tags["operator"])

    /** EPDK "FirmaMarkasi"/"Marka" values (folded) → brand key. "T" is TP (values match tppd.com.tr, see API_RESEARCH §5.5). */
    private val EPDK = mapOf(
        "OPET" to OPET, "SHELL" to SHELL, "PO" to PO, "T" to TP, "TOTALENERGIES" to TOTAL, "AYTEMIZ" to AYTEMIZ,
        "LUKOIL" to LUKOIL, "SOCAR" to SOCAR, "GO" to GO, "ALPET" to ALPET, "MOIL" to MOIL, "SUNPET" to SUNPET,
    )

    fun fromEpdkBrand(marka: String): String? = EPDK[TurkishText.fold(marka)]

    val EPDK_BRANDS: Set<String> = EPDK.values.toSet()

    /** EPDK LPG licensee (lisansUnvani) → brand, only where the licensee is the brand's own company. */
    fun fromLpgLicensee(unvan: String): String? {
        val f = TurkishText.fold(unvan)
        return when {
            f.startsWith("PETROL OFISI") -> PO
            f.startsWith("AYTEMIZ") -> AYTEMIZ
            f.startsWith("SHELL") -> SHELL
            else -> null
        }
    }

    val LPG_LICENSEE_BRANDS = setOf(PO, AYTEMIZ, SHELL)
}
