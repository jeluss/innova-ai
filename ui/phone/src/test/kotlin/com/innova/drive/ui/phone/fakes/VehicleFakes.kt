package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MaintenanceItem
import com.innova.drive.core.model.MaintenanceKind
import com.innova.drive.core.model.Vehicle
import com.innova.drive.core.model.VehicleRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** TEST-ONLY sample vehicles ("Örnek"/"Test" names). */
object VehicleTestData {
    val today: LocalDate = LocalDate.of(2026, 1, 20)
    val sedan = Vehicle("v1", "Örnek Sedan", 2022, "1.6 MPI", FuelType.GASOLINE, 48_000, 6.8)
    val hatch = Vehicle("v2", "Test Hatchback", 2019, "1.5 dCi", FuelType.DIESEL, 91_500, 4.9)
    val items = listOf(
        MaintenanceItem("m1", "v1", MaintenanceKind.OIL_CHANGE, null, today.minusMonths(5), 43_000, 10_000, 12, null),
        MaintenanceItem("m2", "v1", MaintenanceKind.PERIODIC_SERVICE, null, today.minusMonths(11), 33_500, 15_000, 12, null),
        MaintenanceItem("m3", "v1", MaintenanceKind.INSPECTION, null, null, null, null, 24, today.plusDays(122)),
    )
}

class FakeVehicleRepository(
    vehicles: List<Vehicle> = listOf(VehicleTestData.sedan, VehicleTestData.hatch),
    active: String? = "v1",
    items: List<MaintenanceItem> = VehicleTestData.items,
) : VehicleRepository {
    private val v = MutableStateFlow(vehicles)
    private val a = MutableStateFlow(active)
    private val m = MutableStateFlow(items)
    override val vehicles: StateFlow<List<Vehicle>> = v
    override val activeVehicleId: StateFlow<String?> = a
    override val maintenance: StateFlow<List<MaintenanceItem>> = m
    var failNext = false

    private fun check() { if (failNext) { failNext = false; throw java.io.IOException("test") } }

    override suspend fun saveVehicle(vehicle: Vehicle) {
        check()
        v.update { list -> if (list.any { it.id == vehicle.id }) list.map { if (it.id == vehicle.id) vehicle else it } else list + vehicle }
        if (a.value == null) a.value = vehicle.id
    }
    override suspend fun deleteVehicle(id: String) {
        check()
        v.update { l -> l.filterNot { it.id == id } }
        m.update { l -> l.filterNot { it.vehicleId == id } }
        if (a.value == id) a.value = v.value.firstOrNull()?.id
    }
    override suspend fun setActive(id: String) { check(); a.value = id }
    override suspend fun saveMaintenance(item: MaintenanceItem) {
        check()
        m.update { list -> if (list.any { it.id == item.id }) list.map { if (it.id == item.id) item else it } else list + item }
    }
    override suspend fun deleteMaintenance(id: String) { check(); m.update { l -> l.filterNot { it.id == id } } }
    override suspend fun markDone(itemId: String, date: LocalDate, km: Int?) {
        check()
        m.update { l -> l.map { if (it.id == itemId) it.copy(lastDate = date, lastKm = km ?: it.lastKm, dueDate = null) else it } }
    }
}
