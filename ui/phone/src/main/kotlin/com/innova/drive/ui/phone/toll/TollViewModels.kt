package com.innova.drive.ui.phone.toll

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollMotorway
import com.innova.drive.core.model.TollRepository
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollSavedRoute
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.dataOrNull
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.safeRun
import com.innova.drive.ui.phone.common.toUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/*
 * Phone "Geçiş ücreti": bridge/tunnel prices, saved routes (shown on the car "Geçiş ücreti" screen too) and a route
 * builder. Totals are computed by TollRepository.estimate with the default (daytime) price; time-banded crossings
 * (Avrasya Tüneli) show their night price next to it.
 */

/** A saved route with its current total. */
data class TollRouteSummary(
    val route: TollSavedRoute,
    /** Loading while computing; Failed(NoData) when nothing of the route exists in the current tariff. */
    val estimate: UiState<TollEstimate>,
)

data class TollUiState(
    val crossings: UiState<List<TollTariff>> = UiState.Loading,
    val routes: UiState<List<TollRouteSummary>> = UiState.Loading,
    /** Delete of a saved route failed (shown as a one-line banner). */
    val deleteFailed: Boolean = false,
)

/** Latest effective date among [tariffs] (the "Tarife: 01.07.2026" line). */
fun latestTariffDate(tariffs: List<TollTariff>): LocalDate? = tariffs.mapNotNull { it.effectiveDate }.maxOrNull()

@HiltViewModel
class TollViewModel @Inject constructor(
    private val repository: TollRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TollUiState())
    val state: StateFlow<TollUiState> = _state.asStateFlow()

    private var crossingsJob: Job? = null
    private var routesJob: Job? = null
    private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        loadCrossings(force = false)
        observeRoutes()
    }

    /** Re-reads prices (Avrasya refreshed from the operator) and recomputes every saved total. */
    fun refresh() {
        loaded = true
        loadCrossings(force = true)
        observeRoutes()
    }

    private fun loadCrossings(force: Boolean) {
        crossingsJob?.cancel()
        _state.update { it.copy(crossings = UiState.Loading) }
        crossingsJob = viewModelScope.launch {
            val result = safeCall { repository.crossings(forceRefresh = force) }.toUiState()
            _state.update { it.copy(crossings = result) }
        }
    }

    private fun observeRoutes() {
        routesJob?.cancel()
        routesJob = viewModelScope.launch {
            repository.savedRoutes
                .catch { _state.update { s -> s.copy(routes = UiState.Failed(AppError.Unknown("routes"))) } }
                .collect { routes ->
                    // Names first, totals as they are computed: the list never waits on the slowest route.
                    _state.update { s -> s.copy(routes = UiState.Ready(routes.map { TollRouteSummary(it, UiState.Loading) })) }
                    routes.forEach { route ->
                        val estimate = estimateOf(route.items)
                        _state.update { s ->
                            val current = (s.routes as? UiState.Ready)?.data ?: return@update s
                            s.copy(routes = UiState.Ready(current.map { if (it.route.id == route.id) it.copy(estimate = estimate) else it }))
                        }
                    }
                }
        }
    }

    private suspend fun estimateOf(items: List<TollRouteItem>): UiState<TollEstimate> =
        safeCall { repository.estimate(items, null) }.toUiState()

    fun delete(id: String) {
        viewModelScope.launch {
            val ok = safeRun { repository.deleteRoute(id) }
            _state.update { it.copy(deleteFailed = !ok) }
        }
    }

    fun dismissDeleteFailure() = _state.update { it.copy(deleteFailed = false) }
}

// ------------------------------------------------------------------ route builder

/** One element of the route being edited, with its own fare (null when the current tariff no longer lists it). */
data class TollBuilderItem(val key: Long, val item: TollRouteItem, val tariff: TollTariff?)

/** Full-screen pickers of the builder (motorway → entry → exit is one flow). */
sealed interface TollPicker {
    data object Crossing : TollPicker
    data object Motorway : TollPicker
    data class Entry(val motorway: TollMotorway, val entries: UiState<List<String>>) : TollPicker
    data class Exit(val motorway: TollMotorway, val entry: String, val exits: UiState<List<TollTariff>>) : TollPicker
}

data class TollRouteUiState(
    /** Null for a new route. */
    val routeId: String? = null,
    /** False while an existing route is being read. */
    val ready: Boolean = true,
    /** The route to edit no longer exists. */
    val missing: Boolean = false,
    val name: String = "",
    val items: List<TollBuilderItem> = emptyList(),
    /** Null when the route has no items. */
    val estimate: UiState<TollEstimate>? = null,
    val crossings: UiState<List<TollTariff>> = UiState.Loading,
    val motorways: UiState<List<TollMotorway>> = UiState.Loading,
    val picker: TollPicker? = null,
    val save: ActionState = ActionState.Idle,
    val delete: ActionState = ActionState.Idle,
) {
    val canSave: Boolean get() = ready && !missing && name.isNotBlank() && items.isNotEmpty() && save != ActionState.Running
}

@HiltViewModel
class TollRouteViewModel @Inject constructor(
    private val repository: TollRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val routeId: String? = savedState.get<String>(ARG_ID)?.takeIf { it.isNotBlank() }

    private val _state = MutableStateFlow(
        TollRouteUiState(routeId = routeId, ready = routeId == null, name = savedState.get<String>(KEY_NAME).orEmpty()),
    )
    val state: StateFlow<TollRouteUiState> = _state.asStateFlow()

    private var nextKey = 0L
    private var estimateJob: Job? = null
    private var pickerJob: Job? = null

    init {
        viewModelScope.launch {
            val crossings = safeCall { repository.crossings(false) }.toUiState()
            _state.update { it.copy(crossings = crossings) }
            if (routeId != null) loadRoute(routeId, crossings)
        }
    }

    private suspend fun loadRoute(id: String, crossings: UiState<List<TollTariff>>) {
        val route = runCatching { repository.savedRoutes.first() }.getOrNull()?.firstOrNull { it.id == id }
        if (route == null) {
            _state.update { it.copy(ready = true, missing = true) }
            return
        }
        val known = (crossings as? UiState.Ready)?.data.orEmpty()
        val items = route.items.map { item -> TollBuilderItem(nextKey++, item, resolve(item, known)) }
        _state.update {
            it.copy(ready = true, name = it.name.ifEmpty { route.name }, items = items)
        }
        recompute()
    }

    private suspend fun resolve(item: TollRouteItem, crossings: List<TollTariff>): TollTariff? = when (item) {
        is TollRouteItem.Crossing -> crossings.firstOrNull { it.id == item.crossingId }
        is TollRouteItem.Motorway -> safeCall { repository.fare(item.motorwayId, item.entry, item.exit) }.dataOrNull()
    }

    fun setName(name: String) {
        val trimmed = name.take(MAX_NAME)
        savedState[KEY_NAME] = trimmed
        _state.update { it.copy(name = trimmed, save = if (it.save is ActionState.Failed) ActionState.Idle else it.save) }
    }

    fun remove(key: Long) {
        _state.update { s -> s.copy(items = s.items.filterNot { it.key == key }) }
        recompute()
    }

    // ---------------- pickers

    fun openCrossingPicker() {
        _state.update { it.copy(picker = TollPicker.Crossing) }
        if (_state.value.crossings is UiState.Failed) retryCrossings()
    }

    fun retryCrossings() {
        viewModelScope.launch {
            _state.update { it.copy(crossings = UiState.Loading) }
            val crossings = safeCall { repository.crossings(false) }.toUiState()
            _state.update { it.copy(crossings = crossings) }
        }
    }

    fun openMotorwayPicker() {
        _state.update { it.copy(picker = TollPicker.Motorway) }
        if (_state.value.motorways !is UiState.Ready) loadMotorways()
    }

    fun loadMotorways() {
        viewModelScope.launch {
            _state.update { it.copy(motorways = UiState.Loading) }
            val motorways = safeCall { repository.motorways() }.toUiState()
            _state.update { it.copy(motorways = motorways) }
        }
    }

    fun pickCrossing(tariff: TollTariff) {
        addItem(TollRouteItem.Crossing(tariff.id), tariff)
    }

    fun pickMotorway(motorway: TollMotorway) {
        pickerJob?.cancel()
        _state.update { it.copy(picker = TollPicker.Entry(motorway, UiState.Loading)) }
        pickerJob = viewModelScope.launch {
            val entries = safeCall { repository.entries(motorway.id) }.toUiState()
            _state.update { s -> if (s.picker is TollPicker.Entry && s.picker.motorway == motorway) s.copy(picker = TollPicker.Entry(motorway, entries)) else s }
        }
    }

    fun pickEntry(entry: String) {
        val motorway = (_state.value.picker as? TollPicker.Entry)?.motorway ?: (_state.value.picker as? TollPicker.Exit)?.motorway ?: return
        pickerJob?.cancel()
        _state.update { it.copy(picker = TollPicker.Exit(motorway, entry, UiState.Loading)) }
        pickerJob = viewModelScope.launch {
            val exits = safeCall { repository.exits(motorway.id, entry) }.toUiState()
            _state.update { s ->
                val p = s.picker
                if (p is TollPicker.Exit && p.motorway == motorway && p.entry == entry) s.copy(picker = p.copy(exits = exits)) else s
            }
        }
    }

    fun pickExit(fare: TollTariff) {
        val p = _state.value.picker as? TollPicker.Exit ?: return
        val exit = fare.exit ?: return
        addItem(TollRouteItem.Motorway(p.motorway.id, p.entry, exit), fare)
    }

    /** One step back inside the picker flow; closes it from the first step. */
    fun pickerBack() {
        when (val p = _state.value.picker) {
            is TollPicker.Exit -> pickMotorway(p.motorway)
            is TollPicker.Entry -> {
                pickerJob?.cancel()
                _state.update { it.copy(picker = TollPicker.Motorway) }
            }
            else -> closePicker()
        }
    }

    /** Retries the current picker step after an error. */
    fun retryPicker() {
        when (val p = _state.value.picker) {
            is TollPicker.Entry -> pickMotorway(p.motorway)
            is TollPicker.Exit -> pickEntry(p.entry)
            TollPicker.Motorway -> loadMotorways()
            TollPicker.Crossing -> retryCrossings()
            null -> Unit
        }
    }

    fun closePicker() {
        pickerJob?.cancel()
        _state.update { it.copy(picker = null) }
    }

    private fun addItem(item: TollRouteItem, tariff: TollTariff) {
        pickerJob?.cancel()
        _state.update { s -> s.copy(items = s.items + TollBuilderItem(nextKey++, item, tariff), picker = null) }
        recompute()
    }

    fun retryEstimate() = recompute()

    fun dismissActionError() = _state.update {
        it.copy(
            save = if (it.save is ActionState.Failed) ActionState.Idle else it.save,
            delete = if (it.delete is ActionState.Failed) ActionState.Idle else it.delete,
        )
    }

    private fun recompute() {
        estimateJob?.cancel()
        val items = _state.value.items.map { it.item }
        if (items.isEmpty()) {
            _state.update { it.copy(estimate = null) }
            return
        }
        _state.update { it.copy(estimate = UiState.Loading) }
        estimateJob = viewModelScope.launch {
            val estimate = safeCall { repository.estimate(items, null) }.toUiState()
            _state.update { it.copy(estimate = estimate) }
        }
    }

    // ---------------- save / delete

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(save = ActionState.Running) }
        viewModelScope.launch {
            val route = TollSavedRoute(routeId ?: UUID.randomUUID().toString(), s.name.trim(), s.items.map { it.item })
            val ok = safeRun { repository.saveRoute(route) }
            _state.update { it.copy(save = if (ok) ActionState.Done else ActionState.Failed(AppError.Unknown("save"))) }
        }
    }

    fun deleteRoute() {
        val id = routeId ?: return
        _state.update { it.copy(delete = ActionState.Running) }
        viewModelScope.launch {
            val ok = safeRun { repository.deleteRoute(id) }
            _state.update { it.copy(delete = if (ok) ActionState.Done else ActionState.Failed(AppError.Unknown("delete"))) }
        }
    }

    companion object {
        /** Navigation argument: id of the saved route to edit (absent for a new route). */
        const val ARG_ID = "id"
        private const val KEY_NAME = "toll_route_name"
        const val MAX_NAME = 40
    }
}

/** Saved routes are reported as "outdated" when any item is missing from the current tariff. */
fun TollEstimate.isOutdated(): Boolean = unresolved.isNotEmpty()
