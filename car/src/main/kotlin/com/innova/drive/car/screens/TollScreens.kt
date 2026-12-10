package com.innova.drive.car.screens

import androidx.car.app.CarContext
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollKind
import com.innova.drive.core.model.TollSavedRoute
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.dataOrNull
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first

/** What the "Geçiş ücreti" screen shows. */
internal data class TollOverview(
    val crossings: List<TollTariff>,
    /** Saved routes with their total (null estimate = no item of the route exists in the current tariff). */
    val routes: List<Pair<TollSavedRoute, TollEstimate?>>,
)

private val TARIFF_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private const val ISTANBUL_BRIDGE_A = "15temmuz"
private const val ISTANBUL_BRIDGE_B = "fsm"

private fun CarContext.tl(value: BigDecimal): String = getString(R.string.car_toll_price, CarFormat.price(value))

private fun CarContext.tariffRow(date: LocalDate?): Row? = date?.let {
    Row.Builder().setTitle(getString(R.string.car_toll_tariff_date, TARIFF_DATE.format(it))).build()
}

private fun CarScreenDependencies.localTime(): LocalTime =
    Instant.ofEpochMilli(time.nowMillis()).atZone(ZoneId.systemDefault()).toLocalTime()

/**
 * Bridge / tunnel rows. 15 Temmuz and FSM share one KGM tariff, so they are one row when their prices are equal
 * (keeps the list within the 6-row limit of older hosts).
 */
private fun CarContext.crossingRows(crossings: List<TollTariff>): List<Row> {
    val a = crossings.firstOrNull { it.id == ISTANBUL_BRIDGE_A }
    val b = crossings.firstOrNull { it.id == ISTANBUL_BRIDGE_B }
    val merge = a != null && b != null && a.class1PriceTry.compareTo(b.class1PriceTry) == 0 && a.timeBands.isEmpty() && b.timeBands.isEmpty()
    return crossings.mapNotNull { c ->
        when {
            merge && c.id == ISTANBUL_BRIDGE_B -> null
            merge && c.id == ISTANBUL_BRIDGE_A -> Row.Builder().setTitle(getString(R.string.car_toll_istanbul_bridges)).addText(tl(c.class1PriceTry)).build()
            else -> {
                val night = c.timeBands.firstOrNull { !it.contains(LocalTime.NOON) }
                val text = if (night != null) {
                    getString(R.string.car_join_dot, tl(c.class1PriceTry), getString(R.string.car_toll_night, CarFormat.price(night.class1PriceTry)))
                } else {
                    tl(c.class1PriceTry)
                }
                Row.Builder().setTitle(c.route).addText(text).build()
            }
        }
    }
}

private fun latestDate(crossings: List<TollTariff>): LocalDate? = crossings.mapNotNull { it.effectiveDate }.maxOrNull()

private fun CarContext.titleWithStale(base: String, stale: AppError?): String =
    if (stale != null) getString(R.string.car_title_with_stale, base, getString(R.string.car_stale_suffix)) else base

/**
 * "Geçiş ücreti": saved routes (built on the phone, e.g. Ev → İş) with their total, and bridge / tunnel prices for
 * an otomobil (1. sınıf). The last row is the tariff date. With many routes, bridges move to their own screen.
 */
internal class TollScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : DataScreen<TollOverview>(carContext) {

    override suspend fun load(): ScreenState<TollOverview> {
        val crossings = deps.toll.crossings()
        val list = crossings.dataOrNull() ?: return ScreenState.Failed((crossings as DataResult.Error).error)
        val at = deps.localTime()
        val routes = deps.toll.savedRoutes.first().map { r -> r to deps.toll.estimate(r.items, at).dataOrNull() }
        val overview = TollOverview(list, routes)
        return when (crossings) {
            is DataResult.Success -> ScreenState.Ready(overview)
            is DataResult.Error -> ScreenState.Ready(overview, staleError = crossings.error)
        }
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template =
        ListTemplate.Builder().setTitle(carContext.getString(R.string.car_toll_title)).setHeaderAction(Action.BACK).setLoading(true).build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: TollOverview, staleError: AppError?): Template {
        val limit = carContext.listLimit()
        val crossingRows = carContext.crossingRows(data.crossings)
        val routeRows = data.routes.map { (route, estimate) -> routeRow(route, estimate) }
        val date = (listOfNotNull(latestDate(data.crossings)) + data.routes.mapNotNull { it.second?.tariffDate }).maxOrNull()
        val rows = if (routeRows.size + crossingRows.size + 1 <= limit) {
            routeRows + crossingRows
        } else {
            val more = Row.Builder()
                .setTitle(carContext.getString(R.string.car_toll_crossings))
                .setBrowsable(true)
                .setOnClickListener { screenManager.push(TollCrossingsScreen(carContext, data.crossings, staleError)) }
                .build()
            routeRows.take((limit - 2).coerceAtLeast(1)) + more
        }
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_toll_empty))
        rows.forEach(list::addItem)
        if (rows.isNotEmpty()) carContext.tariffRow(date)?.let(list::addItem)
        return ListTemplate.Builder()
            .setTitle(carContext.titleWithStale(carContext.getString(R.string.car_toll_title), staleError))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.Builder().setTitle(carContext.getString(R.string.car_action_refresh)).setOnClickListener(::reload).build())
                    .build(),
            )
            .build()
    }

    private fun routeRow(route: TollSavedRoute, estimate: TollEstimate?): Row {
        val row = Row.Builder().setTitle(route.name)
        if (estimate == null || estimate.unresolved.isNotEmpty()) {
            row.addText(carContext.getString(R.string.car_toll_route_outdated))
        } else {
            row.addText(carContext.tl(estimate.totalTry))
            row.setBrowsable(true)
            row.setOnClickListener { screenManager.push(TollRouteScreen(carContext, route.name, estimate)) }
        }
        return row.build()
    }
}

/** Bridges and tunnels only (used when saved routes take the main list). */
internal class TollCrossingsScreen(
    carContext: CarContext,
    private val crossings: List<TollTariff>,
    private val staleError: AppError?,
) : androidx.car.app.Screen(carContext) {
    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val rows = carContext.crossingRows(crossings)
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_toll_empty))
        rows.take(carContext.listLimit() - 1).forEach(list::addItem)
        carContext.tariffRow(latestDate(crossings))?.let(list::addItem)
        return ListTemplate.Builder()
            .setTitle(carContext.titleWithStale(carContext.getString(R.string.car_toll_crossings), staleError))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

/** Lines of one saved route and the total. */
internal class TollRouteScreen(
    carContext: CarContext,
    private val name: String,
    private val estimate: TollEstimate,
) : androidx.car.app.Screen(carContext) {
    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        val limit = carContext.listLimit()
        val lines = estimate.lines
        val shown = if (lines.size + 2 <= limit) lines else lines.take((limit - 2).coerceAtLeast(1))
        shown.forEach { line ->
            val t = line.tariff
            val row = Row.Builder()
            if (t.kind == TollKind.MOTORWAY && t.entry != null && t.exit != null) {
                row.setTitle(carContext.getString(R.string.car_toll_segment, t.entry, t.exit))
                val price = carContext.tl(line.priceTry)
                row.addText(
                    if (t.includedCrossingIds.isNotEmpty()) {
                        carContext.getString(R.string.car_join_dot, price, carContext.getString(R.string.car_toll_bridge_included))
                    } else {
                        price
                    },
                )
            } else {
                row.setTitle(t.route).addText(carContext.tl(line.priceTry))
            }
            list.addItem(row.build())
        }
        list.addItem(Row.Builder().setTitle(carContext.getString(R.string.car_toll_total)).addText(carContext.tl(estimate.totalTry)).build())
        carContext.tariffRow(estimate.tariffDate)?.let(list::addItem)
        return ListTemplate.Builder()
            .setTitle(name)
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
