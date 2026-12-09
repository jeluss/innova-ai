package com.innova.drive.data.fuel.source

import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.network.fetchJson
import com.innova.drive.core.network.fetchText
import com.innova.drive.data.fuel.FuelBrands
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.text.HtmlTable
import com.innova.drive.data.fuel.text.TurkishText
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Petrol Ofisi district prices from `petrolofisi.com.tr/akaryakit-fiyatlari/{il}-akaryakit-fiyatlari`
 * (VAT-included `with-tax` values). The page prints no date, so `updatedAt` is the fetch time.
 */
class PetrolOfisiSource(
    private val okHttp: OkHttpClient,
    private val baseUrl: HttpUrl = "https://www.petrolofisi.com.tr/".toHttpUrl(),
) : FuelPriceSource {
    override val id = "po"
    override val displayName = "Petrol Ofisi"
    override val brands = setOf(FuelBrands.PO)
    override val fuelTypes = setOf(FuelType.GASOLINE, FuelType.DIESEL, FuelType.LPG)
    override val kind = PriceKind.BRAND_DISTRICT

    override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
        val slug = SLUG_EXCEPTIONS[region.provinceKey] ?: TurkishText.slug(region.provinceKey)
        val url = baseUrl.newBuilder().addPathSegment("akaryakit-fiyatlari").addPathSegment("$slug-akaryakit-fiyatlari").build()
        val html = okHttp.fetchText(Request.Builder().url(url).build())
        return mapOf(FuelBrands.PO to parse(html, region, Instant.ofEpochMilli(nowMillis))).filterValues { it.isNotEmpty() }
    }

    fun parse(html: String, region: FuelRegion, at: Instant): List<FuelPrice> {
        val rows = HtmlTable.rows(html, "table-prices")
        val header = rows.firstOrNull { it.attributes.contains("table-primary") } ?: rows.firstOrNull() ?: return emptyList()
        val columns = PriceTables.columns(header.cells)
        val data = rows.filter { it.attributes.contains("price-row") }
        val row = PriceTables.pickRow(data, region, columns) { r ->
            TurkishText.fold(DISTRICT_ATTR.find(r.attributes)?.groupValues?.get(1) ?: r.cells.first())
        } ?: return emptyList()
        return PriceTables.pricesFrom(row, columns, kind, at, displayName)
    }

    private companion object {
        val DISTRICT_ATTR = Regex("""data-disctrict-name="([^"]*)"""")
        val SLUG_EXCEPTIONS = mapOf("AFYONKARAHISAR" to "afyon")
    }
}

/** TP (Türkiye Petrolleri) district prices from `tppd.com.tr/{il}-akaryakit-fiyatlari`. */
class TpSource(
    private val okHttp: OkHttpClient,
    private val baseUrl: HttpUrl = "https://www.tppd.com.tr/".toHttpUrl(),
) : FuelPriceSource {
    override val id = "tp"
    override val displayName = "TP"
    override val brands = setOf(FuelBrands.TP)
    override val fuelTypes = setOf(FuelType.GASOLINE, FuelType.DIESEL, FuelType.LPG)
    override val kind = PriceKind.BRAND_DISTRICT

    override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
        val url = baseUrl.newBuilder().addPathSegment("${TurkishText.slug(region.provinceKey)}-akaryakit-fiyatlari").build()
        val html = okHttp.fetchText(Request.Builder().url(url).build())
        return mapOf(FuelBrands.TP to parse(html, region, Instant.ofEpochMilli(nowMillis))).filterValues { it.isNotEmpty() }
    }

    fun parse(html: String, region: FuelRegion, at: Instant): List<FuelPrice> {
        val rows = HtmlTable.rows(html)
        val header = rows.firstOrNull() ?: return emptyList()
        val columns = PriceTables.columns(header.cells)
        val row = PriceTables.pickRow(rows.drop(1), region, columns) { TurkishText.fold(it.cells.first()) } ?: return emptyList()
        return PriceTables.pricesFrom(row, columns, kind, at, displayName)
    }
}

/**
 * Aytemiz province prices (gasoline, diesel) from the all-provinces table on
 * `aytemiz.com.tr/akaryakit-fiyatlari/benzin-fiyatlari`. LPG needs an ASP.NET post-back → not supported.
 */
class AytemizSource(
    private val okHttp: OkHttpClient,
    private val baseUrl: HttpUrl = "https://www.aytemiz.com.tr/".toHttpUrl(),
) : FuelPriceSource {
    override val id = "aytemiz"
    override val displayName = "Aytemiz"
    override val brands = setOf(FuelBrands.AYTEMIZ)
    override val fuelTypes = setOf(FuelType.GASOLINE, FuelType.DIESEL)
    override val kind = PriceKind.BRAND_DISTRICT

    override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
        val url = baseUrl.newBuilder().addPathSegments("akaryakit-fiyatlari/benzin-fiyatlari").build()
        val html = okHttp.fetchText(Request.Builder().url(url).build())
        return mapOf(FuelBrands.AYTEMIZ to parse(html, region, Instant.ofEpochMilli(nowMillis))).filterValues { it.isNotEmpty() }
    }

    fun parse(html: String, region: FuelRegion, at: Instant): List<FuelPrice> {
        val rows = HtmlTable.rows(html, "fuel-price-table")
        val header = rows.firstOrNull() ?: return emptyList()
        val columns = PriceTables.columns(header.cells).filterKeys { it != FuelType.LPG }
        // Province-level table: never match on district.
        val provinceOnly = region.copy(districtKey = null, districtName = null)
        val row = PriceTables.pickRow(rows.drop(1), provinceOnly, columns) { TurkishText.fold(it.cells.first()) } ?: return emptyList()
        return PriceTables.pricesFrom(row, columns, kind, at, displayName)
    }
}

/**
 * Shell district prices from the public JSON API behind the official price panel (pompafiyat.turkiyeshell.com,
 * embedded on shell.com.tr). Shell publishes "il tavan tavsiye" (recommended ceiling) prices; labelled BRAND_DISTRICT.
 */
class ShellSource(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val baseUrl: HttpUrl = "https://pompafiyat.turkiyeshell.com/api/".toHttpUrl(),
) : FuelPriceSource {
    override val id = "shell"
    override val displayName = "Shell"
    override val brands = setOf(FuelBrands.SHELL)
    override val fuelTypes = setOf(FuelType.GASOLINE, FuelType.DIESEL, FuelType.LPG)
    override val kind = PriceKind.BRAND_DISTRICT

    @Serializable data class County(val countyCode: String, val countyName: String)
    @Serializable data class Product(val fepProductCode: String, val fepProductName: String? = null, val webProductName: String? = null, val genProductName: String? = null)
    @Serializable data class CountyPrices(val countyCode: String, val countyName: String? = null, val prices: Map<String, Double?> = emptyMap())
    @Serializable data class Group(val cityCode: String? = null, val counties: List<CountyPrices> = emptyList())
    @Serializable data class PricesResponse(val products: List<Product> = emptyList(), val groups: List<Group> = emptyList())
    @Serializable data class SourceText(val content: String? = null)

    override suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>> {
        val district = region.districtKey ?: return emptyMap()
        val city = region.plateCode.toString().padStart(3, '0')
        val counties = okHttp.fetchJson(get("Public/counties", "citycode" to city), json, ListSerializer(County.serializer()))
        val county = counties.firstOrNull { TurkishText.fold(it.countyName) == district } ?: return emptyMap()
        val prices = okHttp.fetchJson(get("Public/prices", "citycode" to city, "countycode" to county.countyCode), json, PricesResponse.serializer())
        val effective = effectiveDate() ?: Instant.ofEpochMilli(nowMillis)
        return mapOf(FuelBrands.SHELL to parse(prices, county.countyCode, effective)).filterValues { it.isNotEmpty() }
    }

    fun parse(r: PricesResponse, countyCode: String, at: Instant): List<FuelPrice> {
        val county = r.groups.flatMap { it.counties }.firstOrNull { it.countyCode == countyCode } ?: return emptyList()
        val byType = linkedMapOf<FuelType, FuelPrice>()
        for (p in r.products) {
            val label = listOfNotNull(p.fepProductName, p.genProductName, p.webProductName?.let(HtmlTable::text)).joinToString(" ")
            val type = classifyProduct(label) ?: continue
            val value = county.prices[p.fepProductCode]?.toBigDecimal()?.toPlainString()
            val price = TurkishText.parsePrice(value) ?: continue
            byType.putIfAbsent(type, FuelPrice(type, price, kind, at, displayName))
        }
        return byType.values.toList()
    }

    /** `Public/sources` → EFFECTIVE_DATE "08.12.2026" (start of day, Europe/Istanbul). Best effort. */
    private suspend fun effectiveDate(): Instant? = try {
        val m = okHttp.fetchJson(get("Public/sources"), json, MapSerializer(String.serializer(), SourceText.serializer()))
        parseEffectiveDate(m["EFFECTIVE_DATE"]?.content)
    } catch (c: CancellationException) {
        throw c
    } catch (_: Exception) {
        null
    }

    private fun get(path: String, vararg params: Pair<String, String>): Request {
        val b = baseUrl.newBuilder().addPathSegments(path)
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return Request.Builder().url(b.build()).header("Accept", "application/json").build()
    }

    companion object {
        private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

        fun parseEffectiveDate(s: String?): Instant? = s?.trim()?.let {
            runCatching { LocalDate.parse(it, DATE).atStartOfDay(ISTANBUL_ZONE).toInstant() }.getOrNull()
        }

        fun classifyProduct(label: String): FuelType? {
            val f = TurkishText.fold(label)
            return when {
                f.contains("LPG") || f.contains("OTOGAZ") || f.contains("AUTOGAS") -> FuelType.LPG
                f.contains("KEROSEN") || f.contains("GAZ YAGI") || f.contains("KALYAK") || f.contains("FUEL OIL") || Regex("\\bFO\\d").containsMatchIn(f) -> null
                f.contains("DIESEL") || f.contains("MOTORIN") -> FuelType.DIESEL
                f.contains("KURSUZ") || f.contains("KURSUNSUZ") || f.contains("BENZIN") -> FuelType.GASOLINE
                else -> null
            }
        }
    }
}
