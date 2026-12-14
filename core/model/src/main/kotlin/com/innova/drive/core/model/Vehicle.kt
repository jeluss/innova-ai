package com.innova.drive.core.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow

/** A car the user drives ("Araçlarım"). Everything is entered by the user; nothing is read from the car (no OBD2). */
data class Vehicle(
    val id: String,
    /** Display name, e.g. "Elantra". */
    val name: String,
    val year: Int? = null,
    /** Engine / trim note, e.g. "1.6 MPI". */
    val engine: String? = null,
    val fuelType: FuelType = FuelType.GASOLINE,
    /** Odometer as last entered by the user (km). Remaining-km estimates need it. */
    val odometerKm: Int? = null,
    /** Average consumption (L/100 km), for the fuel cost calculator. */
    val consumptionLPer100Km: Double? = null,
)

/** Kinds of maintenance with sensible default intervals (the user can change them). */
enum class MaintenanceKind(val defaultIntervalKm: Int?, val defaultIntervalMonths: Int?) {
    OIL_CHANGE(10_000, 12),
    PERIODIC_SERVICE(15_000, 12),
    INSPECTION(null, 24),
    INSURANCE(null, 12),
    TIRES(null, 6),
    OTHER(null, null),
}

/**
 * One maintenance task of a vehicle and when it was last done. The next due point is
 * `lastKm + intervalKm` and/or `lastDate + intervalMonths`, or an explicit [dueDate] (e.g. a printed inspection date).
 */
data class MaintenanceItem(
    val id: String,
    val vehicleId: String,
    val kind: MaintenanceKind,
    /** Shown instead of the kind's name when set (required for [MaintenanceKind.OTHER]). */
    val title: String? = null,
    val lastDate: LocalDate? = null,
    val lastKm: Int? = null,
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    val dueDate: LocalDate? = null,
)

/** What is left until a [MaintenanceItem] is due; negative = overdue. Null parts are unknown, never guessed. */
data class MaintenanceStatus(val remainingKm: Int?, val remainingDays: Long?) {
    val overdue: Boolean get() = (remainingKm != null && remainingKm < 0) || (remainingDays != null && remainingDays < 0)
    val known: Boolean get() = remainingKm != null || remainingDays != null
}

/** Pure: remaining km (needs the vehicle's odometer) and days until [item] is due, as of [today]. */
fun maintenanceStatus(item: MaintenanceItem, vehicle: Vehicle?, today: LocalDate): MaintenanceStatus {
    val dueKm = if (item.lastKm != null && item.intervalKm != null) item.lastKm + item.intervalKm else null
    val remainingKm = if (dueKm != null && vehicle?.odometerKm != null) dueKm - vehicle.odometerKm else null
    val due = item.dueDate ?: if (item.lastDate != null && item.intervalMonths != null) item.lastDate.plusMonths(item.intervalMonths.toLong()) else null
    val remainingDays = due?.let { ChronoUnit.DAYS.between(today, it) }
    return MaintenanceStatus(remainingKm, remainingDays)
}

/** Vehicles and their maintenance, stored on the phone only. */
interface VehicleRepository {
    val vehicles: Flow<List<Vehicle>>

    /** The vehicle the app uses for defaults (fuel type, consumption); the first vehicle when none is chosen. */
    val activeVehicleId: Flow<String?>

    val maintenance: Flow<List<MaintenanceItem>>

    /** Adds or replaces (same id). The first vehicle becomes active. */
    suspend fun saveVehicle(vehicle: Vehicle)

    /** Removes the vehicle and its maintenance items. */
    suspend fun deleteVehicle(id: String)

    suspend fun setActive(id: String)

    suspend fun saveMaintenance(item: MaintenanceItem)

    suspend fun deleteMaintenance(id: String)

    /** Marks [itemId] as done on [date] at [km] (km also updates the vehicle's odometer when it is higher). */
    suspend fun markDone(itemId: String, date: LocalDate, km: Int?)
}
