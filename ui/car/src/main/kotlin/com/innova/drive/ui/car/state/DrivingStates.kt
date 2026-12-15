package com.innova.drive.ui.car.state

import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.AccentColor
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.CarUiLocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import com.innova.drive.core.model.TrackPoint
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Nearby places: category grid → list. */
class PlacesScreenState(
    private val scope: CoroutineScope,
    private val repository: PlacesRepository,
    private val location: CarUiLocationSource,
) {
    private val _category = MutableStateFlow<PlaceCategory?>(null)
    val category: StateFlow<PlaceCategory?> = _category.asStateFlow()

    private val _places = MutableStateFlow<UiState<List<Place>>>(UiState.Loading)
    val places: StateFlow<UiState<List<Place>>> = _places.asStateFlow()

    private var job: Job? = null

    fun open(category: PlaceCategory) {
        _category.value = category
        load(category, force = false)
    }

    fun back() {
        job?.cancel()
        _category.value = null
        _places.value = UiState.Loading
    }

    fun refresh() {
        _category.value?.let { load(it, force = true) }
    }

    private fun load(category: PlaceCategory, force: Boolean) {
        job?.cancel()
        job = scope.launch {
            if (!force || _places.value !is UiState.Ready) _places.value = UiState.Loading
            val center = location.current()
            _places.value = if (center == null) NoLocation else repository.nearby(center, category, forceRefresh = force).toUiState()
        }
    }
}

/** Break reminder status derived from moving time. */
sealed interface BreakStatus {
    data object Disabled : BreakStatus
    data object NoTrip : BreakStatus
    data class Remaining(val minutes: Long) : BreakStatus
    data object Due : BreakStatus
}

fun breakStatus(trip: TripStats?, reminderMinutes: Int): BreakStatus = when {
    reminderMinutes <= 0 -> BreakStatus.Disabled
    trip == null -> BreakStatus.NoTrip
    else -> {
        val driven = trip.movingDuration.toMinutes()
        val left = reminderMinutes - driven
        if (left <= 0) BreakStatus.Due else BreakStatus.Remaining(left)
    }
}

/** Result of "save parked location". */
sealed interface SaveParkedState {
    data object Idle : SaveParkedState
    data object Saving : SaveParkedState
    data object Saved : SaveParkedState
    data object NoLocation : SaveParkedState
}

class TripScreenState(
    private val scope: CoroutineScope,
    private val repository: TripRepository,
    private val location: CarUiLocationSource,
    settings: SettingsRepository,
) {
    val activeTrip: StateFlow<TripStats?> = repository.activeTrip.stateIn(scope, SharingStarted.Eagerly, null)
    val lastParked: StateFlow<ParkedLocation?> = repository.lastParkedLocation.stateIn(scope, SharingStarted.Eagerly, null)
    val reminderMinutes: StateFlow<Int> = settings.settings.map { it.breakReminderMinutes }.stateIn(scope, SharingStarted.Eagerly, AppSettings().breakReminderMinutes)

    private val _save = MutableStateFlow<SaveParkedState>(SaveParkedState.Idle)
    val saveState: StateFlow<SaveParkedState> = _save.asStateFlow()

    fun saveParkedLocation() {
        if (_save.value == SaveParkedState.Saving) return
        scope.launch {
            _save.value = SaveParkedState.Saving
            val here = location.current()
            if (here == null) {
                _save.value = SaveParkedState.NoLocation
            } else {
                repository.saveParkedLocation(here)
                _save.value = SaveParkedState.Saved
            }
        }
    }

    fun startTrip() { scope.launch { repository.startTrip() } }
    fun stopTrip() { scope.launch { repository.stopTrip() } }

    // ---------------- History ("Geçmiş")

    val history: StateFlow<List<TripStats>> =
        repository.history.catch { emit(emptyList()) }.stateIn(scope, SharingStarted.WhileSubscribed(10_000), emptyList())

    /** All recorded kilometres (finished trips + the running one). */
    val totalMeters: StateFlow<Double> = combine(history, activeTrip) { h, a -> h.sumOf { it.distanceMeters } + (a?.distanceMeters ?: 0.0) }
        .stateIn(scope, SharingStarted.WhileSubscribed(10_000), 0.0)

    private val _showHistory = MutableStateFlow(false)
    val showHistory: StateFlow<Boolean> = _showHistory.asStateFlow()
    fun setShowHistory(on: Boolean) {
        _showHistory.value = on
        if (!on) closeTrip()
    }

    private val _selected = MutableStateFlow<TripStats?>(null)
    val selected: StateFlow<TripStats?> = _selected.asStateFlow()
    private val _track = MutableStateFlow<List<TrackPoint>?>(null)
    val track: StateFlow<List<TrackPoint>?> = _track.asStateFlow()

    fun openTrip(t: TripStats) {
        _selected.value = t
        _track.value = null
        scope.launch { _track.value = runCatching { repository.track(t.id) }.getOrDefault(emptyList()) }
    }

    fun closeTrip() {
        _selected.value = null
        _track.value = null
    }
}

/** Car-safe settings subset. Full settings live on the phone. */
class SettingsScreenState(
    private val scope: CoroutineScope,
    private val repository: SettingsRepository,
) {
    val settings: StateFlow<AppSettings?> = repository.settings.stateIn(scope, SharingStarted.Eagerly, null)

    fun setTheme(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setAccent(accent: AccentColor) = update { it.copy(accentColor = accent) }
    fun setDefaultFuel(type: FuelType) = update { it.copy(defaultFuelType = type) }
    fun setLowDataMode(enabled: Boolean) = update { it.copy(lowDataMode = enabled) }
    fun setReduceAnimations(enabled: Boolean) = update { it.copy(reduceAnimations = enabled) }
    fun setSpeedLimitEnabled(enabled: Boolean) = update { it.copy(speedLimitEnabled = enabled) }
    fun setEarthquakeAlerts(enabled: Boolean) = update { it.copy(earthquakeAlertsEnabled = enabled) }

    private fun update(transform: (AppSettings) -> AppSettings) {
        scope.launch { repository.update(transform) }
    }
}
