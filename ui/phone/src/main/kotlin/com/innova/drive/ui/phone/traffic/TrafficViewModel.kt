package com.innova.drive.ui.phone.traffic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.CoordinateText
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.safeRun
import com.innova.drive.ui.phone.common.toUiState
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TrafficMessage { SAVED_HOME, SAVED_WORK, REMOVED, NO_LOCATION, SAVE_FAILED }

/**
 * Keyless traffic for the phone: Ev / İş places (stored on the device) and the position used to centre Google
 * Maps' traffic layer. [detail] is the optional TomTom summary — null when no key is configured, so nothing
 * about keys is shown to a user who never entered one.
 */
data class TrafficUiState(
    val loaded: Boolean = false,
    val home: FavoriteLocation? = null,
    val work: FavoriteLocation? = null,
    val center: GeoPoint? = null,
    /** True once a position was asked for (so a null [center] means "no location", not "not yet"). */
    val located: Boolean = false,
    val detail: UiState<TrafficSummary>? = null,
    val busy: FavoriteKind? = null,
    val message: TrafficMessage? = null,
) {
    val hasPlaces: Boolean get() = home != null || work != null
    fun place(kind: FavoriteKind): FavoriteLocation? = if (kind == FavoriteKind.HOME) home else if (kind == FavoriteKind.WORK) work else null
}

/** Only the optional TomTom part may be hidden: no key → null (keyless view), anything else is shown. */
fun detailFor(result: UiState<TrafficSummary>): UiState<TrafficSummary>? =
    if (result is UiState.Failed && result.error is AppError.MissingApiKey) null else result

@HiltViewModel
class TrafficViewModel @Inject constructor(
    private val favorites: FavoriteLocationRepository,
    private val environment: PhoneEnvironment,
    private val traffic: TrafficRepository,
    private val secrets: SecretStore,
) : ViewModel() {

    private val local = MutableStateFlow(TrafficUiState())

    val state: StateFlow<TrafficUiState> = combine(
        local,
        favorites.favorites.catch { emit(emptyList()) },
    ) { l, list ->
        l.copy(
            loaded = true,
            home = list.firstOrNull { it.kind == FavoriteKind.HOME },
            work = list.firstOrNull { it.kind == FavoriteKind.WORK },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    private var refreshed = false

    fun refreshIfNeeded() {
        if (!refreshed) refresh(force = false)
    }

    /** Reads the position (for the map centre) and, only if a TomTom key exists, the optional detail. */
    fun refresh(force: Boolean = true) {
        refreshed = true
        viewModelScope.launch {
            val here = locationOrNull()
            local.update { it.copy(center = here ?: it.center, located = true) }
            val hasKey = runCatching { SecretKey.TOMTOM_API_KEY in secrets.observeConfigured().first() }.getOrDefault(false)
            if (!hasKey || here == null) {
                local.update { it.copy(detail = null) }
                return@launch
            }
            local.update { it.copy(detail = UiState.Loading) }
            val result = safeCall { traffic.summary(here, forceRefresh = force) }.toUiState()
            local.update { it.copy(detail = detailFor(result)) }
        }
    }

    /** Reads the position for the traffic map centre only (no traffic request). */
    fun locate() {
        viewModelScope.launch {
            val here = locationOrNull()
            local.update { it.copy(center = here ?: it.center, located = true) }
        }
    }

    fun saveCurrentLocation(kind: FavoriteKind) {
        if (local.value.busy != null) return
        local.update { it.copy(busy = kind, message = null) }
        viewModelScope.launch {
            val here = locationOrNull()
            val message = when {
                here == null -> TrafficMessage.NO_LOCATION
                safeRun { favorites.save(kind, here, local.value.place(kind)?.address) } -> savedMessage(kind)
                else -> TrafficMessage.SAVE_FAILED
            }
            local.update { it.copy(busy = null, message = message, center = here ?: it.center) }
        }
    }

    /** Saves "lat, lon" text (e.g. copied from Google Maps). Returns false (nothing saved) when invalid. */
    fun saveCoordinates(kind: FavoriteKind, text: String, note: String?): Boolean {
        val point = CoordinateText.parse(text) ?: return false
        viewModelScope.launch {
            val ok = safeRun { favorites.save(kind, point, note) }
            local.update { it.copy(message = if (ok) savedMessage(kind) else TrafficMessage.SAVE_FAILED) }
        }
        return true
    }

    fun remove(kind: FavoriteKind) {
        viewModelScope.launch {
            val ok = safeRun { favorites.remove(kind) }
            local.update { it.copy(message = if (ok) TrafficMessage.REMOVED else TrafficMessage.SAVE_FAILED) }
        }
    }

    fun messageShown() = local.update { it.copy(message = null) }

    private suspend fun locationOrNull(): GeoPoint? {
        val permitted = environment.isGranted(PhonePermission.FINE_LOCATION) || environment.isGranted(PhonePermission.COARSE_LOCATION)
        return if (permitted) runCatching { environment.currentLocation() }.getOrNull() else null
    }

    private fun savedMessage(kind: FavoriteKind) = if (kind == FavoriteKind.WORK) TrafficMessage.SAVED_WORK else TrafficMessage.SAVED_HOME
}
