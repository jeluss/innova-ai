package com.innova.drive.data.toll

import com.innova.drive.core.model.TollKind
import com.innova.drive.core.model.TollMotorway
import com.innova.drive.core.model.TollOperator
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.TollTimeBand
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * The bundled tariff table (`assets/toll_tariffs.json`, schema 1), produced by `tools/toll/build_toll_tariffs.py`
 * from the official documents. Prices are stored in kuruş (integers) so no rounding happens anywhere.
 */
internal class TollTable(
    val retrievedOn: LocalDate,
    val indexUrl: String,
    val crossings: List<TollTariff>,
    val motorways: List<MotorwayTable>,
) {
    private val byId = motorways.associateBy { it.info.id }
    fun motorway(id: String): MotorwayTable? = byId[id]
    fun crossing(id: String): TollTariff? = crossings.firstOrNull { it.id == id }
}

internal class MotorwayTable(val info: TollMotorway, fares: List<TollTariff>) {
    private val byPair: Map<Pair<String, String>, TollTariff> = fares.associateBy { it.entry!! to it.exit!! }
    private val order = info.stations.withIndex().associate { it.value to it.index }

    fun fare(entry: String, exit: String): TollTariff? = byPair[entry to exit]

    val entries: List<String> = info.stations.filter { s -> fares.any { it.entry == s } }

    fun exits(entry: String): List<TollTariff> =
        byPair.values.filter { it.entry == entry }.sortedBy { order[it.exit] ?: Int.MAX_VALUE }

    val fareCount: Int get() = byPair.size
}

internal object TollTableParser {
    const val SCHEMA = 1
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    internal data class Band(val from: String, val to: String, val price: Long)

    @Serializable
    internal data class Crossing(
        val id: String,
        val name: String,
        val kind: String,
        val operator: String,
        val price: Long,
        val effectiveDate: String? = null,
        val sourceUrl: String,
        val timeBands: List<Band> = emptyList(),
    )

    @Serializable
    internal data class Motorway(
        val id: String,
        val name: String,
        val operator: String,
        val symmetric: Boolean,
        val effectiveDate: String,
        val sourceUrl: String,
        val stations: List<String>,
        /** `[entryIndex, exitIndex, kurus]` or `[entryIndex, exitIndex, kurus, {"includes":[…]} | {"requires":[…]}]`. */
        val fares: List<JsonArray>,
    )

    @Serializable
    internal data class Root(
        val schema: Int,
        val vehicleClass: Int,
        val currency: String,
        val priceUnit: String,
        val retrievedOn: String,
        val indexUrl: String,
        val crossings: List<Crossing>,
        val motorways: List<Motorway>,
    )

    /** Throws (IllegalArgumentException / SerializationException) on anything unexpected — never a partial table. */
    fun parse(text: String): TollTable {
        val root = json.decodeFromString(Root.serializer(), text)
        require(root.schema == SCHEMA) { "unsupported schema ${root.schema}" }
        require(root.vehicleClass == 1 && root.currency == "TRY" && root.priceUnit == "kurus") { "unexpected units" }
        val crossings = root.crossings.map { c ->
            TollTariff(
                id = c.id,
                kind = TollKind.valueOf(c.kind).also { require(it != TollKind.MOTORWAY) },
                operator = TollOperator.valueOf(c.operator),
                route = c.name,
                entry = null,
                exit = null,
                class1PriceTry = kurus(c.price),
                effectiveDate = c.effectiveDate?.let(LocalDate::parse),
                sourceUrl = c.sourceUrl,
                timeBands = c.timeBands.map { TollTimeBand(LocalTime.parse(it.from), LocalTime.parse(it.to), kurus(it.price)) },
            )
        }
        require(crossings.map { it.id }.toSet().size == crossings.size) { "duplicate crossing id" }
        val crossingIds = crossings.map { it.id }.toSet()
        val motorways = root.motorways.map { m -> motorway(m, crossingIds) }
        require(motorways.map { it.info.id }.toSet().size == motorways.size) { "duplicate motorway id" }
        return TollTable(LocalDate.parse(root.retrievedOn), root.indexUrl, crossings, motorways)
    }

    private fun motorway(m: Motorway, crossingIds: Set<String>): MotorwayTable {
        require(m.stations.isNotEmpty() && m.stations.toSet().size == m.stations.size) { "${m.id}: bad stations" }
        val info = TollMotorway(
            id = m.id,
            name = m.name,
            operator = TollOperator.valueOf(m.operator),
            stations = m.stations,
            effectiveDate = LocalDate.parse(m.effectiveDate),
            sourceUrl = m.sourceUrl,
        )
        val fares = ArrayList<TollTariff>(m.fares.size * if (m.symmetric) 2 else 1)
        for (row in m.fares) {
            require(row.size in 3..4) { "${m.id}: bad fare $row" }
            val a = m.stations[row[0].jsonPrimitive.long.toInt()]
            val b = m.stations[row[1].jsonPrimitive.long.toInt()]
            require(a != b) { "${m.id}: U-turn cell in table" }
            val price = row[2].jsonPrimitive.long.also { require(it >= 0) { "${m.id}: negative price" } }
            val rules = row.getOrNull(3) as JsonObject?
            val includes = rules?.get("includes")?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
            val requires = rules?.get("requires")?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
            require(crossingIds.containsAll(includes + requires)) { "${m.id}: unknown crossing in $row" }
            fares += fare(info, a, b, price, includes, requires)
            if (m.symmetric) fares += fare(info, b, a, price, includes, requires)
        }
        return MotorwayTable(info, fares)
    }

    private fun fare(m: TollMotorway, entry: String, exit: String, price: Long, includes: Set<String>, requires: Set<String>) =
        TollTariff(
            id = fareId(m.id, entry, exit),
            kind = TollKind.MOTORWAY,
            operator = m.operator,
            route = m.name,
            entry = entry,
            exit = exit,
            class1PriceTry = kurus(price),
            effectiveDate = m.effectiveDate,
            sourceUrl = m.sourceUrl,
            includedCrossingIds = includes,
            separateCrossingIds = requires,
        )

    fun fareId(motorwayId: String, entry: String, exit: String) = "mw:$motorwayId:$entry>$exit"

    fun kurus(value: Long): BigDecimal = BigDecimal.valueOf(value, 2)
}
