package com.innova.drive.core.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

/*
 * Otoyol ve köprü geçiş ücretleri — vehicle class 1 (otomobil: two axles, wheelbase < 3.20 m) only.
 * Every price is a cell printed in the publisher's tariff document (KGM "Otoyol ve Köprü Geçiş Ücretleri"
 * PDFs, Avrasya Tüneli operator site). Nothing is interpolated; a pair the document does not list has no fare.
 * See docs/API_RESEARCH.md §13.
 */

enum class TollKind { BRIDGE, TUNNEL, MOTORWAY }

/** Who operates the facility, as listed by KGM: KGM itself or a build-operate-transfer (Yap-İşlet-Devret) company. */
enum class TollOperator { KGM, BOT }

/** A price that applies only in a time window (Avrasya Tüneli day/night). [to] is inclusive ("05:00–23:59"). */
data class TollTimeBand(val from: LocalTime, val to: LocalTime, val class1PriceTry: BigDecimal) {
    fun contains(time: LocalTime): Boolean =
        if (!from.isAfter(to)) !time.isBefore(from) && !time.isAfter(to) else !time.isBefore(from) || !time.isAfter(to)
}

/** One priced passage: a bridge/tunnel crossing or an entry→exit pair of a motorway. */
data class TollTariff(
    /** Crossings: "osmangazi", "fsm", … ; motorway fares: "mw:<motorwayId>:<entry>><exit>". */
    val id: String,
    val kind: TollKind,
    val operator: TollOperator,
    /** Bridge / tunnel name, or the motorway name. */
    val route: String,
    /** Entry station (motorways only). */
    val entry: String?,
    /** Exit station (motorways only). */
    val exit: String?,
    /** Class-1 price in TRY (VAT included, as published). For time-banded crossings: the daytime price. */
    val class1PriceTry: BigDecimal,
    /** "… tarihinden itibaren geçerlidir" date of the document; null when the publisher states none (Avrasya). */
    val effectiveDate: LocalDate?,
    val sourceUrl: String,
    /** Non-empty only when the price depends on the time of day. */
    val timeBands: List<TollTimeBand> = emptyList(),
    /** Crossing ids already contained in this price (e.g. Malkara→1915 Çanakkale Köprüsü G-5 includes the bridge). */
    val includedCrossingIds: Set<String> = emptySet(),
    /**
     * Crossing ids charged separately at their own gate on this trip (Gebze–Bursa from "Osmangazi Köprüsü (İzmir
     * Yönü)": the bridge gate takes the bridge fee, the exit gate only the motorway part).
     */
    val separateCrossingIds: Set<String> = emptySet(),
) {
    /** Price at [time]; the daytime/default price when [time] is null or no band matches. */
    fun priceAt(time: LocalTime?): BigDecimal =
        time?.let { t -> timeBands.firstOrNull { it.contains(t) }?.class1PriceTry } ?: class1PriceTry
}

/** A tolled motorway network with its own entry/exit matrix. */
data class TollMotorway(
    val id: String,
    val name: String,
    val operator: TollOperator,
    /** Stations in document order (entry-only / exit-only stations included). */
    val stations: List<String>,
    val effectiveDate: LocalDate,
    val sourceUrl: String,
)

/** One element of a user-built route. */
sealed interface TollRouteItem {
    data class Crossing(val crossingId: String) : TollRouteItem
    data class Motorway(val motorwayId: String, val entry: String, val exit: String) : TollRouteItem
}

/** A saved combination, e.g. "Ev → İş" = Osmangazi + Gebze–Bursa (Osmangazi → Bursa Kuzey). */
data class TollSavedRoute(val id: String, val name: String, val items: List<TollRouteItem>)

data class TollEstimateLine(
    val tariff: TollTariff,
    /** Price used for this line (time band applied). */
    val priceTry: BigDecimal,
    /** True when the line was added because a motorway fare in the route requires that crossing separately. */
    val addedForRoute: Boolean = false,
)

data class TollEstimate(
    val lines: List<TollEstimateLine>,
    val totalTry: BigDecimal,
    /** Latest effective date among the tariffs used; null when none states a date. */
    val tariffDate: LocalDate?,
    /** Items that do not exist in the current tariff (e.g. a station renamed in a new tariff year). */
    val unresolved: List<TollRouteItem> = emptyList(),
)

data class TollTariffSource(val title: String, val url: String, val effectiveDate: LocalDate?)

data class TollTariffInfo(
    /** Latest effective date over all bundled tariffs (the "Tarife: 01.07.2026" line). */
    val latestEffectiveDate: LocalDate?,
    /** When the bundled table was built from the official documents. */
    val retrievedOn: LocalDate,
    /** Every document used — for Ayarlar › Hakkında › Veri kaynakları. */
    val sources: List<TollTariffSource>,
)

/**
 * Toll tariffs. The tariff table is bundled (built at development time from the official PDFs by
 * `tools/toll/build_toll_tariffs.py`); only the Avrasya Tüneli price is refreshed at runtime from the operator,
 * falling back to the last good / bundled value.
 */
interface TollRepository {
    /** Bridges and tunnels with a single class-1 price, in display order. */
    suspend fun crossings(forceRefresh: Boolean = false): DataResult<List<TollTariff>>

    suspend fun motorways(): DataResult<List<TollMotorway>>

    /** Stations of [motorwayId] that can be entered (have at least one fare). */
    suspend fun entries(motorwayId: String): DataResult<List<String>>

    /** All fares from [entry] on [motorwayId], in station order. */
    suspend fun exits(motorwayId: String, entry: String): DataResult<List<TollTariff>>

    /** Fare for entry → exit; `Error(NoData)` when the tariff lists no such pair. */
    suspend fun fare(motorwayId: String, entry: String, exit: String): DataResult<TollTariff>

    /**
     * Total for [items] in order. Crossings already included in a motorway fare are not charged twice; crossings a
     * fare requires separately are added once ([TollEstimateLine.addedForRoute]). [at] selects time-band prices.
     */
    suspend fun estimate(items: List<TollRouteItem>, at: LocalTime? = null): DataResult<TollEstimate>

    val savedRoutes: Flow<List<TollSavedRoute>>

    /** Inserts or replaces (by [TollSavedRoute.id]). */
    suspend fun saveRoute(route: TollSavedRoute)

    suspend fun deleteRoute(id: String)

    suspend fun tariffInfo(): DataResult<TollTariffInfo>

    /**
     * Compares the documents linked from KGM's tariff page with the bundled ones. Success(true) = KGM publishes a
     * different set (a new tariff period); the bundled table should be rebuilt.
     */
    suspend fun checkPublishedTariffs(): DataResult<Boolean>
}
