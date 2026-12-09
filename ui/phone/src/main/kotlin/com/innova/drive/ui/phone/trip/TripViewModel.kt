package com.innova.drive.ui.phone.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.ui.phone.common.safeRun
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TripUiState(
    /** null while loading. */
    val history: List<TripStats>? = null,
    val active: TripStats? = null,
    val parked: ParkedLocation? = null,
    val recordingEnabled: Boolean = true,
    val deleting: Boolean = false,
    val deleteFailed: Boolean = false,
)

@HiltViewModel
class TripViewModel @Inject constructor(
    private val trips: TripRepository,
    settings: SettingsRepository,
) : ViewModel() {

    private val ui = MutableStateFlow(TripUiState())

    val state: StateFlow<TripUiState> = combine(
        ui,
        trips.history.catch { emit(emptyList()) },
        trips.activeTrip.catch { emit(null) },
        trips.lastParkedLocation.catch { emit(null) },
        settings.settings.map { it.tripRecordingEnabled },
    ) { u, h, a, p, rec ->
        // Newest first; the active trip is shown separately.
        u.copy(history = h.filter { it.endedAt != null || it.id != a?.id }.sortedByDescending { it.startedAt }, active = a, parked = p, recordingEnabled = rec)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUiState())

    fun deleteHistory() {
        ui.update { it.copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            val ok = safeRun { trips.deleteHistory() }
            ui.update { it.copy(deleting = false, deleteFailed = !ok) }
        }
    }
}
