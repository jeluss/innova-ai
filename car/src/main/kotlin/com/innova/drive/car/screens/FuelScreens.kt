package com.innova.drive.car.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.NavigationTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun CarScreenDependencies.currentSettings(): AppSettings =
    runCatching { withTimeoutOrNull(2_000) { settings.settings.first() } }.getOrNull() ?: AppSettings()

internal data class FuelData(val stations: List<FuelStation>, val fuelType: FuelType)

/** Nearby stations for one fuel type. Prices always carry their PriceKind label and update time. */
internal class FuelListScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : DataScreen<FuelData>(carContext) {

    private var fuelType: FuelType? = null

    override suspend fun load(): ScreenState<FuelData> {
        val settings = deps.currentSettings()
        val type = fuelType ?: settings.defaultFuelType.also { fuelType = it }
        val center = when (val loc = deps.location.current()) {
            is DataResult.Success -> loc.data
            is DataResult.Error -> return ScreenState.Failed(loc.error)
        }
        val query = FuelQuery(center = center, fuelType = type, sort = settings.fuelSort, preferredBrands = settings.preferredBrands)
        return when (val r = deps.fuel.nearbyStations(query)) {
            is DataResult.Success -> ScreenState.Ready(FuelData(r.data, type))
            is DataResult.Error -> r.cached?.let { ScreenState.Ready(FuelData(it, type), staleError = r.error) } ?: ScreenState.Failed(r.error)
        }
    }

    private fun title(type: FuelType?, stale: AppError?): String {
        val base = type?.let { carContext.getString(R.string.car_fuel_title_type, carContext.getString(it.labelRes())) }
            ?: carContext.getString(R.string.car_fuel_title)
        return if (stale != null) carContext.getString(R.string.car_title_with_stale, base, carContext.getString(R.string.car_stale_suffix)) else base
    }

    private fun actionStrip(): ActionStrip {
        val next = FuelType.entries[((fuelType ?: FuelType.GASOLINE).ordinal + 1) % FuelType.entries.size]
        return ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(carContext.getString(next.labelRes()))
                    .setOnClickListener {
                        fuelType = next
                        reload()
                    }
                    .build(),
            )
            .addAction(
                Action.Builder()
                    .setIcon(carContext.icon(R.drawable.ic_car_refresh))
                    .setOnClickListener(::reload)
                    .build(),
            )
            .build()
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template = ListTemplate.Builder()
        .setTitle(title(fuelType, null))
        .setHeaderAction(Action.BACK)
        .setLoading(true)
        .build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: FuelData, staleError: AppError?): Template {
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_fuel_empty))
        val now = deps.time.nowMillis()
        data.stations.take(carContext.listLimit()).forEach { station ->
            list.addItem(stationRow(station, data.fuelType, now))
        }
        return ListTemplate.Builder()
            .setTitle(title(data.fuelType, staleError))
            .setHeaderAction(Action.BACK)
            .setActionStrip(actionStrip())
            .setSingleList(list.build())
            .build()
    }

    private fun stationRow(station: FuelStation, type: FuelType, now: Long): Row {
        val price = station.priceFor(type)
        val distance = CarFormat.distance(station.distanceMeters)
        val priceText = price?.let { carContext.getString(R.string.car_fuel_price_per_liter, CarFormat.price(it.pricePerLiter)) }
            ?: carContext.getString(R.string.car_fuel_no_price)
        val row = Row.Builder()
            .setTitle(station.brandDisplayName ?: station.name)
            .addText(carContext.getString(R.string.car_join_dot, distance, priceText))
            .setOnClickListener { screenManager.push(FuelDetailScreen(carContext, deps, station, type)) }
        price?.let { row.addText(priceProvenance(it, now)) }
        return row.build()
    }

    private fun priceProvenance(price: FuelPrice, now: Long): String = carContext.getString(
        R.string.car_join_dot,
        carContext.getString(price.kind.labelRes()),
        carContext.getString(R.string.car_updated_at, CarFormat.timestamp(price.updatedAt, now)),
    )
}

/** Station details: all known prices with their kind, address, hours and the Maps hand-off. */
internal class FuelDetailScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
    private val station: FuelStation,
    private val selectedType: FuelType,
) : Screen(carContext) {

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val now = deps.time.nowMillis()
        val rows = buildList {
            // Selected fuel first, then the others.
            station.prices.sortedBy { if (it.fuelType == selectedType) -1 else it.fuelType.ordinal }.forEach { p ->
                add(
                    Row.Builder()
                        .setTitle(
                            carContext.getString(
                                R.string.car_fuel_price_row,
                                carContext.getString(p.fuelType.labelRes()),
                                carContext.getString(R.string.car_fuel_price_per_liter, CarFormat.price(p.pricePerLiter)),
                            ),
                        )
                        .addText(
                            carContext.getString(
                                R.string.car_join_dot,
                                carContext.getString(p.kind.labelRes()),
                                carContext.getString(R.string.car_updated_at, CarFormat.timestamp(p.updatedAt, now)),
                            ),
                        )
                        .addText(carContext.getString(R.string.car_source, p.sourceName))
                        .build(),
                )
            }
            if (station.prices.isEmpty()) {
                add(Row.Builder().setTitle(carContext.getString(R.string.car_fuel_no_price)).build())
            }
            add(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_distance))
                    .addText(listOfNotNull(CarFormat.distance(station.distanceMeters), station.address).joinToString(" • "))
                    .build(),
            )
            station.openingHours?.let {
                add(Row.Builder().setTitle(carContext.getString(R.string.car_opening_hours)).addText(it).build())
            }
        }
        val pane = Pane.Builder()
        rows.take(carContext.paneLimit()).forEach(pane::addRow)
        pane.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_action_navigate))
                .setIcon(carContext.icon(R.drawable.ic_car_navigate))
                .apply { if (carContext.safeApiLevel() >= 4) setFlags(Action.FLAG_PRIMARY) }
                .setOnClickListener {
                    carContext.navigateTo(NavigationTarget(station.brandDisplayName ?: station.name, station.location, station.address))
                }
                .build(),
        )
        return PaneTemplate.Builder(pane.build())
            .setTitle(station.brandDisplayName ?: station.name)
            .setHeaderAction(Action.BACK)
            .build()
    }
}
