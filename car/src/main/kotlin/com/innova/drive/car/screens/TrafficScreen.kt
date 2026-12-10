package com.innova.drive.car.screens

import androidx.annotation.StringRes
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
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.TrafficSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the car traffic screen shows. Works with zero keys: Ev/İş routes are handed to Google Maps (which shows
 * live traffic and the ETA). [detail] is the optional TomTom summary, present only when the user configured a key.
 */
internal data class TrafficCarData(
    val favorites: List<FavoriteLocation>,
    val detail: TrafficDetail?,
)

internal sealed interface TrafficDetail {
    data class Ready(val summary: TrafficSummary, val provenance: DataProvenance?, val stale: Boolean) : TrafficDetail
    data object InvalidKey : TrafficDetail
    data class Failed(val error: AppError) : TrafficDetail
}

/** Pure mapping of the optional TomTom result. No key → null: the screen never asks for a key. */
internal fun DataResult<TrafficSummary>.toTrafficDetail(): TrafficDetail? = when (this) {
    is DataResult.Success -> TrafficDetail.Ready(data, provenance, stale = false)
    is DataResult.Error -> when {
        error is AppError.MissingApiKey -> null
        cached != null -> TrafficDetail.Ready(cached!!, cachedProvenance, stale = true)
        error is AppError.InvalidApiKey -> TrafficDetail.InvalidKey
        else -> TrafficDetail.Failed(error)
    }
}

/**
 * Car template "Trafik": "Eve git" / "İşe git" (Google Maps navigation via `CarContext.startCarApp`
 * with `ACTION_NAVIGATE` + `geo:` URI — the only map intent the Car App Library allows), plus the optional
 * TomTom flow/incident summary. Never shows a "key required" error.
 */
internal class TrafficScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : DataScreen<TrafficCarData>(carContext) {

    override suspend fun load(): ScreenState<TrafficCarData> {
        val favorites = withTimeoutOrNull(FAVORITES_TIMEOUT_MS) { deps.favorites.favorites.first() }.orEmpty()
        // Location is only needed for the optional TomTom detail; Ev/İş routing works without it.
        val detail = when (val loc = deps.location.current()) {
            is DataResult.Success -> deps.traffic.summary(loc.data).toTrafficDetail()
            is DataResult.Error -> null
        }
        return ScreenState.Ready(TrafficCarData(favorites, detail))
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template = ListTemplate.Builder()
        .setTitle(carContext.getString(R.string.car_traffic_title))
        .setHeaderAction(Action.BACK)
        .setLoading(true)
        .build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: TrafficCarData, staleError: AppError?): Template {
        val rows = buildList {
            data.detail?.let { add(detailRow(it)) }
            val home = data.favorites.firstOrNull { it.kind == FavoriteKind.HOME }
            val work = data.favorites.firstOrNull { it.kind == FavoriteKind.WORK }
            if (home == null && work == null) {
                add(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.car_traffic_no_places))
                        .addText(carContext.getString(R.string.car_traffic_no_places_hint))
                        .build(),
                )
            }
            home?.let { add(routeRow(it, R.string.car_traffic_home, R.string.car_traffic_home_target)) }
            work?.let { add(routeRow(it, R.string.car_traffic_work, R.string.car_traffic_work_target)) }
            add(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_traffic_maps_info))
                    .addText(carContext.getString(R.string.car_traffic_maps_info_text))
                    .build(),
            )
        }
        val list = ItemList.Builder()
        rows.take(carContext.listLimit()).forEach(list::addItem)
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_traffic_title))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.Builder().setTitle(carContext.getString(R.string.car_action_refresh)).setOnClickListener(::reload).build())
                    .build(),
            )
            .build()
    }

    private fun routeRow(place: FavoriteLocation, @StringRes title: Int, @StringRes targetName: Int): Row = Row.Builder()
        .setTitle(carContext.getString(title))
        .addText(place.address ?: carContext.getString(R.string.car_traffic_route_hint))
        .setImage(carContext.icon(com.innova.drive.car.R.drawable.ic_car_navigate))
        .setOnClickListener {
            carContext.navigateTo(NavigationTarget(carContext.getString(targetName), place.location, place.address))
        }
        .build()

    private fun detailRow(detail: TrafficDetail): Row = when (detail) {
        is TrafficDetail.Ready -> {
            val flow = detail.summary.flow
            val row = Row.Builder().setTitle(
                carContext.getString(R.string.car_traffic_flow, carContext.getString((flow?.congestion ?: CongestionLevel.UNKNOWN).labelRes())),
            )
            val speed = flow?.let { carContext.getString(R.string.car_traffic_flow_speed, it.currentSpeedKmh, it.freeFlowSpeedKmh) }
                ?: carContext.getString(R.string.car_traffic_no_flow)
            val n = detail.summary.incidents.size
            val incidents = if (n == 0) carContext.getString(R.string.car_traffic_no_incidents) else carContext.getString(R.string.car_traffic_incidents, n)
            row.addText(carContext.getString(R.string.car_join_dot, speed, incidents))
            detail.provenance?.let {
                val time = CarFormat.timestamp(it.fetchedAt, deps.time.nowMillis())
                val updated = carContext.getString(R.string.car_updated_at, time)
                row.addText(
                    if (detail.stale) carContext.getString(R.string.car_title_with_stale, updated, carContext.getString(R.string.car_stale_suffix)) else updated,
                )
            }
            row.build()
        }
        TrafficDetail.InvalidKey -> Row.Builder().setTitle(carContext.getString(R.string.car_traffic_invalid_key)).build()
        is TrafficDetail.Failed -> Row.Builder()
            .setTitle(carContext.getString(R.string.car_traffic_detail_failed))
            .addText(detail.error.message(carContext))
            .build()
    }

    private companion object {
        const val FAVORITES_TIMEOUT_MS = 2_000L
    }
}

@StringRes
internal fun CongestionLevel.labelRes(): Int = when (this) {
    CongestionLevel.FREE -> R.string.car_congestion_FREE
    CongestionLevel.LIGHT -> R.string.car_congestion_LIGHT
    CongestionLevel.MODERATE -> R.string.car_congestion_MODERATE
    CongestionLevel.HEAVY -> R.string.car_congestion_HEAVY
    CongestionLevel.STANDSTILL -> R.string.car_congestion_STANDSTILL
    CongestionLevel.UNKNOWN -> R.string.car_congestion_UNKNOWN
}
