package com.innova.drive.ui.phone.earthquake

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.toUiState
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Duration
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Bounds of the alert threshold controls. */
object EarthquakeLimits {
    const val MAG_MIN = 3.0
    const val MAG_MAX = 7.0
    const val MAG_STEP = 0.5
    const val DIST_MIN = 50.0
    const val DIST_MAX = 1000.0
    const val DIST_STEP = 50.0

    fun magnitude(v: Double): Double = ((v.coerceIn(MAG_MIN, MAG_MAX)) * 2).roundToInt() / 2.0
    fun distance(v: Double): Double = ((v.coerceIn(DIST_MIN, DIST_MAX)) / DIST_STEP).roundToInt() * DIST_STEP

    /** List filter chips: all, M ≥ 3, M ≥ 4. */
    val filters: List<Double> = listOf(0.0, 3.0, 4.0)
}

data class EarthquakeUiState(
    val feed: UiState<EarthquakeFeed> = UiState.Loading,
    /** List filter (local only). */
    val minMagnitudeFilter: Double = 0.0,
    /** null until settings are read. */
    val settings: AppSettings? = null,
    val notificationsApply: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val hasLocationPermission: Boolean = true,
    /** The system permission dialog was shown once; afterwards only system settings can help. */
    val notificationPermissionRequested: Boolean = false,
) {
    val visibleEvents: List<Earthquake>
        get() = (feed as? UiState.Ready)?.data?.events?.filter { it.magnitude >= minMagnitudeFilter }.orEmpty()

    /** Alerts are on but the phone will not show them. */
    val notificationsBlocked: Boolean get() = settings?.earthquakeAlertsEnabled == true && notificationsApply && !notificationsEnabled
}

@HiltViewModel
class EarthquakeViewModel @Inject constructor(
    private val repository: EarthquakeRepository,
    private val settingsRepository: SettingsRepository,
    private val environment: PhoneEnvironment,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val local = MutableStateFlow(
        EarthquakeUiState(minMagnitudeFilter = savedState.get<Double>(KEY_FILTER) ?: 0.0).withPlatform(),
    )

    val state: StateFlow<EarthquakeUiState> = combine(local, settingsRepository.settings.map<AppSettings, AppSettings?> { it }.catch { emit(null) }) { l, s ->
        l.copy(settings = s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    private var job: Job? = null
    private var loaded = false

    private fun EarthquakeUiState.withPlatform() = copy(
        notificationsApply = environment.applies(PhonePermission.NOTIFICATIONS),
        notificationsEnabled = environment.notificationsEnabled(),
        hasLocationPermission = environment.isGranted(PhonePermission.FINE_LOCATION) || environment.isGranted(PhonePermission.COARSE_LOCATION),
    )

    fun loadIfNeeded() {
        if (!loaded) refresh(force = false)
    }

    fun refresh(force: Boolean = true) {
        loaded = true
        job?.cancel()
        local.update { it.copy(feed = UiState.Loading).withPlatform() }
        job = viewModelScope.launch {
            // Location only sharpens distances; it is never sent to AFAD/Kandilli.
            val here = if (local.value.hasLocationPermission) runCatching { environment.currentLocation() }.getOrNull() else null
            val result = safeCall { repository.recent(near = here, window = Duration.ofHours(24), minMagnitude = 0.0, forceRefresh = force) }
            local.update { it.copy(feed = result.toUiState()) }
        }
    }

    /** Re-reads permission/notification state (on resume and after the permission dialog). */
    fun refreshPlatform() = local.update { it.withPlatform() }

    fun onNotificationPermissionResult() = local.update { it.copy(notificationPermissionRequested = true).withPlatform() }

    fun setFilter(min: Double) {
        savedState[KEY_FILTER] = min
        local.update { it.copy(minMagnitudeFilter = min) }
    }

    fun setAlertsEnabled(enabled: Boolean) = update { it.copy(earthquakeAlertsEnabled = enabled) }
    fun changeMinMagnitude(delta: Double) = update { it.copy(earthquakeMinMagnitude = EarthquakeLimits.magnitude(it.earthquakeMinMagnitude + delta)) }
    fun changeMaxDistance(delta: Double) = update { it.copy(earthquakeMaxDistanceKm = EarthquakeLimits.distance(it.earthquakeMaxDistanceKm + delta)) }

    private fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { runCatching { settingsRepository.update(transform) } }
    }

    private companion object { const val KEY_FILTER = "quake_filter" }
}
