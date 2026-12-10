package com.innova.drive.car.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R

/** One home tile; [open] creates the screen it pushes. */
internal data class HomeTile(@StringRes val title: Int, @DrawableRes val icon: Int, val open: () -> Screen)

/**
 * Splits [tiles] for a grid that shows at most [limit] items: everything fits → (all, none); otherwise the first
 * `limit - 1` tiles plus room for a "Diğer" tile that opens the rest. A limit below 2 is treated as 2.
 */
internal fun <T> pageTiles(tiles: List<T>, limit: Int): Pair<List<T>, List<T>> {
    val max = limit.coerceAtLeast(2)
    if (tiles.size <= max) return tiles to emptyList()
    return tiles.take(max - 1) to tiles.drop(max - 1)
}

/** Feature tiles in priority order (most useful on the road first). */
internal fun homeTiles(carContext: CarContext, deps: CarScreenDependencies): List<HomeTile> = listOf(
    HomeTile(R.string.car_tile_fuel, R.drawable.ic_car_fuel) { FuelListScreen(carContext, deps) },
    HomeTile(R.string.car_tpl_tile_places, R.drawable.ic_car_place) { PlaceCategoriesScreen(carContext, deps) },
    HomeTile(R.string.car_tile_pharmacy, R.drawable.ic_place_pharmacy) { PharmacyListScreen(carContext, deps) },
    HomeTile(R.string.car_tpl_tile_weather, R.drawable.ic_car_weather) { WeatherScreen(carContext, deps) },
    HomeTile(R.string.car_tile_traffic, R.drawable.ic_car_traffic) { TrafficScreen(carContext, deps) },
    HomeTile(R.string.car_tile_toll, R.drawable.ic_car_toll) { TollScreen(carContext, deps) },
    HomeTile(R.string.car_tile_speed_limit, R.drawable.ic_car_speed_limit) { SpeedLimitScreen(carContext, deps) },
    HomeTile(R.string.car_tile_earthquake, R.drawable.ic_car_earthquake) { EarthquakeScreen(carContext, deps) },
    HomeTile(R.string.car_tile_trip, R.drawable.ic_car_trip) { TripScreen(carContext, deps) },
    HomeTile(R.string.car_tile_parking, R.drawable.ic_car_parking) { ParkingScreen(carContext, deps) },
)

/**
 * Home grid. The number of grid items is the host's (`ConstraintManager.CONTENT_LIMIT_TYPE_GRID`, Car API ≥ 2;
 * 6 on older hosts); tiles that do not fit move behind a "Diğer" tile instead of being dropped.
 */
internal class HomeScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
    /** True when shown on top of the surface screen (then BACK, else the app icon). */
    private val pushedFromSurface: Boolean = false,
) : Screen(carContext) {

    override fun onGetTemplate(): Template = tileGrid(
        title = carContext.getString(R.string.car_home_title),
        headerAction = if (pushedFromSurface) Action.BACK else Action.APP_ICON,
        tiles = homeTiles(carContext, deps),
    )
}

/** "Diğer": the tiles that did not fit on the previous grid (paged again if needed). */
internal class MoreTilesScreen(
    carContext: CarContext,
    private val tiles: List<HomeTile>,
) : Screen(carContext) {
    override fun onGetTemplate(): Template =
        tileGrid(carContext.getString(R.string.car_more_title), Action.BACK, tiles)
}

@Suppress("DEPRECATION") // setTitle/setHeaderAction work on every host API level, Header needs newer hosts
private fun Screen.tileGrid(title: String, headerAction: Action, tiles: List<HomeTile>): Template {
    val (shown, rest) = pageTiles(tiles, carContext.gridLimit())
    val items = ItemList.Builder()
    shown.forEach { tile ->
        items.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(tile.title))
                .setImage(carContext.icon(tile.icon), GridItem.IMAGE_TYPE_ICON)
                .setOnClickListener { screenManager.push(tile.open()) }
                .build(),
        )
    }
    if (rest.isNotEmpty()) {
        items.addItem(
            GridItem.Builder()
                .setTitle(carContext.getString(R.string.car_tile_more))
                .setImage(carContext.icon(R.drawable.ic_car_more), GridItem.IMAGE_TYPE_ICON)
                .setOnClickListener { screenManager.push(MoreTilesScreen(carContext, rest)) }
                .build(),
        )
    }
    return GridTemplate.Builder()
        .setTitle(title)
        .setHeaderAction(headerAction)
        .setSingleList(items.build())
        .build()
}
