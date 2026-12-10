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
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyDutyStatus
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What the pharmacy screen shows: the official on-duty list when the province has one (İzmir, Ankara), otherwise
 * OSM pharmacies whose duty status is unknown. An OSM pharmacy is never labelled as on duty (no badge at all).
 */
internal data class PharmacyCarData(
    val pharmacies: List<Pharmacy>,
    /** Non-null when [pharmacies] is an official on-duty list. */
    val onDuty: OnDutyPharmacies?,
)

/**
 * "Nöbetçi eczane": on-duty list (or plain nearby pharmacies) sorted by distance; a row opens the detail with "Ara"
 * (`ACTION_DIAL tel:`) and "Google Maps ile rota" (`ACTION_NAVIGATE geo:`).
 */
internal class PharmacyListScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
) : DataScreen<PharmacyCarData>(carContext) {

    override suspend fun load(): ScreenState<PharmacyCarData> {
        val here = when (val loc = deps.location.current()) {
            is DataResult.Success -> loc.data
            is DataResult.Error -> return ScreenState.Failed(loc.error)
        }
        when (val duty = deps.pharmacy.onDutyNear(here)) {
            is DataResult.Success -> if (duty.data.pharmacies.isNotEmpty()) {
                return ScreenState.Ready(PharmacyCarData(duty.data.pharmacies, duty.data))
            }
            is DataResult.Error -> duty.cached?.takeIf { it.pharmacies.isNotEmpty() }?.let {
                return ScreenState.Ready(PharmacyCarData(it.pharmacies, it), staleError = duty.error)
            }
        }
        // No official list for this province (Unsupported) or it is empty/unreachable: plain OSM pharmacies.
        return when (val osm = deps.pharmacy.nearbyDutyUnknown(here)) {
            is DataResult.Success -> ScreenState.Ready(PharmacyCarData(osm.data, null))
            is DataResult.Error -> osm.cached?.let { ScreenState.Ready(PharmacyCarData(it, null), staleError = osm.error) }
                ?: ScreenState.Failed(osm.error)
        }
    }

    private fun title(data: PharmacyCarData?, stale: AppError?): String {
        val base = carContext.getString(
            if (data == null || data.onDuty != null) R.string.car_pharmacy_title_on_duty else R.string.car_pharmacy_title_unknown,
        )
        return if (stale != null) carContext.getString(R.string.car_title_with_stale, base, carContext.getString(R.string.car_stale_suffix)) else base
    }

    @Suppress("DEPRECATION")
    override fun loadingTemplate(): Template =
        ListTemplate.Builder().setTitle(title(null, null)).setHeaderAction(Action.BACK).setLoading(true).build()

    @Suppress("DEPRECATION")
    override fun readyTemplate(data: PharmacyCarData, staleError: AppError?): Template {
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_pharmacy_empty))
        data.pharmacies.take(carContext.listLimit()).forEach { p ->
            val row = Row.Builder()
                .setTitle(p.name)
                .setOnClickListener { screenManager.push(PharmacyDetailScreen(carContext, p)) }
            carContext.pharmacyStatusLine(p).takeIf { it.isNotEmpty() }?.let(row::addText)
            listOfNotNull(p.note, p.district, p.address).firstOrNull { it.isNotBlank() }?.let(row::addText)
            list.addItem(row.build())
        }
        return ListTemplate.Builder()
            .setTitle(title(data, staleError))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.Builder().setTitle(carContext.getString(R.string.car_action_refresh)).setOnClickListener(::reload).build())
                    .build(),
            )
            .build()
    }
}

/** "Nöbetçi • 850 m" for an on-duty pharmacy; just "1,2 km" when the duty status is unknown (no badge). */
internal fun CarContext.pharmacyStatusLine(p: Pharmacy, today: LocalDate = LocalDate.now(ZoneId.systemDefault())): String {
    val status = when (p.dutyStatus) {
        PharmacyDutyStatus.ON_DUTY -> {
            val duty = p.duty
            when {
                duty == null -> getString(R.string.car_pharmacy_on_duty)
                duty.startsAt != null && duty.date == today ->
                    getString(R.string.car_pharmacy_on_duty_from, duty.startsAt!!.format(HOUR))
                duty.date != today -> getString(R.string.car_pharmacy_on_duty_date, duty.date.format(DAY))
                else -> getString(R.string.car_pharmacy_on_duty)
            }
        }
        PharmacyDutyStatus.UNKNOWN -> null
    }
    val distance = p.distanceMeters?.let(CarFormat::distance)
    return listOfNotNull(status, distance).joinToString(" • ")
}

private val TR = Locale.forLanguageTag("tr-TR")
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", TR)
private val DAY = DateTimeFormatter.ofPattern("dd.MM", TR)

internal class PharmacyDetailScreen(
    carContext: CarContext,
    private val pharmacy: Pharmacy,
) : Screen(carContext) {

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val p = pharmacy
        val rows = buildList {
            if (p.dutyStatus == PharmacyDutyStatus.ON_DUTY) {
                add(Row.Builder().setTitle(carContext.getString(R.string.car_pharmacy_status)).addText(carContext.pharmacyStatusLine(p)).build())
            } else {
                p.distanceMeters?.let { add(Row.Builder().setTitle(carContext.getString(R.string.car_distance)).addText(CarFormat.distance(it)).build()) }
            }
            p.address?.takeIf { it.isNotBlank() }?.let {
                add(Row.Builder().setTitle(carContext.getString(R.string.car_address)).addText(it).build())
            }
            p.note?.takeIf { it.isNotBlank() }?.let {
                add(Row.Builder().setTitle(carContext.getString(R.string.car_pharmacy_note)).addText(it).build())
            }
            // A pane needs at least one row.
            if (isEmpty()) add(Row.Builder().setTitle(p.name).build())
        }
        val pane = Pane.Builder()
        rows.take(carContext.paneLimit()).forEach(pane::addRow)
        p.phone?.let(::dialableNumber)?.let { number ->
            pane.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_action_call))
                    .setIcon(carContext.icon(R.drawable.ic_car_call))
                    .apply { if (carContext.safeApiLevel() >= 4) setFlags(Action.FLAG_PRIMARY) }
                    .setOnClickListener { carContext.dial(number) }
                    .build(),
            )
        }
        p.location?.let { loc ->
            pane.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_action_navigate))
                    .setIcon(carContext.icon(R.drawable.ic_car_navigate))
                    .setOnClickListener { carContext.navigateTo(NavigationTarget(p.name, loc, p.address)) }
                    .build(),
            )
        }
        return PaneTemplate.Builder(pane.build())
            .setTitle(p.name)
            .setHeaderAction(Action.BACK)
            .build()
    }
}
