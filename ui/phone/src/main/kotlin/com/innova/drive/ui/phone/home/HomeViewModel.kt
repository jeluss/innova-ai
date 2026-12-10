package com.innova.drive.ui.phone.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.model.map
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.toUiState
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Cheapest station for the default fuel type plus the nearest station, from one nearby query. */
data class FuelSummary(
    val fuelType: FuelType,
    val cheapest: FuelStation?,
    val cheapestPrice: FuelPrice?,
    val nearest: FuelStation?,
    val stationCount: Int,
)

data class HomeUiState(
    val safety: SafetyState? = null,
    val network: NetworkStatus? = null,
    val fuel: UiState<FuelSummary> = UiState.Loading,
    val weather: UiState<WeatherReport> = UiState.Loading,
    /** Last saved parking spot ("Arabam nerede?"); null hides the card. */
    val parked: ParkedLocation? = null,
)

/** Pure: picks cheapest (by default fuel price) and nearest stations. */
fun summarizeFuel(stations: List<FuelStation>, type: FuelType): FuelSummary {
    val priced = stations.mapNotNull { s -> s.priceFor(type)?.let { s to it } }
    val cheapest = priced.minByOrNull { it.second.pricePerLiter }
    return FuelSummary(
        fuelType = type,
        cheapest = cheapest?.first,
        cheapestPrice = cheapest?.second,
        nearest = stations.minByOrNull { it.distanceMeters },
        stationCount = stations.size,
    )
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val settings: SettingsRepository,
    safety: SafetyController,
    private val fuel: FuelRepository,
    private val weather: WeatherRepository,
    private val environment: PhoneEnvironment,
    trips: TripRepository,
) : ViewModel() {

    private val data = MutableStateFlow(HomeUiState())

    val state: StateFlow<HomeUiState> = combine(
        data,
        safety.state,
        environment.network,
        trips.lastParkedLocation.catch { emit(null) },
    ) { d, s, n, p ->
        d.copy(safety = s, network = n, parked = p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), data.value)

    private var loaded = false
    private var job: Job? = null

    /** Loads once; the screen calls it on resume. */
    fun loadIfNeeded() {
        if (!loaded) refresh(force = false)
    }

    /** Restarts loading; a previous, slower load is cancelled so it can never overwrite newer data. */
    fun refresh(force: Boolean = true) {
        loaded = true
        job?.cancel()
        data.update { it.copy(fuel = UiState.Loading, weather = UiState.Loading) }
        job = viewModelScope.launch {
            val hasPermission = environment.isGranted(PhonePermission.FINE_LOCATION) || environment.isGranted(PhonePermission.COARSE_LOCATION)
            val here = if (hasPermission) environment.currentLocation() else null
            if (here == null) {
                val err = if (!hasPermission) AppError.PermissionDenied(PhonePermission.FINE_LOCATION.manifestName) else AppError.LocationUnavailable
                data.update { it.copy(fuel = UiState.Failed(err), weather = UiState.Failed(err)) }
                return@launch
            }
            val prefs = settings.settings.first()
            val fuelJob = async {
                safeCall {
                    fuel.nearbyStations(
                        FuelQuery(center = here, fuelType = prefs.defaultFuelType, sort = FuelSort.CHEAPEST, preferredBrands = prefs.preferredBrands),
                        forceRefresh = force,
                    )
                }.map { summarizeFuel(it, prefs.defaultFuelType) }
            }
            val weatherJob = async { safeCall { weather.weather(here, forceRefresh = force) } }
            val f = fuelJob.await().toUiState()
            data.update { it.copy(fuel = f) }
            val w = weatherJob.await().toUiState()
            data.update { it.copy(weather = w) }
        }
    }
}
