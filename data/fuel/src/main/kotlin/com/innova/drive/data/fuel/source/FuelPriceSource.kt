package com.innova.drive.data.fuel.source

import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.PriceKind
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.text.HtmlTable
import com.innova.drive.data.fuel.text.TurkishText
import java.time.Instant
import java.time.ZoneId

/**
 * One verified price publisher (see docs/API_RESEARCH.md §5). Implementations perform at most a few HTTP
 * requests per call, never estimate, and return only prices they found for [FuelRegion].
 */
interface FuelPriceSource {
    /** Stable id used in cache keys. */
    val id: String
    /** Shown as FuelPrice.sourceName. */
    val displayName: String
    /** Brand keys this source can price. */
    val brands: Set<String>
    /** Fuel types this source can price. */
    val fuelTypes: Set<FuelType>
    val kind: PriceKind

    /** Prices per brand key. Throws on network/parse failure; empty map when the region is not covered. */
    suspend fun fetch(region: FuelRegion, nowMillis: Long): Map<String, List<FuelPrice>>
}

internal val ISTANBUL_ZONE: ZoneId = ZoneId.of("Europe/Istanbul")

/** Shared helpers for table-based distributor pages. */
internal object PriceTables {
    /** Column → fuel type from a header text; kerosene/heating oil/fuel oil columns are ignored. */
    fun classify(header: String): FuelType? {
        val h = TurkishText.fold(header)
        return when {
            h.contains("GAZYAG") || h.contains("GAZ YAG") || h.contains("KALORIFER") || h.contains("FUEL OIL") -> null
            h.contains("OTOGAZ") || h.contains("LPG") || h == "GAZ" -> FuelType.LPG
            h.contains("KURSUNSUZ") || h.contains("BENZIN") -> FuelType.GASOLINE
            h.contains("MOTORIN") || h.contains("DIESEL") || h.contains("DIZEL") -> FuelType.DIESEL
            else -> null
        }
    }

    /** First column index per fuel type. */
    fun columns(headers: List<String>): Map<FuelType, Int> {
        val out = linkedMapOf<FuelType, Int>()
        headers.forEachIndexed { i, h -> classify(h)?.let { t -> out.putIfAbsent(t, i) } }
        return out
    }

    /**
     * Picks the row for [region]: exact district first (ignored if the page lists it more than once with different
     * prices), then the İstanbul side row, then the province-name row. [name] extracts the folded row name.
     */
    fun pickRow(rows: List<HtmlTable.Row>, region: FuelRegion, columns: Map<FuelType, Int>, name: (HtmlTable.Row) -> String): HtmlTable.Row? {
        fun prices(r: HtmlTable.Row) = columns.values.map { r.cells.getOrNull(it) }
        region.districtKey?.let { d ->
            val matches = rows.filter { name(it) == d }
            if (matches.isNotEmpty() && matches.map(::prices).distinct().size == 1) return matches.first()
        }
        if (region.plateCode == 34) {
            val side = region.istanbulSide ?: return null
            return rows.firstOrNull { val n = name(it); n.contains("ISTANBUL") && n.contains(side.name) }
        }
        return rows.firstOrNull { name(it) == region.provinceKey }
    }

    fun pricesFrom(row: HtmlTable.Row, columns: Map<FuelType, Int>, kind: PriceKind, updatedAt: Instant, source: String): List<FuelPrice> =
        columns.mapNotNull { (type, idx) ->
            TurkishText.parsePrice(row.cells.getOrNull(idx))?.let { FuelPrice(type, it, kind, updatedAt, source) }
        }
}
