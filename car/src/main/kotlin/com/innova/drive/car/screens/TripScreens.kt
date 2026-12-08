package com.innova.drive.car.screens

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.TripStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class TripData(val trip: TripStats?, val parked: ParkedLocation?)

private suspend fun <T> Flow<T?>.firstOrNullSafe(): T? =
    runCatching { withTimeoutOrNull(2_000) { first() } }.getOrNull()

/** Shared base: loads active trip + last parked location; can save the current position as park location. */
internal abstract class TripDataScreen(
    carContext: CarContext,
    protected val deps: CarScreenDependencies,
) : DataScreen<TripData>(carContext) {

    override suspend fun load(): ScreenState<TripData> =
        ScreenState.Ready(TripData(deps.trip.activeTrip.firstOrNullSafe(), deps.trip.lastParkedLocation.firstOrNullSafe()))

    protected fun saveParkingAction(): Action = Action.Builder()
        .setTitle(carContext.getString(R.string.car_parking_save))
        .setIcon(carContext.icon(R.drawable.ic_car_parking))
        .setOnClickListener(::saveParkedLocation)
        .build()

    protected fun navigateToParkingAction(parked: ParkedLocation): Action = Action.Builder()
        .setTitle(carContext.getString(R.string.car_parking_navigate))
        .setIcon(carContext.icon(R.drawable.ic_car_navigate))
        .setOnClickListener {
            carContext.navigateTo(NavigationTarget(carContext.getString(R.string.car_parking_target), parked.location, parked.note))
        }
        .build()

    protected fun parkingRow(parked: ParkedLocation?): Row {
        if (parked == null) return Row.Builder().setTitle(carContext.getString(R.string.car_parking_none)).build()
        val row = Row.Builder()
            .setTitle(carContext.getString(R.string.car_parking_title))
            .addText(carContext.getString(R.string.car_parking_saved_at, CarFormat.timestamp(parked.savedAt, deps.time.nowMillis())))
        row.addText(
            parked.note ?: carContext.getString(
                R.string.car_parking_coords,
                CarFormat.coordinate(parked.location.latitude),
                CarFormat.coordinate(parked.location.longitude),
            ),
        )
        return row.build()
    }

    private fun saveParkedLocation() {
        lifecycleScope.launch {
            when (val loc = deps.location.current()) {
                is DataResult.Success -> {
                    runCatching { deps.trip.saveParkedLocation(loc.data) }
                        .onSuccess {
                            CarToast.makeText(carContext, R.string.car_parking_saved_toast, CarToast.LENGTH_SHORT).show()
                            reload()
                        }
                        .onFailure {
                            CarToast.makeText(carContext, AppError.Unknown(it.message).message(carContext), CarToast.LENGTH_LONG).show()
                        }
                }
                is DataResult.Error -> CarToast.makeText(carContext, loc.error.message(carContext), CarToast.LENGTH_LONG).show()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template =
        PaneTemplate.Builder(Pane.Builder().setLoading(true).build()).setTitle(title()).setHeaderAction(Action.BACK).build()

    protected abstract fun title(): String
}

/** Live trip summary from TripRepository plus the park location. */
internal class TripScreen(carContext: CarContext, deps: CarScreenDependencies) : TripDataScreen(carContext, deps) {

    override fun title(): String = carContext.getString(R.string.car_trip_title)

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: TripData, staleError: AppError?): Template {
        val rows = buildList {
            val trip = data.trip
            if (trip == null) {
                add(Row.Builder().setTitle(carContext.getString(R.string.car_trip_none)).addText(carContext.getString(R.string.car_trip_none_detail)).build())
            } else {
                add(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.car_trip_distance, CarFormat.distance(trip.distanceMeters)))
                        .addText(carContext.getString(R.string.car_trip_duration, CarFormat.duration(carContext, trip.totalDuration)))
                        .addText(carContext.getString(R.string.car_trip_moving, CarFormat.duration(carContext, trip.movingDuration)))
                        .build(),
                )
                val speeds = Row.Builder().setTitle(
                    carContext.getString(R.string.car_trip_speeds, CarFormat.integer(trip.averageSpeedKmh), CarFormat.integer(trip.maxSpeedKmh)),
                )
                trip.estimatedFuelCostTry?.let { speeds.addText(carContext.getString(R.string.car_trip_cost, CarFormat.price(it))) }
                add(speeds.build())
            }
            add(parkingRow(data.parked))
        }
        val pane = Pane.Builder()
        rows.take(carContext.paneLimit()).forEach(pane::addRow)
        pane.addAction(saveParkingAction())
        data.parked?.let { pane.addAction(navigateToParkingAction(it)) }
        return PaneTemplate.Builder(pane.build()).setTitle(title()).setHeaderAction(Action.BACK).build()
    }
}

/** "Park konumu" tile: show / save / navigate to the last parked location. */
internal class ParkingScreen(carContext: CarContext, deps: CarScreenDependencies) : TripDataScreen(carContext, deps) {

    override fun title(): String = carContext.getString(R.string.car_parking_title)

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: TripData, staleError: AppError?): Template {
        val pane = Pane.Builder().addRow(parkingRow(data.parked))
        pane.addAction(saveParkingAction())
        data.parked?.let { pane.addAction(navigateToParkingAction(it)) }
        return PaneTemplate.Builder(pane.build()).setTitle(title()).setHeaderAction(Action.BACK).build()
    }
}
