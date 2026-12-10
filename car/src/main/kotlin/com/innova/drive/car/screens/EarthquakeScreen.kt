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
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeFeed
import java.time.Duration

/** "Depremler": events of the last 24 h (M ≥ [MIN_MAGNITUDE]) published by AFAD and Kandilli, newest first. */
internal class EarthquakeScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : DataScreen<EarthquakeFeed>(carContext) {

    override suspend fun load(): ScreenState<EarthquakeFeed> {
        // Location is optional (only used locally for distances; never sent to the agencies).
        val near = (deps.location.current() as? DataResult.Success)?.data
        return deps.earthquake.recent(near, window = Duration.ofHours(WINDOW_HOURS), minMagnitude = MIN_MAGNITUDE).toScreenState()
    }

    private fun title(stale: AppError?): String {
        val base = carContext.getString(R.string.car_quake_title)
        return if (stale != null) carContext.getString(R.string.car_title_with_stale, base, carContext.getString(R.string.car_stale_suffix)) else base
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template =
        ListTemplate.Builder().setTitle(title(null)).setHeaderAction(Action.BACK).setLoading(true).build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: EarthquakeFeed, staleError: AppError?): Template {
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_quake_none, CarFormat.decimal(MIN_MAGNITUDE, 1)))
        data.events.sortedByDescending { it.time }.take(carContext.listLimit()).forEach { list.addItem(eventRow(it)) }
        return ListTemplate.Builder()
            .setTitle(title(staleError))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.Builder().setTitle(carContext.getString(R.string.car_action_refresh)).setOnClickListener(::reload).build())
                    .build(),
            )
            .build()
    }

    private fun eventRow(e: Earthquake): Row {
        val line1 = listOfNotNull(
            CarFormat.timestamp(e.time, deps.time.nowMillis()),
            carContext.getString(R.string.car_quake_depth, CarFormat.decimal(e.depthKm, 1)),
            e.distanceKm?.let { carContext.getString(R.string.car_quake_distance, CarFormat.distance(it * 1_000.0)) },
        ).joinToString(" • ")
        return Row.Builder()
            .setTitle(carContext.getString(R.string.car_quake_row_title, CarFormat.decimal(e.magnitude, 1), e.place))
            .addText(line1)
            .build()
    }

    companion object {
        const val WINDOW_HOURS = 24L
        const val MIN_MAGNITUDE = 3.0
    }
}
