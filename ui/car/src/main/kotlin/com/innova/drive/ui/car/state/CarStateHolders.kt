package com.innova.drive.ui.car.state

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.SafetyState
import com.innova.drive.ui.car.CarUiDeps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * All screen state holders of one car-UI session. Created once per [com.innova.drive.ui.car.InnovaCarRoot]
 * and kept while the user switches sections, so lists are not re-fetched on every tab change.
 * Holders are created lazily on first use.
 */
@Stable
class CarStateHolders(private val scope: CoroutineScope, val deps: CarUiDeps) {
    val settings: StateFlow<AppSettings> = deps.settings.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    val safety: StateFlow<SafetyState> get() = deps.safety.state

    val home by lazy { HomeScreenState(scope, deps.fuel, deps.location, deps.settings.settings) }
    val weather by lazy { WeatherScreenState(scope, deps.weather, deps.traffic, deps.location, deps.favorites) }
    val fuel by lazy { FuelScreenState(scope, deps.fuel, deps.location, deps.settings.settings) }
    val places by lazy { PlacesScreenState(scope, deps.places, deps.location) }
    val trip by lazy { TripScreenState(scope, deps.trip, deps.location, deps.settings) }
    val settingsScreen by lazy { SettingsScreenState(scope, deps.settings) }
    val radio by lazy { RadioScreenState(scope, deps.radio) }
    val tv by lazy { TvScreenState(scope, deps.tv) }
    val youtube by lazy { YouTubeScreenState(scope, deps.youtube) }
    val local by lazy { LocalMediaScreenState(scope, deps.localMedia) }
    val spotify by lazy { SpotifyScreenState(scope, deps.spotify, deps.externalMedia) }
    val pharmacy by lazy { PharmacyScreenState(scope, deps.pharmacy, deps.location) }
    val earthquakes by lazy { EarthquakeScreenState(scope, deps.earthquakes, deps.location, deps.settings.settings) }
    val speedLimit by lazy { SpeedLimitState(deps.speedLimit, deps.settings.settings) }
    val browser by lazy { BrowserScreenState(scope, deps.bookmarks) }
}

/**
 * Car sections. [railPriority]: when the screen is too short for every rail item at 76 dp, the lowest priorities
 * leave the rail first (they stay reachable from the Home tiles). Settings is kept so it is never lost.
 */
enum class CarSection(val railPriority: Int) {
    HOME(0), MEDIA(1), FUEL(2), TRIP(6), WEATHER(4), PLACES(5), PHARMACY(7), EARTHQUAKE(8), SETTINGS(3);

    companion object {
        /** Rail order (top → bottom). */
        val railOrder: List<CarSection> = listOf(HOME, MEDIA, FUEL, TRIP, WEATHER, PLACES, PHARMACY, EARTHQUAKE, SETTINGS)

        /** The [capacity] highest-priority sections, in rail order (pure, unit tested). */
        fun railFor(capacity: Int): List<CarSection> {
            val keep = entries.sortedBy { it.railPriority }.take(capacity.coerceIn(1, entries.size)).toSet()
            return railOrder.filter { it in keep }
        }
    }
}

enum class MediaTab { RADIO, SPOTIFY, LOCAL, TV, YOUTUBE, BROWSER }

/** In-memory navigation of the car UI (no back stack beyond one sub-level per section). */
@Stable
class CarNavState(initialSection: CarSection = CarSection.HOME, initialTab: MediaTab = MediaTab.RADIO) {
    var section by mutableStateOf(initialSection)
    var mediaTab by mutableStateOf(initialTab)
    var nowPlayingOpen by mutableStateOf(false)

    fun open(target: CarSection) {
        section = target
        if (target != CarSection.MEDIA) nowPlayingOpen = false
    }

    fun openMedia(tab: MediaTab) {
        section = CarSection.MEDIA
        mediaTab = tab
        nowPlayingOpen = false
    }

    fun openNowPlaying() {
        section = CarSection.MEDIA
        nowPlayingOpen = true
    }
}
