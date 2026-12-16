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
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.SavedPlace
import com.innova.drive.core.model.SavedPlacesRepository
import com.innova.drive.core.navigation.RouteGeometry
import com.innova.drive.core.navigation.withPreferences
import kotlinx.coroutines.flow.Flow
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
    data class Preview(val destination: Destination, val plan: RoutePlan, val selected: Int = 0, val stops: List<Destination> = emptyList()) : CarNavPhase {
        val route: Route get() = plan.routes[selected.coerceIn(0, plan.routes.lastIndex)]
    }
    data class Failed(val destination: Destination?, val error: AppError) : CarNavPhase
}

/** "Durak ekle": a category list near the route ahead, then its places. [forGuidance] = adding to a running session. */
data class StopPicker(
    val forGuidance: Boolean,
    val category: PlaceCategory? = null,
    val places: List<Place>? = null,
    val loading: Boolean = false,
    val error: AppError? = null,
)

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
    private val places: PlacesRepository? = null,
    settingsFlow: Flow<AppSettings> = flowOf(AppSettings()),
    savedPlacesRepo: SavedPlacesRepository? = null,
) {
    val settings: StateFlow<AppSettings> = settingsFlow.catch { emit(AppSettings()) }.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    val savedPlaces: StateFlow<List<SavedPlace>> =
        (savedPlacesRepo?.places ?: flowOf(emptyList())).catch { emit(emptyList()) }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _stopPicker = MutableStateFlow<StopPicker?>(null)
    val stopPicker: StateFlow<StopPicker?> = _stopPicker.asStateFlow()
    private var stopJob: Job? = null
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
    /** Increments with every search / clear; a result is applied only while its token is still the latest. */
    private var searchSeq = 0

    init {
        refresh()
    }

    fun refresh() {
        scope.launch {
            _keyConfigured.value = runCatching { secrets?.get(SecretKey.TOMTOM_API_KEY)?.isNotBlank() == true }.getOrDefault(false)
            _here.value = runCatching { location.current() }.getOrNull()
        }
    }

    /**
     * Editing the text drops results, errors and any search in flight: results always belong to the text in the field
     * (before, the previous query's results stayed under the new text until "Ara").
     */
    fun setQuery(text: String) {
        val cur = _search.value
        if (cur.query == text) return
        if (cur.results != null || cur.loading || cur.error != null) {
            searching?.cancel()
            searchSeq++
            _search.value = CarSearchState(query = text)
        } else {
            _search.update { it.copy(query = text) }
        }
    }

    /**
     * Keyboard input. Applied to the current query held here, never to a copy the screen read at its last
     * recomposition: two taps delivered before the screen recomposes (fast typing over Android Auto) both count.
     */
    fun appendQuery(text: String) {
        if (text.isEmpty()) return
        setQuery(_search.value.query + text)
    }

    /** Keyboard backspace on the current query (see [appendQuery]). */
    fun deleteLast() {
        val q = _search.value.query
        if (q.isNotEmpty()) setQuery(q.dropLast(1))
    }

    /**
     * Whether the guidance screen's corner media card is folded to a single play / pause button. Null = not chosen
     * yet: the screen then folds it when the host draws its own dock along an edge (Android Auto's own media controls
     * live there). Kept for the car session, so leaving and re-opening the map keeps the choice.
     */
    private val _mediaCardFolded = MutableStateFlow<Boolean?>(null)
    val mediaCardFolded: StateFlow<Boolean?> = _mediaCardFolded.asStateFlow()

    fun setMediaCardFolded(folded: Boolean) {
        _mediaCardFolded.value = folded
    }

    /**
     * Searches the current text; false when it is too short (nothing happens, the keyboard stays open). A newer search
     * or [clearSearch] wins over an older one still in flight: a slow answer for an old query is dropped, never shown.
     */
    fun runSearch(): Boolean {
        val repo = search ?: return false
        val q = normalizeQuery(_search.value.query)
        if (q.length < MIN_QUERY) return false
        searching?.cancel()
        val token = ++searchSeq
        _search.update { it.copy(loading = true, error = null, results = null) }
        searching = scope.launch {
            val near = _here.value ?: runCatching { location.current() }.getOrNull()?.also { _here.value = it }
            val r = repo.search(q, near)
            if (token != searchSeq) return@launch
            when (r) {
                is DataResult.Success -> _search.update { it.copy(results = r.data.distinctBy { x -> x.id }, loading = false) }
                is DataResult.Error -> _search.update { it.copy(results = null, loading = false, error = r.error) }
            }
        }
        return true
    }

    fun clearSearch() {
        searching?.cancel()
        searchSeq++
        _search.value = CarSearchState()
    }

    /** Voice search result: the recognised words become the query and are searched at once. */
    fun searchFor(text: String) {
        _search.update { it.copy(query = text) }
        runSearch()
    }

    /** Plans a route to [destination] and shows the preview (alternatives); never starts guidance by itself. */
    fun planTo(destination: Destination) = planTo(destination, emptyList())

    fun planTo(destination: Destination, stops: List<Destination>) {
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
            val req = RouteRequest(origin, destination.location, alternatives = 2, waypoints = stops.map { it.location }).withPreferences(settings.value)
            _phase.value = when (val r = repo.calculate(req)) {
                is DataResult.Success -> CarNavPhase.Preview(destination, r.data, stops = stops)
                is DataResult.Error -> CarNavPhase.Failed(destination, r.error)
            }
        }
    }

    fun selectRoute(index: Int) = _phase.update { p -> if (p is CarNavPhase.Preview && index in p.plan.routes.indices) p.copy(selected = index) else p }

    fun start() {
        val p = _phase.value as? CarNavPhase.Preview ?: return
        session?.start(p.destination, p.route, p.stops)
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
        if (_stopPicker.value != null) {
            closeStopPicker()
            return
        }
        planning?.cancel()
        _phase.value = CarNavPhase.Pick
    }

    // ---------------- Stops ("Durak ekle")

    fun openStopPicker() {
        _stopPicker.value = StopPicker(forGuidance = active.value != null)
    }

    fun closeStopPicker() {
        stopJob?.cancel()
        _stopPicker.value = null
    }

    /** Places of [category] around the route ~2 km ahead (guidance) or around the car (preview). */
    fun stopCategory(category: PlaceCategory) {
        val repo = places ?: return
        stopJob?.cancel()
        _stopPicker.update { it?.copy(category = category, places = null, loading = true, error = null) }
        stopJob = scope.launch {
            val s = active.value
            val center = when {
                s != null && s.progress != null -> RouteGeometry.pointAt(s.route, s.progress!!.alongMeters + AHEAD_M)
                else -> s?.position ?: _here.value ?: runCatching { location.current() }.getOrNull()
            }
            if (center == null) {
                _stopPicker.update { it?.copy(loading = false, error = AppError.LocationUnavailable) }
                return@launch
            }
            when (val r = repo.nearby(center, category, STOP_RADIUS_M)) {
                is DataResult.Success -> _stopPicker.update { it?.copy(loading = false, places = r.data.take(MAX_STOP_RESULTS)) }
                is DataResult.Error -> _stopPicker.update { it?.copy(loading = false, error = r.error, places = r.cached?.take(MAX_STOP_RESULTS)) }
            }
        }
    }

    fun stopCategoryBack() {
        stopJob?.cancel()
        _stopPicker.update { it?.copy(category = null, places = null, loading = false, error = null) }
    }

    /** Adds [stop]: to the running guidance (rerouted from the car) or to the previewed route (replanned). */
    fun addStop(stop: Destination) {
        val picker = _stopPicker.value
        closeStopPicker()
        val s = active.value
        if (s != null && (picker == null || picker.forGuidance)) {
            session?.addStop(stop)
            return
        }
        val p = _phase.value as? CarNavPhase.Preview ?: return
        planTo(p.destination, p.stops + stop)
    }

    fun removeStop(index: Int) {
        if (active.value != null) {
            session?.removeStop(index)
            return
        }
        val p = _phase.value as? CarNavPhase.Preview ?: return
        planTo(p.destination, p.stops.filterIndexed { i, _ -> i != index })
    }

    /** One level up inside the screen; null at the root. */
    val canGoBack: Boolean get() = _phase.value != CarNavPhase.Pick || _search.value.results != null || _stopPicker.value != null

    companion object {
        const val MIN_QUERY = 2

        /** Trimmed, inner whitespace collapsed ("  kadıköy   moda " → "kadıköy moda"). Case is kept (TomTom matches İ/ı itself). Pure. */
        fun normalizeQuery(text: String): String = text.trim().replace(WHITESPACE, " ")
        private val WHITESPACE = Regex("\\s+")

        const val AHEAD_M = 2_000.0
        const val STOP_RADIUS_M = 3_000
        const val MAX_STOP_RESULTS = 12
    }
}
