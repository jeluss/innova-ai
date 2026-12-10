package com.innova.drive.car.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory

/**
 * Categories shown in the "Yakındaki yerler" grid, most useful on the road first (fuel has its own
 * screen). The host's grid limit may cut the tail.
 */
internal val PLACE_CATEGORY_ORDER = listOf(
    PlaceCategory.PARKING,
    PlaceCategory.REST_AREA,
    PlaceCategory.RESTAURANT,
    PlaceCategory.CAFE,
    PlaceCategory.PHARMACY,
    PlaceCategory.HOSPITAL,
    PlaceCategory.SUPERMARKET,
    PlaceCategory.CAR_REPAIR,
    PlaceCategory.TIRE_SHOP,
    PlaceCategory.EV_CHARGING,
)

internal class PlaceCategoriesScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : Screen(carContext) {

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val items = ItemList.Builder()
        PLACE_CATEGORY_ORDER.take(carContext.gridLimit()).forEach { category ->
            items.addItem(
                GridItem.Builder()
                    .setTitle(carContext.getString(category.labelRes()))
                    .setImage(carContext.icon(category.iconRes()), GridItem.IMAGE_TYPE_ICON)
                    .setOnClickListener { screenManager.push(PlaceListScreen(carContext, deps, category)) }
                    .build(),
            )
        }
        return GridTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_places_title))
            .setHeaderAction(Action.BACK)
            .setSingleList(items.build())
            .build()
    }
}

internal class PlaceListScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
    private val category: PlaceCategory,
) : DataScreen<List<Place>>(carContext) {

    override suspend fun load(): ScreenState<List<Place>> {
        val center = when (val loc = deps.location.current()) {
            is DataResult.Success -> loc.data
            is DataResult.Error -> return ScreenState.Failed(loc.error)
        }
        return deps.places.nearby(center, category).toScreenState()
    }

    private fun title(stale: AppError?): String {
        val base = carContext.getString(category.labelRes())
        return if (stale != null) carContext.getString(R.string.car_title_with_stale, base, carContext.getString(R.string.car_stale_suffix)) else base
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template =
        ListTemplate.Builder().setTitle(title(null)).setHeaderAction(Action.BACK).setLoading(true).build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: List<Place>, staleError: AppError?): Template {
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_places_empty))
        data.take(carContext.listLimit()).forEach { place ->
            val row = Row.Builder()
                .setTitle(place.name)
                .addText(listOfNotNull(CarFormat.distance(place.distanceMeters), openLabel(place)).joinToString(" • "))
                .setOnClickListener { screenManager.push(PlaceDetailScreen(carContext, place)) }
            place.address?.let(row::addText)
            list.addItem(row.build())
        }
        return ListTemplate.Builder()
            .setTitle(title(staleError))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }

    private fun openLabel(place: Place): String? = when (place.isOpenNow) {
        true -> carContext.getString(R.string.car_tpl_place_open)
        false -> carContext.getString(R.string.car_tpl_place_closed)
        null -> null // unknown hours are not guessed
    }
}

internal class PlaceDetailScreen(
    carContext: CarContext,
    private val place: Place,
) : Screen(carContext) {

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val rows = buildList {
            add(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_distance))
                    .addText(listOfNotNull(CarFormat.distance(place.distanceMeters), place.address).joinToString(" • "))
                    .build(),
            )
            place.isOpenNow?.let {
                add(Row.Builder().setTitle(carContext.getString(if (it) R.string.car_tpl_place_open else R.string.car_tpl_place_closed)).build())
            }
            place.openingHours?.let { add(Row.Builder().setTitle(carContext.getString(R.string.car_opening_hours)).addText(it).build()) }
            place.phone?.let { add(Row.Builder().setTitle(carContext.getString(R.string.car_place_phone)).addText(it).build()) }
        }
        val pane = Pane.Builder()
        rows.take(carContext.paneLimit()).forEach(pane::addRow)
        pane.addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_action_navigate))
                .setIcon(carContext.icon(R.drawable.ic_car_navigate))
                .setOnClickListener { carContext.navigateTo(NavigationTarget(place.name, place.location, place.address)) }
                .build(),
        )
        return PaneTemplate.Builder(pane.build())
            .setTitle(place.name)
            .setHeaderAction(Action.BACK)
            .build()
    }
}
