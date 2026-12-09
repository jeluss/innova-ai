package com.innova.drive.data.fuel.region

import com.innova.drive.core.network.geocode.ReverseGeocode
import com.innova.drive.data.fuel.text.TurkishText
import kotlinx.serialization.Serializable

enum class IstanbulSide { ANADOLU, AVRUPA }

/** Turkish province (il) and district (ilçe) a price lookup is for. Keys are [TurkishText.fold]ed. */
@Serializable
data class FuelRegion(
    val provinceName: String,
    val provinceKey: String,
    val plateCode: Int,
    val districtName: String?,
    val districtKey: String?,
    val istanbulSide: IstanbulSide?,
) {
    /** Cache key part. */
    val key: String get() = "$plateCode:${districtKey ?: "-"}"

    /** EPDK uses 341 (Anadolu) / 342 (Avrupa) for İstanbul; null when the side is unknown. */
    val epdkPlateParam: Int?
        get() = if (plateCode == 34) when (istanbulSide) {
            IstanbulSide.ANADOLU -> 341
            IstanbulSide.AVRUPA -> 342
            null -> null
        } else plateCode

    companion object {
        /** Null outside Turkey or when the province cannot be identified. */
        fun from(geo: ReverseGeocode): FuelRegion? {
            if (geo.countryCode != null && geo.countryCode != "tr") return null
            val provinceName = geo.province ?: return null
            val provinceKey = TurkishText.fold(provinceName)
            val plate = geo.plateCode ?: Provinces.plateFor(provinceKey) ?: return null
            val districtKey = geo.district?.let(TurkishText::fold)?.takeIf { it.isNotEmpty() && it != provinceKey }
            val side = if (plate == 34) districtKey?.let(Provinces::istanbulSide) else null
            return FuelRegion(provinceName, Provinces.canonicalKey(plate) ?: provinceKey, plate, geo.district?.takeIf { districtKey != null }, districtKey, side)
        }
    }
}

/** Static Turkish administrative data (public, stable). */
object Provinces {
    /** Plate code → folded province name. */
    private val BY_PLATE: Map<Int, String> = listOf(
        "ADANA", "ADIYAMAN", "AFYONKARAHISAR", "AGRI", "AMASYA", "ANKARA", "ANTALYA", "ARTVIN", "AYDIN", "BALIKESIR",
        "BILECIK", "BINGOL", "BITLIS", "BOLU", "BURDUR", "BURSA", "CANAKKALE", "CANKIRI", "CORUM", "DENIZLI",
        "DIYARBAKIR", "EDIRNE", "ELAZIG", "ERZINCAN", "ERZURUM", "ESKISEHIR", "GAZIANTEP", "GIRESUN", "GUMUSHANE", "HAKKARI",
        "HATAY", "ISPARTA", "MERSIN", "ISTANBUL", "IZMIR", "KARS", "KASTAMONU", "KAYSERI", "KIRKLARELI", "KIRSEHIR",
        "KOCAELI", "KONYA", "KUTAHYA", "MALATYA", "MANISA", "KAHRAMANMARAS", "MARDIN", "MUGLA", "MUS", "NEVSEHIR",
        "NIGDE", "ORDU", "RIZE", "SAKARYA", "SAMSUN", "SIIRT", "SINOP", "SIVAS", "TEKIRDAG", "TOKAT",
        "TRABZON", "TUNCELI", "SANLIURFA", "USAK", "VAN", "YOZGAT", "ZONGULDAK", "AKSARAY", "BAYBURT", "KARAMAN",
        "KIRIKKALE", "BATMAN", "SIRNAK", "BARTIN", "ARDAHAN", "IGDIR", "YALOVA", "KARABUK", "KILIS", "OSMANIYE", "DUZCE",
    ).mapIndexed { i, name -> (i + 1) to name }.toMap()

    private val BY_NAME: Map<String, Int> = BY_PLATE.entries.associate { (k, v) -> v to k } +
        mapOf("AFYON" to 3, "K MARAS" to 46, "ICEL" to 33)

    /** İstanbul districts on the Asian side; every other İstanbul district is on the European side. */
    private val ISTANBUL_ANADOLU = setOf(
        "ADALAR", "ATASEHIR", "BEYKOZ", "CEKMEKOY", "KADIKOY", "KARTAL", "MALTEPE", "PENDIK", "SANCAKTEPE",
        "SULTANBEYLI", "SILE", "TUZLA", "UMRANIYE", "USKUDAR",
    )
    private val ISTANBUL_AVRUPA = setOf(
        "ARNAVUTKOY", "AVCILAR", "BAGCILAR", "BAHCELIEVLER", "BAKIRKOY", "BASAKSEHIR", "BAYRAMPASA", "BESIKTAS",
        "BEYLIKDUZU", "BEYOGLU", "BUYUKCEKMECE", "CATALCA", "ESENLER", "ESENYURT", "EYUP", "EYUPSULTAN", "FATIH",
        "GAZIOSMANPASA", "GUNGOREN", "KAGITHANE", "KUCUKCEKMECE", "SARIYER", "SILIVRI", "SULTANGAZI", "SISLI", "ZEYTINBURNU",
    )

    fun plateFor(foldedProvince: String): Int? = BY_NAME[foldedProvince]
    fun canonicalKey(plate: Int): String? = BY_PLATE[plate]

    fun istanbulSide(foldedDistrict: String): IstanbulSide? = when (foldedDistrict) {
        in ISTANBUL_ANADOLU -> IstanbulSide.ANADOLU
        in ISTANBUL_AVRUPA -> IstanbulSide.AVRUPA
        else -> null
    }
}
