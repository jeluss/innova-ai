package com.innova.drive.data.vehicle

import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MaintenanceItem
import com.innova.drive.core.model.MaintenanceKind
import com.innova.drive.core.model.Vehicle
import com.innova.drive.core.model.VehicleRepository
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Vehicles and maintenance in one small JSON file in the app's private files directory (never logged, never sent
 * anywhere). A missing or corrupt file reads as "no vehicles" instead of failing; unknown enum values are dropped.
 */
class VehicleStore(
    private val file: File,
    private val io: CoroutineDispatcher,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = false },
) : VehicleRepository {

    @Serializable
    internal data class StoredVehicle(
        val id: String,
        val name: String,
        val year: Int? = null,
        val engine: String? = null,
        val fuel: String = FuelType.GASOLINE.name,
        val km: Int? = null,
        val consumption: Double? = null,
    )

    @Serializable
    internal data class StoredItem(
        val id: String,
        val vehicleId: String,
        val kind: String,
        val title: String? = null,
        val lastDate: String? = null,
        val lastKm: Int? = null,
        val intervalKm: Int? = null,
        val intervalMonths: Int? = null,
        val dueDate: String? = null,
    )

    @Serializable
    internal data class Stored(
        val vehicles: List<StoredVehicle> = emptyList(),
        val active: String? = null,
        val items: List<StoredItem> = emptyList(),
    )

    internal data class Data(val vehicles: List<Vehicle>, val active: String?, val items: List<MaintenanceItem>)

    private val mutex = Mutex()
    private val state = MutableStateFlow<Data?>(null)
    private val loaded: Flow<Data> = state.onStart { ensureLoaded() }.filterNotNull()

    override val vehicles: Flow<List<Vehicle>> = loaded.map { it.vehicles }
    override val activeVehicleId: Flow<String?> = loaded.map { d -> d.active?.takeIf { id -> d.vehicles.any { it.id == id } } ?: d.vehicles.firstOrNull()?.id }
    override val maintenance: Flow<List<MaintenanceItem>> = loaded.map { it.items }

    override suspend fun saveVehicle(vehicle: Vehicle) = mutate { d ->
        val clean = vehicle.copy(
            name = vehicle.name.trim().take(MAX_TEXT),
            engine = vehicle.engine?.trim()?.take(MAX_TEXT)?.ifEmpty { null },
            odometerKm = vehicle.odometerKm?.coerceIn(0, MAX_KM),
            consumptionLPer100Km = vehicle.consumptionLPer100Km?.takeIf { it in 1.0..40.0 },
        )
        require(clean.name.isNotEmpty()) { "vehicle name required" }
        val replaced = d.vehicles.any { it.id == clean.id }
        val list = if (replaced) d.vehicles.map { if (it.id == clean.id) clean else it } else d.vehicles + clean
        d.copy(vehicles = list, active = d.active ?: clean.id)
    }

    override suspend fun deleteVehicle(id: String) = mutate { d ->
        val list = d.vehicles.filterNot { it.id == id }
        d.copy(vehicles = list, active = d.active.takeIf { it != id } ?: list.firstOrNull()?.id, items = d.items.filterNot { it.vehicleId == id })
    }

    override suspend fun setActive(id: String) = mutate { d -> if (d.vehicles.any { it.id == id }) d.copy(active = id) else d }

    override suspend fun saveMaintenance(item: MaintenanceItem) = mutate { d ->
        require(d.vehicles.any { it.id == item.vehicleId }) { "unknown vehicle" }
        val clean = item.copy(title = item.title?.trim()?.take(MAX_TEXT)?.ifEmpty { null })
        val list = if (d.items.any { it.id == clean.id }) d.items.map { if (it.id == clean.id) clean else it } else d.items + clean
        d.copy(items = list)
    }

    override suspend fun deleteMaintenance(id: String) = mutate { d -> d.copy(items = d.items.filterNot { it.id == id }) }

    override suspend fun markDone(itemId: String, date: LocalDate, km: Int?) = mutate { d ->
        val item = d.items.firstOrNull { it.id == itemId } ?: return@mutate d
        // A done item restarts its interval; an explicit due date (e.g. inspection) moves on by the interval if known.
        val nextDue = item.dueDate?.let { due -> item.intervalMonths?.let { date.plusMonths(it.toLong()) } ?: due }
        val updated = item.copy(lastDate = date, lastKm = km ?: item.lastKm, dueDate = nextDue)
        val vehicles = if (km != null) d.vehicles.map { v -> if (v.id == item.vehicleId && (v.odometerKm ?: 0) < km) v.copy(odometerKm = km) else v } else d.vehicles
        d.copy(vehicles = vehicles, items = d.items.map { if (it.id == itemId) updated else it })
    }

    private suspend fun ensureLoaded() {
        if (state.value != null) return
        mutex.withLock { if (state.value == null) state.value = read() }
    }

    private suspend fun mutate(transform: (Data) -> Data) {
        mutex.withLock {
            val current = state.value ?: read()
            val next = transform(current)
            if (next != current) write(next)
            state.value = next
        }
    }

    private suspend fun read(): Data = withContext(io) {
        if (!file.isFile) return@withContext Data(emptyList(), null, emptyList())
        val s = runCatching { json.decodeFromString(Stored.serializer(), file.readText()) }.getOrDefault(Stored())
        val vehicles = s.vehicles.mapNotNull { v ->
            val fuel = FuelType.entries.firstOrNull { it.name == v.fuel } ?: FuelType.GASOLINE
            if (v.name.isBlank()) null else Vehicle(v.id, v.name, v.year, v.engine, fuel, v.km, v.consumption)
        }.distinctBy { it.id }
        val ids = vehicles.map { it.id }.toSet()
        val items = s.items.mapNotNull { i ->
            val kind = MaintenanceKind.entries.firstOrNull { it.name == i.kind } ?: return@mapNotNull null
            if (i.vehicleId !in ids) return@mapNotNull null
            MaintenanceItem(i.id, i.vehicleId, kind, i.title, i.lastDate.toDate(), i.lastKm, i.intervalKm, i.intervalMonths, i.dueDate.toDate())
        }.distinctBy { it.id }
        Data(vehicles, s.active?.takeIf { it in ids }, items)
    }

    private suspend fun write(d: Data) = withContext(io) {
        val stored = Stored(
            vehicles = d.vehicles.map { StoredVehicle(it.id, it.name, it.year, it.engine, it.fuelType.name, it.odometerKm, it.consumptionLPer100Km) },
            active = d.active,
            items = d.items.map { StoredItem(it.id, it.vehicleId, it.kind.name, it.title, it.lastDate?.toString(), it.lastKm, it.intervalKm, it.intervalMonths, it.dueDate?.toString()) },
        )
        val payload = json.encodeToString(Stored.serializer(), stored)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(payload)
        if (!tmp.renameTo(file)) {
            file.writeText(payload)
            tmp.delete()
        }
        if (!file.isFile) throw IOException("vehicles not written")
    }

    private fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    companion object {
        const val FILE_NAME = "innova-vehicles.json"
        const val MAX_TEXT = 40
        const val MAX_KM = 2_000_000
    }
}
