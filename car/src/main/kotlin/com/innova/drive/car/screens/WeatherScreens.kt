package com.innova.drive.car.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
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
import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.WeatherReport

/** Current weather, estimated road risk (always labelled "tahmini") and a short hourly outlook. */
internal class WeatherScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : DataScreen<WeatherReport>(carContext) {

    override suspend fun load(): ScreenState<WeatherReport> {
        val center = when (val loc = deps.location.current()) {
            is DataResult.Success -> loc.data
            is DataResult.Error -> return ScreenState.Failed(loc.error)
        }
        return deps.weather.weather(center).toScreenState()
    }

    private fun title(report: WeatherReport?, stale: AppError?): String {
        val base = carContext.getString(R.string.car_weather_title)
        val withPlace = report?.placeName?.let { carContext.getString(R.string.car_join_dot, base, it) } ?: base
        return if (stale != null) carContext.getString(R.string.car_title_with_stale, withPlace, carContext.getString(R.string.car_stale_suffix)) else withPlace
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template =
        PaneTemplate.Builder(Pane.Builder().setLoading(true).build()).setTitle(title(null, null)).setHeaderAction(Action.BACK).build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: WeatherReport, staleError: AppError?): Template {
        val c = data.current
        val temp = carContext.getString(R.string.car_temperature, CarFormat.integer(c.temperatureC))
        val now = Row.Builder().setTitle(carContext.getString(R.string.car_weather_now, temp, carContext.getString(c.condition.labelRes())))
        val feels = c.apparentTemperatureC?.let { carContext.getString(R.string.car_temperature, CarFormat.integer(it)) }
        when {
            feels != null && c.windSpeedKmh != null ->
                now.addText(carContext.getString(R.string.car_weather_feels_wind, feels, CarFormat.integer(c.windSpeedKmh!!)))
            feels != null -> now.addText(carContext.getString(R.string.car_weather_feels, feels))
        }
        val risk = Row.Builder()
            .setTitle(carContext.getString(R.string.car_weather_risk_title))
            .addText(
                carContext.getString(
                    R.string.car_weather_risk_text,
                    carContext.getString(data.risk.icing.labelRes()),
                    carContext.getString(data.risk.fog.labelRes()),
                ),
            )
            .addText(
                carContext.getString(
                    R.string.car_weather_risk_text2,
                    carContext.getString(data.risk.wind.labelRes()),
                    carContext.getString(data.risk.heavyPrecipitation.labelRes()),
                ),
            )
            .build()

        val upcoming = upcomingHours(data.hourly)
        val rows = listOf(now.build(), risk) + upcoming.map(::hourRow)
        val pane = Pane.Builder()
        rows.take(carContext.paneLimit()).forEach(pane::addRow)
        if (upcoming.isNotEmpty()) {
            pane.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_tpl_weather_hourly))
                    .setOnClickListener { screenManager.push(HourlyForecastScreen(carContext, upcoming)) }
                    .build(),
            )
        }
        pane.addAction(
            Action.Builder().setTitle(carContext.getString(R.string.car_action_refresh)).setOnClickListener(::reload).build(),
        )
        return PaneTemplate.Builder(pane.build())
            .setTitle(title(data, staleError))
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun upcomingHours(hourly: List<HourlyForecast>): List<HourlyForecast> {
        val nowMs = deps.time.nowMillis()
        // Keep the current hour (started < 1 h ago) and later ones.
        return hourly.filter { it.time.toEpochMilli() > nowMs - HOUR_MS }.sortedBy { it.time }.take(MAX_HOURS)
    }

    private fun hourRow(h: HourlyForecast): Row = carContext.hourRow(h)

    companion object {
        private const val HOUR_MS = 3_600_000L
        const val MAX_HOURS = 12
    }
}

internal fun CarContext.hourRow(h: HourlyForecast): Row {
    val row = Row.Builder().setTitle(
        getString(
            R.string.car_weather_hour_row,
            CarFormat.hour(h.time),
            getString(R.string.car_temperature, CarFormat.integer(h.temperatureC)),
        ),
    )
    val condition = getString(h.condition.labelRes())
    val text = h.precipitationProbabilityPercent?.let { getString(R.string.car_join_dot, condition, getString(R.string.car_weather_precip_prob, it)) }
        ?: condition
    return row.addText(text).build()
}

internal class HourlyForecastScreen(
    carContext: CarContext,
    private val hours: List<HourlyForecast>,
) : Screen(carContext) {
    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        hours.take(carContext.listLimit()).forEach { list.addItem(carContext.hourRow(it)) }
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_weather_hourly_title))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
