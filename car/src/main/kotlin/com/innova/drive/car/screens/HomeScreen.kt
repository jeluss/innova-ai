package com.innova.drive.car.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R

/** Grid of the template features: Yakıt, Yakındaki yerler, Hava & yol, Trafik, Yolculuk, Park konumu. */
internal class HomeScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
    /** True when shown on top of the surface screen (then BACK, else the app icon). */
    private val pushedFromSurface: Boolean = false,
) : Screen(carContext) {

    private data class Tile(val title: Int, val icon: Int, val open: () -> Screen)

    private val tiles = listOf(
        Tile(R.string.car_tile_fuel, R.drawable.ic_car_fuel) { FuelListScreen(carContext, deps) },
        Tile(R.string.car_tile_places, R.drawable.ic_car_place) { PlaceCategoriesScreen(carContext, deps) },
        Tile(R.string.car_tile_weather, R.drawable.ic_car_weather) { WeatherScreen(carContext, deps) },
        Tile(R.string.car_tile_traffic, R.drawable.ic_car_traffic) { TrafficScreen(carContext, deps) },
        Tile(R.string.car_tile_trip, R.drawable.ic_car_trip) { TripScreen(carContext, deps) },
        Tile(R.string.car_tile_parking, R.drawable.ic_car_parking) { ParkingScreen(carContext, deps) },
    )

    @Suppress("DEPRECATION") // setTitle/setHeaderAction work on every host API level, Header needs newer hosts
    override fun onGetTemplate(): Template {
        val items = ItemList.Builder()
        tiles.take(carContext.gridLimit()).forEach { tile ->
            items.addItem(
                GridItem.Builder()
                    .setTitle(carContext.getString(tile.title))
                    .setImage(carContext.icon(tile.icon), GridItem.IMAGE_TYPE_ICON)
                    .setOnClickListener { screenManager.push(tile.open()) }
                    .build(),
            )
        }
        return GridTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_home_title))
            .setHeaderAction(if (pushedFromSurface) Action.BACK else Action.APP_ICON)
            .setSingleList(items.build())
            .build()
    }
}
