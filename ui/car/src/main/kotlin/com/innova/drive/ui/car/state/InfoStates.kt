package com.innova.drive.ui.car.state

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitRepository
import com.innova.drive.core.model.SpeedLimitStatus
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.CarUiLocationSource
import java.time.Duration
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ---------------- Nöbetçi eczane ----------------

/**
 * What the pharmacy screen shows. [onDuty] = the list comes from an official provincial on-duty source; otherwise
 * it is the OSM fallback where every entry is "Eczane (nöbet durumu bilinmiyor)". [dutyError] explains why the
 * on-duty list is not shown (null when it is shown, or when the province simply has no source).
 */
data class PharmacyList(
    val pharmacies: List<Pharmacy>,
    val onDuty: Boolean,
    val coverage: PharmacyCoverage?,
    val dutyDate: LocalDate?,
    val dutyError: AppError?,
    /** True when the province has no on-duty source (AppError.Unsupported from the repository). */
    val noDutySourceHere: Boolean = false,
)

class PharmacyScreenState(
    private val scope: CoroutineScope,
    private val repository: PharmacyRepository?,
    private val location: CarUiLocationSource,
) {
    private val _state = MutableStateFlow<UiState<PharmacyList>>(UiState.Loading)
    val state: StateFlow<UiState<PharmacyList>> = _state.asStateFlow()

    private var job: Job? = null

    init {
        load(force = false)
    }

    fun refresh() = load(force = true)

    private fun load(force: Boolean) {
        job?.cancel()
        job = scope.launch {
            if (!force || _state.value !is UiState.Ready) _state.value = UiState.Loading
            val repo = repository
            if (repo == null) {
                _state.value = UiState.Failed(AppError.Unsupported("pharmacy"))
                return@launch
            }
            val here = location.current()
            if (here == null) {
                _state.value = NoLocation
                return@launch
            }
            val duty = repo.onDutyNear(here, force)
            val onDutyData = when (duty) {
                is DataResult.Success -> duty.data
                is DataResult.Error -> duty.cached
            }
            if (onDutyData != null && onDutyData.pharmacies.isNotEmpty()) {
                val stale = (duty as? DataResult.Error)?.error
                val prov = when (duty) {
                    is DataResult.Success -> duty.provenance
                    is DataResult.Error -> duty.cachedProvenance
                }
                _state.value = UiState.Ready(
                    PharmacyList(onDutyData.pharmacies, onDuty = true, coverage = onDutyData.coverage, dutyDate = onDutyData.dutyDate, dutyError = null),
                    prov,
                    staleError = stale,
                )
                return@launch
            }
            // No (usable) on-duty list → honest OSM fallback, labelled "nöbet durumu bilinmiyor".
            val dutyError = (duty as? DataResult.Error)?.error ?: AppError.NoData
            val unsupported = dutyError is AppError.Unsupported
            val fallback = repo.nearbyDutyUnknown(here, forceRefresh = force).toUiState()
            _state.value = when (fallback) {
                is UiState.Ready -> UiState.Ready(
                    PharmacyList(
                        fallback.data, onDuty = false, coverage = null, dutyDate = null,
                        dutyError = if (unsupported) null else dutyError, noDutySourceHere = unsupported,
                    ),
                    fallback.provenance,
                    fallback.staleError,
                )
                is UiState.Failed -> UiState.Failed(if (unsupported) fallback.error else dutyError)
                UiState.Loading -> UiState.Loading
            }
        }
    }
}

// ---------------- Depremler ----------------

enum class QuakeFilter { ALL, NEARBY, SIGNIFICANT }

class EarthquakeScreenState(
    private val scope: CoroutineScope,
    private val repository: EarthquakeRepository?,
    private val location: CarUiLocationSource,
    settings: Flow<AppSettings>,
) {
    private val _feed = MutableStateFlow<UiState<EarthquakeFeed>>(UiState.Loading)
    val feed: StateFlow<UiState<EarthquakeFeed>> = _feed.asStateFlow()

    private val _filter = MutableStateFlow(QuakeFilter.ALL)
    val filter: StateFlow<QuakeFilter> = _filter.asStateFlow()

    /** Thresholds from the phone settings (same as the alert notifications). */
    val minMagnitude: StateFlow<Double> = settings.map { it.earthquakeMinMagnitude }.stateIn(scope, SharingStarted.Eagerly, AppSettings().earthquakeMinMagnitude)
    val maxDistanceKm: StateFlow<Double> = settings.map { it.earthquakeMaxDistanceKm }.stateIn(scope, SharingStarted.Eagerly, AppSettings().earthquakeMaxDistanceKm)

    private var job: Job? = null

    init {
        load(force = false)
    }

    fun setFilter(f: QuakeFilter) {
        _filter.value = f
    }

    fun refresh() = load(force = true)

    private fun load(force: Boolean) {
        job?.cancel()
        job = scope.launch {
            if (!force || _feed.value !is UiState.Ready) _feed.value = UiState.Loading
            val repo = repository
            if (repo == null) {
                _feed.value = UiState.Failed(AppError.Unsupported("earthquake"))
                return@launch
            }
            // The position is only used locally for distances (never sent to the agencies); null is fine.
            val here = location.current()
            _feed.value = repo.recent(here, Duration.ofHours(24), minMagnitude = 0.0, forceRefresh = force).toUiState()
        }
    }
}

/** Events visible under [filter] (pure). NEARBY needs a known distance; unknown distance never counts as near. */
fun filterQuakes(events: List<Earthquake>, filter: QuakeFilter, minMagnitude: Double, maxDistanceKm: Double): List<Earthquake> = when (filter) {
    QuakeFilter.ALL -> events
    QuakeFilter.NEARBY -> events.filter { e -> e.distanceKm?.let { it <= maxDistanceKm } == true }
    QuakeFilter.SIGNIFICANT -> events.filter { it.magnitude >= minMagnitude - 1e-9 }
}

/** AFAD and Kandilli reports of the same event when both exist and their magnitudes differ (≥ 0.05). */
fun differingMagnitudes(event: Earthquake): Pair<EarthquakeReport, EarthquakeReport>? {
    val afad = event.reports.firstOrNull { it.source == EarthquakeSource.AFAD } ?: return null
    val kandilli = event.reports.firstOrNull { it.source == EarthquakeSource.KANDILLI } ?: return null
    return if (abs(afad.magnitude - kandilli.magnitude) >= 0.05) afad to kandilli else null
}

/** Kandilli "İlksel" (first automatic/manual solution, may be revised) → provisional. Case/locale tolerant. */
fun isProvisional(report: EarthquakeReport): Boolean {
    if (report.source != EarthquakeSource.KANDILLI) return false
    val s = report.solutionStatus ?: return false
    return s.lowercase(Locale.ROOT).replace("i̇", "i").replace('ı', 'i').contains("ilksel")
}

/** The event's headline values are provisional when its primary report is a Kandilli "İlksel" solution. */
fun isProvisional(event: Earthquake): Boolean =
    event.reports.firstOrNull { it.source == event.primary }?.let(::isProvisional) == true

// ---------------- Hız sınırı ----------------

/** What the dashboard may show: a limit value and whether it is a legal default. Deliberately has no camera data. */
data class SpeedSign(val kmh: Int, val legalDefault: Boolean)

/** Only an OK reading with a plausible value becomes a sign; everything else shows nothing (never a guess). */
fun SpeedLimitReading.toSpeedSign(): SpeedSign? {
    if (status != SpeedLimitStatus.OK) return null
    val l = limit ?: return null
    if (l.kmh !in 5..150) return null
    return SpeedSign(l.kmh, legalDefault = l.kind == SpeedLimitKind.LEGAL_DEFAULT || l.kind == SpeedLimitKind.OSM_TAGGED_LEGAL_DEFAULT)
}

/**
 * Speed-limit sign for the driving dashboard. Collect [signs] only while the dashboard is visible: the repository
 * then follows the location (throttled) and stops when collection stops. Speed cameras returned by the repository
 * are dropped here and never reach the UI (Karayolları Trafik Yönetmeliği md. 101).
 */
class SpeedLimitState(
    private val repository: SpeedLimitRepository?,
    private val settings: Flow<AppSettings>,
    /** When given, one stream is shared by every screen (the stabiliser and the last value survive screen changes). */
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
) {
    /**
     * Shared stream: Home, the status row and the dashboard all read the same value. Switching screens or layouts no
     * longer restarts the lookup (which blanked the sign and dropped the confirmed value); the stream stops 30 s after
     * the last screen showing it is gone.
     */
    private val shared: Flow<SpeedSign?> by lazy {
        val s = scope ?: return@lazy raw()
        raw().stateIn(s, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(30_000), null)
    }

    fun signs(): Flow<SpeedSign?> = shared

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun raw(): Flow<SpeedSign?> = settings
        .map { it.speedLimitEnabled }
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            val repo = repository
            if (!enabled || repo == null) {
                flowOf(null)
            } else {
                // The repository stabilises the stream (short failures keep the confirmed value of the same road);
                // errors without a confirmed value → no sign rather than a possibly wrong one.
                repo.observeCurrentLocation()
                    .map { r -> (r as? DataResult.Success)?.data?.toSpeedSign() }
                    .onStart { emit(null) }
                    .distinctUntilChanged()
            }
        }
        .catch { emit(null) }
}
