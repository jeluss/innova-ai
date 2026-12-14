package com.innova.drive.data.vehicle

import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MaintenanceItem
import com.innova.drive.core.model.MaintenanceKind
import com.innova.drive.core.model.Vehicle
import com.innova.drive.core.model.maintenanceStatus
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleStoreTest {
    private val dir: File = Files.createTempDirectory("veh").toFile()
    private val file = File(dir, VehicleStore.FILE_NAME)

    private fun store(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) = VehicleStore(file, StandardTestDispatcher(scheduler))

    @Test
    fun missingFile_isEmpty() = runTest {
        val s = store(testScheduler)
        assertTrue(s.vehicles.first().isEmpty())
        assertNull(s.activeVehicleId.first())
    }

    @Test
    fun saveVehicle_firstBecomesActive_andSurvivesReload() = runTest {
        val s = store(testScheduler)
        s.saveVehicle(Vehicle("a", " Elantra ", 2022, "1.6 MPI", FuelType.GASOLINE, 48_000, 6.8))
        s.saveVehicle(Vehicle("b", "Corolla", 2024, "1.5", FuelType.GASOLINE))
        assertEquals("a", s.activeVehicleId.first())
        val reloaded = store(testScheduler)
        assertEquals(listOf("Elantra", "Corolla"), reloaded.vehicles.first().map { it.name })
        assertEquals("a", reloaded.activeVehicleId.first())
        reloaded.setActive("b")
        assertEquals("b", store(testScheduler).activeVehicleId.first())
    }

    @Test
    fun deleteVehicle_removesItsMaintenance_andMovesActive() = runTest {
        val s = store(testScheduler)
        s.saveVehicle(Vehicle("a", "Elantra"))
        s.saveVehicle(Vehicle("b", "Corolla"))
        s.saveMaintenance(MaintenanceItem("m1", "a", MaintenanceKind.OIL_CHANGE, lastKm = 40_000, intervalKm = 10_000))
        s.deleteVehicle("a")
        assertEquals("b", s.activeVehicleId.first())
        assertTrue(s.maintenance.first().isEmpty())
    }

    @Test
    fun markDone_restartsInterval_andRaisesOdometer() = runTest {
        val s = store(testScheduler)
        s.saveVehicle(Vehicle("a", "Elantra", odometerKm = 45_000))
        s.saveMaintenance(MaintenanceItem("m1", "a", MaintenanceKind.OIL_CHANGE, lastDate = LocalDate.of(2025, 1, 1), lastKm = 40_000, intervalKm = 10_000, intervalMonths = 12))
        s.markDone("m1", LocalDate.of(2026, 12, 1), 50_500)
        val item = s.maintenance.first().single()
        assertEquals(50_500, item.lastKm)
        assertEquals(LocalDate.of(2026, 12, 1), item.lastDate)
        val v = s.vehicles.first().single()
        assertEquals(50_500, v.odometerKm)
        val status = maintenanceStatus(item, v, LocalDate.of(2026, 12, 14))
        assertEquals(10_000, status.remainingKm)
        assertEquals(352L, status.remainingDays)
        assertFalse(status.overdue)
    }

    @Test
    fun corruptFile_readsEmpty() = runTest {
        file.writeText("{not json")
        assertTrue(store(testScheduler).vehicles.first().isEmpty())
    }

    @Test
    fun status_unknownWithoutOdometer_overdueWhenPast() {
        val item = MaintenanceItem("m", "a", MaintenanceKind.INSPECTION, dueDate = LocalDate.of(2026, 12, 1), lastKm = 1000, intervalKm = 5000)
        val s = maintenanceStatus(item, Vehicle("a", "X"), LocalDate.of(2026, 12, 14))
        assertNull(s.remainingKm)
        assertEquals(-13L, s.remainingDays)
        assertTrue(s.overdue)
    }
}
