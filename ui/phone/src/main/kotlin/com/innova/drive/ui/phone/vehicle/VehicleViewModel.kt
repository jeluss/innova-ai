package com.innova.drive.ui.phone.vehicle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.MaintenanceItem
import com.innova.drive.core.model.Vehicle
import com.innova.drive.core.model.VehicleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VehicleUiState(
    /** null while loading. */
    val vehicles: List<Vehicle>? = null,
    val activeId: String? = null,
    val maintenance: List<MaintenanceItem> = emptyList(),
    val saveFailed: Boolean = false,
) {
    val active: Vehicle? get() = vehicles?.firstOrNull { it.id == activeId }
    val activeMaintenance: List<MaintenanceItem> get() = maintenance.filter { it.vehicleId == activeId }
}

/** Araçlarım + Bakım (one view model, shared by both screens of the Araç tab). */
@HiltViewModel
class VehicleViewModel @Inject constructor(private val repository: VehicleRepository) : ViewModel() {

    private val errors = MutableStateFlow(false)

    val state: StateFlow<VehicleUiState> = combine(
        repository.vehicles.catch { emit(emptyList()) },
        repository.activeVehicleId.catch { emit(null) },
        repository.maintenance.catch { emit(emptyList()) },
        errors,
    ) { v, a, m, e -> VehicleUiState(v, a, m, e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VehicleUiState())

    fun newId(): String = UUID.randomUUID().toString()

    fun saveVehicle(vehicle: Vehicle) = run { repository.saveVehicle(vehicle) }
    fun deleteVehicle(id: String) = run { repository.deleteVehicle(id) }
    fun setActive(id: String) = run { repository.setActive(id) }
    fun saveMaintenance(item: MaintenanceItem) = run { repository.saveMaintenance(item) }
    fun deleteMaintenance(id: String) = run { repository.deleteMaintenance(id) }
    fun markDone(id: String, date: LocalDate, km: Int?) = run { repository.markDone(id, date, km) }
    fun dismissError() = errors.update { false }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors.value = true
            }
        }
    }
}
