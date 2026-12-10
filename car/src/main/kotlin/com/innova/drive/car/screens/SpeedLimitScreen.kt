package com.innova.drive.car.screens

import android.content.Context
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.R
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Texts of the speed-limit pane. The row *titles* never change, only these texts, so every update is a template
 * refresh for the host (PaneTemplate: same title, same number of rows, same row titles) and does not use up the
 * five-template task quota. Speed cameras in the reading are deliberately ignored (KTY md. 101).
 * Anything that is not a usable limit (waiting, no road, ambiguous match, error) is shown as "—".
 */
internal data class SpeedLimitView(
    val limit: String,
    val road: String,
)

internal fun Context.speedLimitView(result: DataResult<SpeedLimitReading>?): SpeedLimitView {
    val none = getString(R.string.car_speed_none)
    // A failed lookup is never filled with an older value for another road.
    val reading = (result as? DataResult.Success)?.data ?: return SpeedLimitView(none, none)
    val road = reading.road
        ?.let { r -> listOfNotNull(r.name?.takeIf { it.isNotBlank() }, r.ref?.takeIf { it.isNotBlank() }).joinToString(" • ") }
        ?.takeIf { it.isNotEmpty() && reading.status != SpeedLimitStatus.AMBIGUOUS }
        ?: none
    val limit = reading.limit?.takeIf { reading.status == SpeedLimitStatus.OK }
        ?.let { getString(R.string.car_speed_value, it.kmh) }
        ?: none
    return SpeedLimitView(limit, road)
}

/**
 * "Hız sınırı": the OSM limit of the matched road, refreshed while the screen is visible (the repository throttles
 * lookups; the screen sends at most one template every [MIN_REFRESH_MS] and only when the text changed).
 * When the setting is off, a short message says so.
 */
internal class SpeedLimitScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : Screen(carContext) {

    private var view: SpeedLimitView = carContext.speedLimitView(null)
    private var disabled = false
    private var job: Job? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = start()
            override fun onStop(owner: LifecycleOwner) {
                job?.cancel()
                job = null
            }
        })
    }

    private fun start() {
        job?.cancel()
        job = lifecycleScope.launch {
            val enabled = withTimeoutOrNull(SETTINGS_TIMEOUT_MS) { deps.settings.settings.first().speedLimitEnabled } ?: true
            if (!enabled) {
                disabled = true
                invalidate()
                return@launch
            }
            deps.speedLimit.observeCurrentLocation()
                .map { carContext.speedLimitView(it) }
                .catch { emit(carContext.speedLimitView(DataResult.Error(com.innova.drive.core.model.AppError.Unknown(it.message)))) }
                .distinctUntilChanged()
                .conflate()
                .collect { v ->
                    if (v != view) {
                        view = v
                        invalidate()
                        delay(MIN_REFRESH_MS)
                    }
                }
        }
    }

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        if (disabled) {
            return MessageTemplate.Builder(carContext.getString(R.string.car_speed_disabled))
                .setTitle(carContext.getString(R.string.car_speed_title))
                .setHeaderAction(Action.BACK)
                .build()
        }
        val rows = listOf(
            Row.Builder().setTitle(carContext.getString(R.string.car_speed_row_limit)).addText(view.limit).build(),
            Row.Builder().setTitle(carContext.getString(R.string.car_speed_row_road)).addText(view.road).build(),
        )
        val pane = Pane.Builder()
        rows.take(carContext.paneLimit()).forEach(pane::addRow)
        return PaneTemplate.Builder(pane.build())
            .setTitle(carContext.getString(R.string.car_speed_title))
            .setHeaderAction(Action.BACK)
            .build()
    }

    companion object {
        const val MIN_REFRESH_MS = 2_000L
        private const val SETTINGS_TIMEOUT_MS = 2_000L
    }
}
