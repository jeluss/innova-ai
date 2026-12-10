package com.innova.drive.ui.car.state

import android.os.SystemClock
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.CarUiLocationSource
import com.innova.drive.ui.car.NoFavoriteLocations
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Waze's official embeddable Live Map (https://developers.google.com/waze/iframe): live traffic without any key.
 * Only `https://embed.waze.com/…/iframe` documents are ever shown; every other top-level navigation is refused.
 * Guidelines of that page: Waze is never associated with a non-Waze map and no Waze branding is used elsewhere.
 */
object WazeEmbed {
    const val HOST = "embed.waze.com"

    /** City-scale view: the surrounding main roads with their traffic colours. */
    const val DEFAULT_ZOOM = 13

    /** Re-centre only after moving this far from the shown centre (each re-centre reloads the page). */
    const val RECENTER_METERS = 1_000.0

    /** ...and not more often than this, so a fast drive does not reload the page every few seconds. */
    const val RECENTER_MIN_INTERVAL_MS = 60_000L

    /** Turkish UI of the embed; zoom is clamped to the documented 3…17. No pin: the centre is not a live position. */
    fun url(center: GeoPoint, zoom: Int = DEFAULT_ZOOM): String =
        String.format(Locale.US, "https://%s/tr/iframe?zoom=%d&lat=%.5f&lon=%.5f", HOST, zoom.coerceIn(3, 17), center.latitude, center.longitude)

    /** Whether a top-level document at [url] may be shown: https on embed.waze.com, nothing else. */
    fun isAllowedPage(url: String?): Boolean {
        if (url == null) return false
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && uri.host.equals(HOST, ignoreCase = true)
    }

    /** Sub-frames of the embed (Waze's own widgets) may load over https only; app schemes never. */
    fun isAllowedSubFrame(url: String?): Boolean = url != null && url.startsWith("https://", ignoreCase = true)

    /** Pure re-centre rule: moved more than [RECENTER_METERS] and the last re-centre is at least the interval ago. */
    fun shouldRecenter(shown: GeoPoint?, shownAtMs: Long, fix: GeoPoint, nowMs: Long): Boolean =
        shown == null || (shown.distanceTo(fix) > RECENTER_METERS && nowMs - shownAtMs >= RECENTER_MIN_INTERVAL_MS)
}

/**
 * Trafik section: map centre for the Waze Live Map and the saved Ev / İş places. The centre follows the position
 * only while the map is on screen ([follow]) and only in coarse, debounced steps (see [WazeEmbed.shouldRecenter]).
 */
class TrafficMapState(
    private val scope: CoroutineScope,
    private val location: CarUiLocationSource,
    favoriteLocations: FavoriteLocationRepository = NoFavoriteLocations,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private val _center = MutableStateFlow<UiState<GeoPoint>>(UiState.Loading)

    /** Map centre; Failed(LocationUnavailable) when no fix could be obtained. */
    val center: StateFlow<UiState<GeoPoint>> = _center.asStateFlow()

    /** Saved Ev / İş places; empty when none (or the store failed). */
    val favorites: StateFlow<List<FavoriteLocation>> = favoriteLocations.favorites
        .catch { emit(emptyList()) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _reloadToken = MutableStateFlow(0)

    /** Incremented by [recenter] so the map reloads even when the centre did not change (the user panned away). */
    val reloadToken: StateFlow<Int> = _reloadToken.asStateFlow()

    private var shownAt = 0L
    private var locateJob: Job? = null

    /** Suspends while the map is visible: first fix, then coarse re-centring on position updates. */
    suspend fun follow() {
        if (_center.value !is UiState.Ready) locate()
        location.updates.collect { fix -> if (fix != null) offer(fix) }
    }

    /** A new position fix: re-centres only when [WazeEmbed.shouldRecenter] says so. */
    fun offer(fix: GeoPoint) {
        val shown = (_center.value as? UiState.Ready)?.data
        val now = clock()
        if (WazeEmbed.shouldRecenter(shown, shownAt, fix, now)) show(fix, now)
    }

    /** "Konumuma dön": centre on the current fix now (the user asked; no debounce). */
    fun recenter() {
        locateJob?.cancel()
        locateJob = scope.launch {
            val here = location.current()
            if (here != null) {
                show(here, clock())
                _reloadToken.value += 1
            } else if (_center.value !is UiState.Ready) {
                _center.value = NoLocation
            }
        }
    }

    /** Retry after a location failure. */
    fun retry() {
        locateJob?.cancel()
        locateJob = scope.launch { locate() }
    }

    private suspend fun locate() {
        if (_center.value !is UiState.Ready) _center.value = UiState.Loading
        val here = location.current()
        if (here != null) show(here, clock()) else if (_center.value !is UiState.Ready) _center.value = NoLocation
    }

    private fun show(point: GeoPoint, at: Long) {
        shownAt = at
        _center.value = UiState.Ready(point)
    }
}
