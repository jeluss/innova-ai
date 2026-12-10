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
import com.innova.drive.core.model.EarthquakeSource
import java.time.Duration

/**
 * "Depremler": events of the last 24 h (M ≥ [MIN_MAGNITUDE]) from AFAD and Kandilli, newest first. The first row is
 * always the disclaimer "Erken uyarı değildir · deprem sonrası bilgi" with the attribution — these are events that
 * already happened and were published by the agencies.
 */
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
        val list = ItemList.Builder()
        list.addItem(disclaimerRow(data))
        val events = data.events.sortedByDescending { it.time }
        if (events.isEmpty()) {
            list.addItem(Row.Builder().setTitle(carContext.getString(R.string.car_quake_none, CarFormat.decimal(MIN_MAGNITUDE, 1))).build())
        }
        events.take((carContext.listLimit() - 1).coerceAtLeast(1)).forEach { list.addItem(eventRow(it)) }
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

    private fun disclaimerRow(feed: EarthquakeFeed): Row {
        val row = Row.Builder()
            .setTitle(carContext.getString(R.string.car_quake_disclaimer))
            .addText(carContext.getString(R.string.car_quake_attribution))
        if (feed.failedSources.isNotEmpty()) {
            row.addText(feed.failedSources.keys.joinToString(" · ") { carContext.getString(R.string.car_quake_failed_source, sourceName(it)) })
        }
        return row.build()
    }

    private fun eventRow(e: Earthquake): Row {
        val line1 = listOfNotNull(
            CarFormat.timestamp(e.time, deps.time.nowMillis()),
            carContext.getString(R.string.car_quake_depth, CarFormat.decimal(e.depthKm, 1)),
            e.distanceKm?.let { carContext.getString(R.string.car_quake_distance, CarFormat.distance(it * 1_000.0)) },
        ).joinToString(" • ")
        // Agency of the headline values, plus the other agency's own magnitude when both published the event.
        val others = e.reports.filter { it.source != e.primary }.distinctBy { it.source }
            .map { carContext.getString(R.string.car_quake_other_magnitude, sourceName(it.source), CarFormat.decimal(it.magnitude, 1)) }
        val line2 = (listOf(sourceName(e.primary)) + others).joinToString(" • ")
        return Row.Builder()
            .setTitle(carContext.getString(R.string.car_quake_row_title, CarFormat.decimal(e.magnitude, 1), e.place))
            .addText(line1)
            .addText(line2)
            .build()
    }

    private fun sourceName(source: EarthquakeSource): String = carContext.getString(
        when (source) {
            EarthquakeSource.AFAD -> R.string.car_quake_source_afad
            EarthquakeSource.KANDILLI -> R.string.car_quake_source_kandilli
        },
    )

    companion object {
        const val WINDOW_HOURS = 24L
        const val MIN_MAGNITUDE = 3.0
    }
}
