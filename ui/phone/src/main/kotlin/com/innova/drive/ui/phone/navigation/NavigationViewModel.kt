package com.innova.drive.ui.phone.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.RouteProgress
import com.innova.drive.core.model.SearchResult
import kotlinx.coroutines.delay
import com.innova.drive.core.navigation.withPreferences
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.NavMapTheme
import com.innova.drive.core.model.SavedPlacesRepository
import com.innova.drive.core.model.SavedPlace
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.VehicleRepository
import com.innova.drive.core.navigation.GuidanceConnection
import com.innova.drive.core.navigation.guidanceConnection
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.toUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the navigation screen is doing. (RouteProgress comes from the shared session.) */
sealed interface NavPhase {
    /** Map around the car; destination picker. */
    data object Browse : NavPhase
    data class Planning(val destination: Destination) : NavPhase
    data class Preview(val destination: Destination, val plan: RoutePlan, val selected: Int, val extras: RouteExtras, val stops: List<Destination> = emptyList()) : NavPhase {
        val route: Route get() = plan.routes[selected.coerceIn(0, plan.routes.lastIndex)]
    }
    data class Active(
        val destination: Destination,
        val route: Route,
        val progress: RouteProgress?,
        val rerouting: Boolean,
        val stops: List<Destination> = emptyList(),
        /** Offline / new route pending (guidance goes on from the loaded route); null = online, nothing pending. */
        val connection: GuidanceConnection? = null,
    ) : NavPhase
    data class Arrived(val destination: Destination) : NavPhase
    data class Failed(val destination: Destination?, val error: AppError) : NavPhase
}

/** Real data around a route; every field null/empty when the source has nothing. */
data class RouteExtras(
    /** Fuel cost for the selected route: active vehicle consumption × length × average nearby price. */
    val fuelCost: BigDecimal? = null,
    val fuelType: FuelType? = null,
    val averagePrice: BigDecimal? = null,
    val priceSource: String? = null,
    val stationsAlongRoute: UiState<List<FuelStation>>? = null,
)

data class NavUiState(
    val phase: NavPhase = NavPhase.Browse,
    val here: GeoPoint? = null,
    val headingDegrees: Float? = null,
    /** GPS speed during guidance (km/h). */
    val speedKmh: Float? = null,
    /** Null while unknown. */
    val keyConfigured: Boolean? = null,
    val favorites: List<FavoriteLocation> = emptyList(),
    val parked: ParkedLocation? = null,
    val category: PlaceCategory? = null,
    val places: UiState<List<Place>>? = null,
    val muted: Boolean = false,
    val locationError: AppError? = null,
    val query: String = "",
    /** Address search results; null when nothing was searched. */
    val results: UiState<List<SearchResult>>? = null,
    val recents: List<Destination> = emptyList(),
    val saved: List<SavedPlace> = emptyList(),
    /** Map look from Ayarlar › Navigasyon. */
    val mapTheme: NavMapTheme = NavMapTheme.AUTO,
    val buildings3d: Boolean = true,
    /** "Durak ekle" sheet: null = closed; category null = choosing a category. */
    val stopPicker: PhoneStopPicker? = null,
)

data class PhoneStopPicker(val category: PlaceCategory? = null, val places: UiState<List<Place>>? = null)

/**
 * In-app navigation with TomTom routes. GPS: one fix for browsing/planning; high-accuracy updates only while guidance
 * runs (stopped on [stop] and when the screen's ViewModel is cleared). Routes are calculated once per destination, on
 * reroute (NavigationEngine rules) and never on plain GPS updates.
 */
@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val navigation: NavigationRepository,
    private val location: LocationProvider,
    private val secrets: SecretStore,
    private val favorites: FavoriteLocationRepository,
    private val places: PlacesRepository,
    private val trips: TripRepository,
    private val fuel: FuelRepository,
    private val vehicles: VehicleRepository,
    private val settings: SettingsRepository,
    private val session: NavigationSession,
    private val search: PlaceSearchRepository,
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val savedPlaces: SavedPlacesRepository? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(NavUiState())
    val state: StateFlow<NavUiState> = _state.asStateFlow()

    private var planning: Job? = null
    private var searching: Job? = null

    init {
        viewModelScope.launch { favorites.favorites.catch { emit(emptyList()) }.collect { f -> _state.update { it.copy(favorites = f) } } }
        viewModelScope.launch { trips.lastParkedLocation.catch { emit(null) }.collect { p -> _state.update { it.copy(parked = p) } } }
        viewModelScope.launch { session.recents.catch { emit(emptyList()) }.collect { r -> _state.update { it.copy(recents = r) } } }
        savedPlaces?.let { repo -> viewModelScope.launch { repo.places.catch { emit(emptyList()) }.collect { l -> _state.update { it.copy(saved = l) } } } }
        viewModelScope.launch {
            settings.settings.catch { }.collect { st -> _state.update { it.copy(mapTheme = st.navMapTheme, buildings3d = st.navBuildings3d) } }
        }
        // Guidance lives in the app-wide session (the car screen shows the same one).
        viewModelScope.launch {
            session.session.collect { ns ->
                _state.update { s ->
                    when {
                        ns != null && ns.arrived -> s.copy(phase = NavPhase.Arrived(ns.destination), muted = ns.muted)
                        ns != null -> s.copy(
                            phase = NavPhase.Active(ns.destination, ns.route, ns.progress, ns.rerouting, ns.stops, guidanceConnection(ns)),
                            muted = ns.muted,
                            here = ns.position ?: s.here,
                            headingDegrees = ns.headingDegrees ?: s.headingDegrees,
                            speedKmh = ns.speedKmh,
                        )
                        s.phase is NavPhase.Active -> s.copy(phase = NavPhase.Browse)
                        else -> s
                    }
                }
            }
        }
        refreshKey()
        locate()
        consumeRouteArgs()
    }

    /** A destination handed over by another screen ("Yol tarifi") is planned once, not again after rotation. */
    private fun consumeRouteArgs() {
        if (savedState.get<Boolean>(KEY_CONSUMED) == true) return
        val lat = savedState.get<String>("lat")?.toDoubleOrNull() ?: return
        val lon = savedState.get<String>("lon")?.toDoubleOrNull() ?: return
        val point = runCatching { GeoPoint(lat, lon) }.getOrNull() ?: return
        savedState[KEY_CONSUMED] = true
        if (session.session.value != null) return
        navigateTo(Destination(savedState.get<String>("name")?.ifBlank { null } ?: "Hedef", point, savedState.get<String>("addr")?.ifBlank { null }))
    }

    /** Address / place search (debounced; TomTom Search). */
    fun setQuery(text: String) {
        val before = _state.value
        _state.update { it.copy(query = text) }
        val q = normalizeQuery(text)
        // The IME re-sends the same text (composition commit) or only whitespace changed: keep the current results.
        if (q == normalizeQuery(before.query) && (before.results is UiState.Ready || searching?.isActive == true)) return
        searching?.cancel()
        if (q.length < MIN_QUERY) {
            _state.update { it.copy(results = null) }
            return
        }
        // Results of the previous text never stay under a new one: loading at once, the request after the debounce.
        _state.update { it.copy(results = UiState.Loading) }
        searching = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val r = search.search(q, _state.value.here).toUiState().let { u ->
                if (u is UiState.Ready) UiState.Ready(u.data.distinctBy { it.id }, u.provenance, u.staleError) else u
            }
            _state.update { if (normalizeQuery(it.query) == q) it.copy(results = r) else it }
        }
    }

    fun pick(result: SearchResult) {
        searching?.cancel()
        _state.update { it.copy(query = "", results = null) }
        navigateTo(Destination(result.name, result.location, result.address))
    }

    fun refreshKey() {
        viewModelScope.launch {
            val ok = runCatching { secrets.get(SecretKey.TOMTOM_API_KEY)?.isNotBlank() == true }.getOrDefault(false)
            _state.update { it.copy(keyConfigured = ok) }
        }
    }

    fun locate() {
        viewModelScope.launch {
            when (val r = location.currentLocation(maxAgeMs = 60_000, timeoutMs = 10_000)) {
                is DataResult.Success -> _state.update { it.copy(here = r.data.point, headingDegrees = r.data.bearingDegrees, locationError = null) }
                is DataResult.Error -> _state.update { it.copy(locationError = r.error) }
            }
        }
    }

    fun showCategory(category: PlaceCategory?) {
        _state.update { it.copy(category = category, places = if (category == null) null else UiState.Loading) }
        val here = _state.value.here ?: return
        if (category == null) return
        viewModelScope.launch {
            val r = safeCall { places.nearby(here, category, radiusMeters = 5_000) }.toUiState()
            _state.update { if (it.category == category) it.copy(places = r) else it }
        }
    }

    fun navigateTo(destination: Destination) = navigateTo(destination, emptyList())

    fun navigateTo(destination: Destination, stops: List<Destination>) {
        val here = _state.value.here
        if (_state.value.keyConfigured == false) {
            _state.update { it.copy(phase = NavPhase.Failed(destination, AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))) }
            return
        }
        planning?.cancel()
        _state.update { it.copy(phase = NavPhase.Planning(destination), category = null, places = null) }
        planning = viewModelScope.launch {
            val origin = here ?: (location.currentLocation(60_000, 10_000) as? DataResult.Success)?.data?.point?.also { p ->
                _state.update { it.copy(here = p) }
            }
            if (origin == null) {
                _state.update { it.copy(phase = NavPhase.Failed(destination, AppError.LocationUnavailable)) }
                return@launch
            }
            val prefs = runCatching { settings.settings.first() }.getOrDefault(AppSettings())
            val req = RouteRequest(origin, destination.location, _state.value.headingDegrees, alternatives = 2, waypoints = stops.map { it.location }).withPreferences(prefs)
            when (val r = navigation.calculate(req)) {
                is DataResult.Success -> {
                    _state.update { it.copy(phase = NavPhase.Preview(destination, r.data, 0, RouteExtras(), stops)) }
                    loadExtras()
                }
                is DataResult.Error -> _state.update { it.copy(phase = NavPhase.Failed(destination, r.error)) }
            }
        }
    }

    fun selectRoute(index: Int) {
        val p = _state.value.phase as? NavPhase.Preview ?: return
        if (index !in p.plan.routes.indices || index == p.selected) return
        _state.update { it.copy(phase = p.copy(selected = index, extras = p.extras.copy(fuelCost = null, stationsAlongRoute = null))) }
        loadExtras()
    }

    /** Fuel cost from real inputs only: active vehicle's consumption and the average of nearby listed prices. */
    private fun loadExtras() {
        viewModelScope.launch {
            val p = _state.value.phase as? NavPhase.Preview ?: return@launch
            val vehicle = runCatching {
                val list = vehicles.vehicles.first()
                val id = vehicles.activeVehicleId.first()
                list.firstOrNull { it.id == id } ?: list.firstOrNull()
            }.getOrNull()
            val type = vehicle?.fuelType ?: runCatching { settings.settings.first().defaultFuelType }.getOrDefault(FuelType.GASOLINE)
            val origin = p.plan.request.origin
            val stations = (safeCall { fuel.nearbyStations(FuelQuery(origin, 10_000, type, FuelSort.CHEAPEST)) } as? DataResult.Success)?.data.orEmpty()
            val prices = stations.mapNotNull { it.priceFor(type) }
            val avg = if (prices.isEmpty()) null else prices.fold(BigDecimal.ZERO) { a, x -> a + x.pricePerLiter }
                .divide(BigDecimal(prices.size), 2, RoundingMode.HALF_UP)
            val cost = fuelCostFor(p.route.lengthMeters, vehicle?.consumptionLPer100Km, avg)
            _state.update { s ->
                val cur = s.phase as? NavPhase.Preview ?: return@update s
                if (cur.plan !== p.plan || cur.selected != p.selected) return@update s
                s.copy(phase = cur.copy(extras = cur.extras.copy(fuelCost = cost, fuelType = type, averagePrice = avg, priceSource = prices.firstOrNull()?.sourceName)))
            }
        }
    }

    /** Stations within 2 km of up to four evenly spaced points of the selected route (on demand only). */
    fun loadStationsAlongRoute() {
        val p = _state.value.phase as? NavPhase.Preview ?: return
        _state.update { it.copy(phase = p.copy(extras = p.extras.copy(stationsAlongRoute = UiState.Loading))) }
        viewModelScope.launch {
            val type = p.extras.fuelType ?: FuelType.GASOLINE
            val points = samplePoints(p.route, count = 4)
            val found = LinkedHashMap<String, FuelStation>()
            var error: AppError? = null
            var provenance: com.innova.drive.core.model.DataProvenance? = null
            for (pt in points) {
                when (val r = safeCall { fuel.nearbyStations(FuelQuery(pt, 2_000, type, FuelSort.NEAREST)) }) {
                    is DataResult.Success -> { r.data.forEach { found.putIfAbsent(it.id, it) }; provenance = provenance ?: r.provenance }
                    is DataResult.Error -> error = r.error
                }
            }
            val prov = provenance
            val result: UiState<List<FuelStation>> = when {
                prov != null -> UiState.Ready(found.values.sortedBy { st -> alongRouteMeters(p.route, st.location) }, prov)
                else -> UiState.Failed(error ?: AppError.NoData)
            }
            _state.update { s ->
                val cur = s.phase as? NavPhase.Preview ?: return@update s
                s.copy(phase = cur.copy(extras = cur.extras.copy(stationsAlongRoute = result)))
            }
        }
    }

    fun start() {
        val p = _state.value.phase as? NavPhase.Preview ?: return
        session.start(p.destination, p.route, p.stops)
    }

    // ---------------- Stops ("Durak ekle") and saved places

    fun openStopPicker() = _state.update { it.copy(stopPicker = PhoneStopPicker()) }
    fun closeStopPicker() = _state.update { it.copy(stopPicker = null) }

    /** Places of [category] ~2 km ahead on the route while guiding, else around the car. */
    fun stopCategory(category: PlaceCategory) {
        _state.update { it.copy(stopPicker = PhoneStopPicker(category, UiState.Loading)) }
        viewModelScope.launch {
            val ns = session.session.value
            val center = when {
                ns?.progress != null -> com.innova.drive.core.navigation.RouteGeometry.pointAt(ns.route, ns.progress!!.alongMeters + 2_000.0)
                else -> ns?.position ?: _state.value.here
            }
            val r = if (center == null) UiState.Failed(AppError.LocationUnavailable) else places.nearby(center, category, 3_000).toUiState()
            _state.update { s -> if (s.stopPicker?.category == category) s.copy(stopPicker = s.stopPicker.copy(places = r)) else s }
        }
    }

    fun stopCategoryBack() = _state.update { it.copy(stopPicker = PhoneStopPicker()) }

    fun addStop(stop: Destination) {
        closeStopPicker()
        when (val p = _state.value.phase) {
            is NavPhase.Active -> session.addStop(stop)
            is NavPhase.Preview -> navigateTo(p.destination, p.stops + stop)
            else -> Unit
        }
    }

    fun removeStop(index: Int) {
        when (val p = _state.value.phase) {
            is NavPhase.Active -> session.removeStop(index)
            is NavPhase.Preview -> navigateTo(p.destination, p.stops.filterIndexed { i, _ -> i != index })
            else -> Unit
        }
    }

    /** Saves the previewed / guided destination as a place (shown on the car screen too). */
    fun saveDestination(d: Destination) {
        val repo = savedPlaces ?: return
        viewModelScope.launch { repo.add(d.name, d.location, d.address) }
    }

    fun toggleMute() {
        val muted = !_state.value.muted
        _state.update { it.copy(muted = muted) }
        session.setMuted(muted)
    }

    /** Stop guidance and return to the map. */
    fun stop() {
        session.stop()
        _state.update { it.copy(phase = NavPhase.Browse) }
    }

    fun backToBrowse() {
        planning?.cancel()
        if (_state.value.phase is NavPhase.Arrived) session.stop()
        _state.update { it.copy(phase = NavPhase.Browse) }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 700L
        const val MIN_QUERY = 3

        /** Trimmed, inner whitespace collapsed; case kept (TomTom matches İ/ı itself). Pure. */
        fun normalizeQuery(text: String): String = text.trim().replace(Regex("\\s+"), " ")
        private const val KEY_CONSUMED = "nav_args_consumed"

        /** Liters × price for [lengthMeters]; null without a consumption or a price. Pure. */
        fun fuelCostFor(lengthMeters: Double, lPer100Km: Double?, price: BigDecimal?): BigDecimal? {
            if (lPer100Km == null || price == null || lPer100Km <= 0 || lengthMeters <= 0) return null
            val liters = lengthMeters / 1000.0 * lPer100Km / 100.0
            return price.multiply(BigDecimal(liters)).setScale(0, RoundingMode.HALF_UP)
        }

        /** [count] points spread along [route] (not the ends). Pure. */
        fun samplePoints(route: Route, count: Int): List<GeoPoint> {
            val total = route.cumulativeMeters.last()
            return (1..count).map { k ->
                val target = total * k / (count + 1)
                val i = route.cumulativeMeters.indexOfFirst { it >= target }.coerceAtLeast(0)
                route.path[i]
            }.distinct()
        }

        /** Approximate position of [p] along [route] (distance of the nearest path point). Pure. */
        fun alongRouteMeters(route: Route, p: GeoPoint): Double {
            var best = 0
            var bestD = Double.MAX_VALUE
            route.path.forEachIndexed { i, q -> val d = q.distanceTo(p); if (d < bestD) { bestD = d; best = i } }
            return route.cumulativeMeters[best]
        }
    }
}
