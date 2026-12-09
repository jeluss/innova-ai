package com.innova.drive.ui.car.state

import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.CarUiLocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/** Fuel screen: fuel-type tabs, sort chips, station list and selected station detail. */
class FuelScreenState(
    private val scope: CoroutineScope,
    private val repository: FuelRepository,
    private val location: CarUiLocationSource,
    private val settings: Flow<AppSettings>,
) {
    private val _fuelType = MutableStateFlow(FuelType.GASOLINE)
    val fuelType: StateFlow<FuelType> = _fuelType.asStateFlow()

    private val _sort = MutableStateFlow(FuelSort.NEAREST)
    val sort: StateFlow<FuelSort> = _sort.asStateFlow()

    private val _stations = MutableStateFlow<UiState<List<FuelStation>>>(UiState.Loading)
    val stations: StateFlow<UiState<List<FuelStation>>> = _stations.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private var preferredBrands: Set<String> = emptySet()
    private var loadJob: Job? = null

    private val _hasPreferredBrands = MutableStateFlow(false)
    /** The "preferred brand" sort is only offered when the user picked brands on the phone. */
    val hasPreferredBrands: StateFlow<Boolean> = _hasPreferredBrands.asStateFlow()

    init {
        scope.launch {
            settings.firstOrNull()?.let { s ->
                _fuelType.value = s.defaultFuelType
                _sort.value = s.fuelSort
                preferredBrands = s.preferredBrands
                _hasPreferredBrands.value = s.preferredBrands.isNotEmpty()
            }
            load(force = false)
        }
    }

    fun selectFuelType(type: FuelType) {
        if (type == _fuelType.value) return
        _fuelType.value = type
        load(force = false)
    }

    fun selectSort(sort: FuelSort) {
        if (sort == _sort.value) return
        _sort.value = sort
        load(force = false)
    }

    fun select(stationId: String?) {
        _selectedId.value = stationId
    }

    fun refresh() = load(force = true)

    private fun load(force: Boolean) {
        loadJob?.cancel()
        loadJob = scope.launch {
            // A manual refresh keeps the current list visible; a filter change shows the skeleton.
            if (!force || _stations.value !is UiState.Ready) _stations.value = UiState.Loading
            val center = location.current()
            if (center == null) {
                _stations.value = NoLocation
                return@launch
            }
            val result = repository.nearbyStations(
                FuelQuery(center = center, fuelType = _fuelType.value, sort = _sort.value, preferredBrands = preferredBrands),
                forceRefresh = force,
            ).toUiState()
            _stations.value = result
            val list = result.readyData().orEmpty()
            val selected = _selectedId.value
            if (selected == null || list.none { it.id == selected }) _selectedId.value = list.firstOrNull()?.id
        }
    }
}

/** Cheapest station that actually has a price for [type]; null if none has a price. */
fun cheapestWithPrice(stations: List<FuelStation>, type: FuelType): Pair<FuelStation, FuelPrice>? =
    stations.mapNotNull { s -> s.priceFor(type)?.let { s to it } }.minByOrNull { it.second.pricePerLiter }
