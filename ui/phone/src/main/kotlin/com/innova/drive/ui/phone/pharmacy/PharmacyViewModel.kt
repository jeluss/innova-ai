package com.innova.drive.ui.phone.pharmacy

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.map
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.toUiState
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which list the user is looking at. Survives process death through [SavedStateHandle]. */
sealed interface PharmacyMode {
    /** Province from the current location; falls back to OSM when the province has no duty source. */
    data object Auto : PharmacyMode

    /** A covered province chosen by the user (plate code). */
    data class Province(val plateCode: Int) : PharmacyMode

    /** Every OSM pharmacy nearby, duty status unknown. */
    data object Osm : PharmacyMode

    fun key(): String = when (this) {
        Auto -> "auto"
        Osm -> "osm"
        is Province -> "p$plateCode"
    }

    companion object {
        fun fromKey(key: String?): PharmacyMode = when {
            key == "osm" -> Osm
            key != null && key.startsWith("p") -> key.drop(1).toIntOrNull()?.let { Province(it) } ?: Auto
            else -> Auto
        }
    }
}

/** Why a list without duty information is shown. */
enum class FallbackReason {
    /** The current province has no verified on-duty source. */
    PROVINCE_NOT_COVERED,

    /** The province of the current location could not be determined. */
    PROVINCE_UNKNOWN,

    /** The user chose "all nearby pharmacies". */
    USER_CHOSE_OSM,
}

data class PharmacyList(
    /** Non-null when the list is an official on-duty roster. */
    val onDuty: OnDutyPharmacies?,
    val pharmacies: List<Pharmacy>,
    val fallback: FallbackReason?,
)

data class PharmacyUiState(
    val mode: PharmacyMode = PharmacyMode.Auto,
    val coverage: List<PharmacyCoverage> = emptyList(),
    val content: UiState<PharmacyList> = UiState.Loading,
    /** False when no location permission was granted (province lists still work). */
    val hasLocationPermission: Boolean = true,
)

@HiltViewModel
class PharmacyViewModel @Inject constructor(
    private val repository: PharmacyRepository,
    private val environment: PhoneEnvironment,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PharmacyUiState(
            mode = PharmacyMode.fromKey(savedState[KEY_MODE]),
            coverage = runCatching { repository.coverage }.getOrDefault(emptyList()),
        ),
    )
    val state: StateFlow<PharmacyUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var loaded = false

    fun loadIfNeeded() {
        if (!loaded) refresh(force = false)
    }

    fun select(mode: PharmacyMode) {
        if (mode == _state.value.mode && loaded) return
        savedState[KEY_MODE] = mode.key()
        _state.update { it.copy(mode = mode) }
        refresh(force = false)
    }

    /** Cancels any running load so an older answer can never overwrite a newer one. */
    fun refresh(force: Boolean = true) {
        loaded = true
        job?.cancel()
        val mode = _state.value.mode
        _state.update { it.copy(content = UiState.Loading) }
        job = viewModelScope.launch {
            val permitted = environment.isGranted(PhonePermission.FINE_LOCATION) || environment.isGranted(PhonePermission.COARSE_LOCATION)
            _state.update { it.copy(hasLocationPermission = permitted) }
            val here = if (permitted) runCatching { environment.currentLocation() }.getOrNull() else null
            val content = when (mode) {
                is PharmacyMode.Province -> safeCall { repository.onDutyInProvince(mode.plateCode, here, force) }
                    .map { PharmacyList(it, it.pharmacies, null) }.toUiState()
                PharmacyMode.Osm -> if (here == null) missingLocation(permitted) else osm(here, force, FallbackReason.USER_CHOSE_OSM)
                PharmacyMode.Auto -> if (here == null) missingLocation(permitted) else auto(here, force)
            }
            _state.update { it.copy(content = content) }
        }
    }

    private fun missingLocation(permitted: Boolean): UiState<PharmacyList> = UiState.Failed(
        if (permitted) AppError.LocationUnavailable else AppError.PermissionDenied(PhonePermission.FINE_LOCATION.manifestName),
    )

    private suspend fun auto(here: GeoPoint, force: Boolean): UiState<PharmacyList> {
        val duty = safeCall { repository.onDutyNear(here, force) }
        if (duty is DataResult.Error && duty.cached == null) {
            val reason = when (duty.error) {
                is AppError.Unsupported -> FallbackReason.PROVINCE_NOT_COVERED
                AppError.LocationUnavailable -> FallbackReason.PROVINCE_UNKNOWN
                else -> null
            }
            // Only "no duty source here" falls back to OSM; network errors are shown as they are.
            if (reason != null) return osm(here, force, reason)
        }
        return duty.map { PharmacyList(it, it.pharmacies, null) }.toUiState()
    }

    private suspend fun osm(here: GeoPoint, force: Boolean, reason: FallbackReason): UiState<PharmacyList> =
        safeCall { repository.nearbyDutyUnknown(here, forceRefresh = force) }
            .map { PharmacyList(null, it, reason) }
            .toUiState()

    private companion object { const val KEY_MODE = "pharmacy_mode" }
}
