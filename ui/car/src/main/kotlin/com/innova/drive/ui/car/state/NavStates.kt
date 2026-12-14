package com.innova.drive.ui.car.state

import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.ui.car.CarUiLocationSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Planning part of the car navigation screen (guidance itself is the shared [NavigationSession]). */
sealed interface CarNavPhase {
    /** Destination picker: search, favourites, recents. */
    data object Pick : CarNavPhase
    data class Planning(val destination: Destination) : CarNavPhase
    data class Preview(val destination: Destination, val plan: RoutePlan, val selected: Int = 0) : CarNavPhase {
        val route: Route get() = plan.routes[selected.coerceIn(0, plan.routes.lastIndex)]
    }
    data class Failed(val destination: Destination?, val error: AppError) : CarNavPhase
}

data class CarSearchState(
    val query: String = "",
    /** Null = nothing searched yet. */
    val results: List<SearchResult>? = null,
    val loading: Boolean = false,
    val error: AppError? = null,
)

/**
 * State of the car navigation screen. Search runs on "Ara" (not per keystroke) to keep the TomTom budget. Starting a
 * route hands it to the shared session, which the phone shows too. Everything shown comes from TomTom or the user.
 */
class NavScreenState(
    private val scope: CoroutineScope,
    private val navigation: NavigationRepository?,
    private val session: NavigationSession?,
    private val search: PlaceSearchRepository?,
    private val secrets: SecretStore?,
    private val location: CarUiLocationSource,
    favoritesRepo: FavoriteLocationRepository,
) {
    private val _phase = MutableStateFlow<CarNavPhase>(CarNavPhase.Pick)
    val phase: StateFlow<CarNavPhase> = _phase.asStateFlow()

    private val _search = MutableStateFlow(CarSearchState())
    val searchState: StateFlow<CarSearchState> = _search.asStateFlow()

    private val _keyConfigured = MutableStateFlow<Boolean?>(null)
    val keyConfigured: StateFlow<Boolean?> = _keyConfigured.asStateFlow()

    private val _here = MutableStateFlow<GeoPoint?>(null)
    val here: StateFlow<GeoPoint?> = _here.asStateFlow()

    val active: StateFlow<NavSession?> = session?.session ?: MutableStateFlow(null)
    val recents: StateFlow<List<Destination>> =
        (session?.recents ?: flowOf(emptyList())).catch { emit(emptyList()) }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    val favorites: StateFlow<List<FavoriteLocation>> =
        favoritesRepo.favorites.catch { emit(emptyList()) }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private var planning: Job? = null
    private var searching: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        scope.launch {
            _keyConfigured.value = runCatching { secrets?.get(SecretKey.TOMTOM_API_KEY)?.isNotBlank() == true }.getOrDefault(false)
            _here.value = runCatching { location.current() }.getOrNull()
        }
    }

    fun setQuery(text: String) = _search.update { it.copy(query = text) }

    fun runSearch() {
        val repo = search ?: return
        val q = _search.value.query.trim()
        if (q.length < 2) return
        searching?.cancel()
        _search.update { it.copy(loading = true, error = null) }
        searching = scope.launch {
            val near = _here.value ?: runCatching { location.current() }.getOrNull()?.also { _here.value = it }
            when (val r = repo.search(q, near)) {
                is DataResult.Success -> _search.update { it.copy(results = r.data, loading = false) }
                is DataResult.Error -> _search.update { it.copy(results = null, loading = false, error = r.error) }
            }
        }
    }

    fun clearSearch() {
        searching?.cancel()
        _search.value = CarSearchState()
    }

    /** Plans a route to [destination] and shows the preview (alternatives); never starts guidance by itself. */
    fun planTo(destination: Destination) {
        val repo = navigation
        if (repo == null) {
            _phase.value = CarNavPhase.Failed(destination, AppError.Unsupported("navigation"))
            return
        }
        planning?.cancel()
        _phase.value = CarNavPhase.Planning(destination)
        planning = scope.launch {
            if (_keyConfigured.value == false) {
                _phase.value = CarNavPhase.Failed(destination, AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))
                return@launch
            }
            val origin = runCatching { location.current() }.getOrNull()?.also { _here.value = it }
            if (origin == null) {
                _phase.value = CarNavPhase.Failed(destination, AppError.LocationUnavailable)
                return@launch
            }
            _phase.value = when (val r = repo.calculate(RouteRequest(origin, destination.location, alternatives = 2))) {
                is DataResult.Success -> CarNavPhase.Preview(destination, r.data)
                is DataResult.Error -> CarNavPhase.Failed(destination, r.error)
            }
        }
    }

    fun selectRoute(index: Int) = _phase.update { p -> if (p is CarNavPhase.Preview && index in p.plan.routes.indices) p.copy(selected = index) else p }

    fun start() {
        val p = _phase.value as? CarNavPhase.Preview ?: return
        session?.start(p.destination, p.route)
        _phase.value = CarNavPhase.Pick
        clearSearch()
    }

    fun stop() {
        session?.stop()
        _phase.value = CarNavPhase.Pick
    }

    fun toggleMute() {
        val s = active.value ?: return
        session?.setMuted(!s.muted)
    }

    fun back() {
        planning?.cancel()
        _phase.value = CarNavPhase.Pick
    }

    /** One level up inside the screen; null at the root. */
    val canGoBack: Boolean get() = _phase.value != CarNavPhase.Pick || _search.value.results != null
}
