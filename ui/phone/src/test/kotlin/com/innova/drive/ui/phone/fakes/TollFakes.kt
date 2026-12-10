package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollEstimateLine
import com.innova.drive.core.model.TollKind
import com.innova.drive.core.model.TollMotorway
import com.innova.drive.core.model.TollOperator
import com.innova.drive.core.model.TollRepository
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollSavedRoute
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.TollTariffInfo
import com.innova.drive.core.model.TollTariffSource
import com.innova.drive.core.model.TollTimeBand
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

// TEST-ONLY toll tariffs. Names are prefixed "Örnek"/"Test" and URLs use test.invalid so nothing here can be mistaken
// for a real published price.

object TollTestData {
    private const val KGM_URL = "https://test.invalid/kgm/1-ornek.pdf"
    private const val MW_URL = "https://test.invalid/kgm/2-ornek-otoyolu.pdf"
    const val OPERATOR_URL = "https://test.invalid/tunel/ucret"

    val jan: LocalDate = LocalDate.of(2026, 1, 1)
    val jul: LocalDate = LocalDate.of(2026, 7, 1)

    val bridge = TollTariff(
        id = "test-bridge", kind = TollKind.BRIDGE, operator = TollOperator.BOT, route = "Örnek Köprüsü",
        entry = null, exit = null, class1PriceTry = BigDecimal("1170.00"), effectiveDate = jul, sourceUrl = KGM_URL,
    )
    val cityBridge = TollTariff(
        id = "test-city", kind = TollKind.BRIDGE, operator = TollOperator.KGM, route = "Test Şehir Köprüsü",
        entry = null, exit = null, class1PriceTry = BigDecimal("59.00"), effectiveDate = jan, sourceUrl = KGM_URL,
    )
    val tunnel = TollTariff(
        id = "test-tunnel", kind = TollKind.TUNNEL, operator = TollOperator.BOT, route = "Test Tüneli",
        entry = null, exit = null, class1PriceTry = BigDecimal("280.00"), effectiveDate = null, sourceUrl = OPERATOR_URL,
        timeBands = listOf(
            TollTimeBand(LocalTime.of(5, 0), LocalTime.of(23, 59), BigDecimal("280.00")),
            TollTimeBand(LocalTime.of(0, 0), LocalTime.of(4, 59), BigDecimal("140.00")),
        ),
    )
    val crossings = listOf(cityBridge, bridge, tunnel)

    val motorway = TollMotorway(
        id = "test-mw", name = "Örnek Otoyolu", operator = TollOperator.BOT,
        stations = listOf("Örnek Giriş", "Test Kavşağı", "Örnek Köprü Gişesi", "Test Çıkışı"),
        effectiveDate = jul, sourceUrl = MW_URL,
    )

    private fun fare(entry: String, exit: String, price: String, included: Set<String> = emptySet(), separate: Set<String> = emptySet()) = TollTariff(
        id = "mw:test-mw:$entry>$exit", kind = TollKind.MOTORWAY, operator = TollOperator.BOT, route = motorway.name,
        entry = entry, exit = exit, class1PriceTry = BigDecimal(price), effectiveDate = jul, sourceUrl = MW_URL,
        includedCrossingIds = included, separateCrossingIds = separate,
    )

    /** Includes the bridge in the price. */
    val fareIncluded = fare("Örnek Giriş", "Test Çıkışı", "1500.00", included = setOf(bridge.id))

    /** The bridge is paid separately at its own gate. */
    val fareSeparate = fare("Örnek Köprü Gişesi", "Test Çıkışı", "320.50", separate = setOf(bridge.id))

    val farePlain = fare("Örnek Giriş", "Test Kavşağı", "85.25")

    val fares = listOf(farePlain, fareIncluded, fareSeparate)

    val savedRoute = TollSavedRoute(
        "route-1", "Ev → İş (Test)",
        listOf(TollRouteItem.Motorway(motorway.id, "Örnek Köprü Gişesi", "Test Çıkışı"), TollRouteItem.Crossing(cityBridge.id)),
    )
    val outdatedRoute = TollSavedRoute("route-2", "Eski rota (Test)", listOf(TollRouteItem.Crossing("removed-bridge")))

    val info = TollTariffInfo(
        latestEffectiveDate = jul,
        retrievedOn = LocalDate.of(2026, 12, 10),
        sources = listOf(
            TollTariffSource(cityBridge.route, KGM_URL, jan),
            TollTariffSource(bridge.route, KGM_URL, jul),
            TollTariffSource(motorway.name, MW_URL, jul),
            TollTariffSource(tunnel.route, OPERATOR_URL, null),
        ),
    )
}

/**
 * In-memory [TollRepository]. [estimate] follows the published rules the real calculator encodes: a fare that includes
 * a crossing absorbs one explicit crossing; a fare that requires one adds it when the route does not list it.
 */
class FakeTollRepository(
    var crossingsResult: DataResult<List<TollTariff>> = DataResult.Success(TollTestData.crossings, TestData.provenance),
    var motorwaysResult: DataResult<List<TollMotorway>> = DataResult.Success(listOf(TollTestData.motorway), TestData.provenance),
    var infoResult: DataResult<TollTariffInfo> = DataResult.Success(TollTestData.info, TestData.provenance),
    routes: List<TollSavedRoute> = emptyList(),
) : TollRepository {
    val routesFlow = MutableStateFlow(routes)
    val calls = mutableListOf<String>()
    var failWrites = false

    override suspend fun crossings(forceRefresh: Boolean): DataResult<List<TollTariff>> {
        calls += "crossings:$forceRefresh"
        return crossingsResult
    }

    override suspend fun motorways(): DataResult<List<TollMotorway>> = motorwaysResult

    override suspend fun entries(motorwayId: String): DataResult<List<String>> {
        val entries = TollTestData.fares.filter { motorwayId == TollTestData.motorway.id }.mapNotNull { it.entry }.distinct()
        return if (entries.isEmpty()) DataResult.Error(AppError.NoData) else DataResult.Success(entries, TestData.provenance)
    }

    override suspend fun exits(motorwayId: String, entry: String): DataResult<List<TollTariff>> {
        val exits = TollTestData.fares.filter { motorwayId == TollTestData.motorway.id && it.entry == entry }
        return if (exits.isEmpty()) DataResult.Error(AppError.NoData) else DataResult.Success(exits, TestData.provenance)
    }

    override suspend fun fare(motorwayId: String, entry: String, exit: String): DataResult<TollTariff> =
        TollTestData.fares.firstOrNull { motorwayId == TollTestData.motorway.id && it.entry == entry && it.exit == exit }
            ?.let { DataResult.Success(it, TestData.provenance) } ?: DataResult.Error(AppError.NoData)

    override suspend fun estimate(items: List<TollRouteItem>, at: LocalTime?): DataResult<TollEstimate> {
        calls += "estimate:${items.size}"
        if (items.isEmpty()) return DataResult.Error(AppError.NoData)
        val byId = TollTestData.crossings.associateBy { it.id }
        val resolved = items.map { item ->
            item to when (item) {
                is TollRouteItem.Crossing -> byId[item.crossingId]
                is TollRouteItem.Motorway -> TollTestData.fares.firstOrNull { it.entry == item.entry && it.exit == item.exit }
            }
        }
        val included = resolved.mapNotNull { it.second }.flatMap { it.includedCrossingIds }.toMutableList()
        val explicit = resolved.mapNotNull { (it.first as? TollRouteItem.Crossing)?.crossingId }.toSet()
        val lines = ArrayList<TollEstimateLine>()
        resolved.forEach { (item, t) ->
            if (t == null) return@forEach
            when (item) {
                is TollRouteItem.Crossing -> if (!included.remove(item.crossingId)) lines += TollEstimateLine(t, t.priceAt(at))
                is TollRouteItem.Motorway -> {
                    t.separateCrossingIds.filterNot { it in explicit }.mapNotNull { byId[it] }.forEach { lines += TollEstimateLine(it, it.priceAt(at), addedForRoute = true) }
                    lines += TollEstimateLine(t, t.priceAt(at))
                }
            }
        }
        if (lines.isEmpty()) return DataResult.Error(AppError.NoData)
        return DataResult.Success(
            TollEstimate(
                lines = lines,
                totalTry = lines.fold(BigDecimal.ZERO.setScale(2)) { acc, l -> acc + l.priceTry },
                tariffDate = lines.mapNotNull { it.tariff.effectiveDate }.maxOrNull(),
                unresolved = resolved.filter { it.second == null }.map { it.first },
            ),
            TestData.provenance,
        )
    }

    override val savedRoutes: Flow<List<TollSavedRoute>> = routesFlow

    override suspend fun saveRoute(route: TollSavedRoute) {
        if (failWrites) error("disk full")
        calls += "save:${route.id}"
        val list = routesFlow.value
        val i = list.indexOfFirst { it.id == route.id }
        routesFlow.value = if (i >= 0) list.toMutableList().also { it[i] = route } else list + route
    }

    override suspend fun deleteRoute(id: String) {
        if (failWrites) error("disk full")
        calls += "delete:$id"
        routesFlow.value = routesFlow.value.filterNot { it.id == id }
    }

    override suspend fun tariffInfo(): DataResult<TollTariffInfo> = infoResult

    override suspend fun checkPublishedTariffs(): DataResult<Boolean> = DataResult.Success(false, TestData.provenance)
}
