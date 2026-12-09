package com.innova.drive.ui.car.state

import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.ui.car.CarUiLocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/** Weather & road screen: weather report (incl. estimated road risk) and traffic summary. */
class WeatherScreenState(
    private val scope: CoroutineScope,
    private val weatherRepository: WeatherRepository,
    private val trafficRepository: TrafficRepository,
    private val location: CarUiLocationSource,
) {
    private val _weather = MutableStateFlow<UiState<WeatherReport>>(UiState.Loading)
    val weather: StateFlow<UiState<WeatherReport>> = _weather.asStateFlow()

    private val _traffic = MutableStateFlow<UiState<TrafficSummary>>(UiState.Loading)
    val traffic: StateFlow<UiState<TrafficSummary>> = _traffic.asStateFlow()

    private var job: Job? = null

    init {
        load(force = false)
    }

    fun refresh() = load(force = true)

    private fun load(force: Boolean) {
        job?.cancel()
        job = scope.launch {
            if (_weather.value !is UiState.Ready) _weather.value = UiState.Loading
            if (_traffic.value !is UiState.Ready) _traffic.value = UiState.Loading
            val center = location.current()
            if (center == null) {
                _weather.value = NoLocation
                _traffic.value = NoLocation
                return@launch
            }
            launch { _weather.value = weatherRepository.weather(center, force).toUiState() }
            launch { _traffic.value = trafficRepository.summary(center, forceRefresh = force).toUiState() }
        }
    }
}

/** Best (cheapest) price of the user's default fuel near the current position, for the Home card. */
data class BestFuel(val fuelType: FuelType, val station: FuelStation?, val price: FuelPrice?)

class HomeScreenState(
    private val scope: CoroutineScope,
    private val fuelRepository: FuelRepository,
    private val location: CarUiLocationSource,
    private val settings: Flow<AppSettings>,
) {
    private val _bestFuel = MutableStateFlow<UiState<BestFuel>>(UiState.Loading)
    val bestFuel: StateFlow<UiState<BestFuel>> = _bestFuel.asStateFlow()

    private var job: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        job?.cancel()
        job = scope.launch {
            if (_bestFuel.value !is UiState.Ready) _bestFuel.value = UiState.Loading
            val s = settings.firstOrNull() ?: AppSettings()
            val center = location.current()
            if (center == null) {
                _bestFuel.value = NoLocation
                return@launch
            }
            val type = s.defaultFuelType
            val state = fuelRepository.nearbyStations(FuelQuery(center = center, fuelType = type, sort = FuelSort.CHEAPEST)).toUiState()
            _bestFuel.value = when (state) {
                is UiState.Ready -> {
                    val best = cheapestWithPrice(state.data, type)
                    UiState.Ready(BestFuel(type, best?.first ?: state.data.firstOrNull(), best?.second), state.provenance, state.staleError)
                }
                is UiState.Failed -> state
                UiState.Loading -> UiState.Loading
            }
        }
    }
}
