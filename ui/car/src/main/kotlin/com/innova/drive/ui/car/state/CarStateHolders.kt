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
    /** Other apps' media sessions (Spotify without a client id); shared by Home and the Spotify tab. */
    val externalMedia by lazy { ExternalMediaState(scope, deps.externalMedia) }
    val spotify by lazy { SpotifyScreenState(scope, deps.spotify, deps.externalMedia, externalMedia) }
    val pharmacy by lazy { PharmacyScreenState(scope, deps.pharmacy, deps.location) }
    val earthquakes by lazy { EarthquakeScreenState(scope, deps.earthquakes, deps.location, deps.settings.settings) }
    val speedLimit by lazy { SpeedLimitState(deps.speedLimit, deps.settings.settings, scope) }
    val trafficMap by lazy { TrafficMapState(scope, deps.location, deps.favorites) }
    val browser by lazy { BrowserScreenState(scope, deps.bookmarks) }
    /** TomTom navigation (planning here, guidance in the shared session). */
    val navigation by lazy {
        NavScreenState(
            scope, deps.navigation, deps.navSession, deps.placeSearch, deps.secrets, deps.location, deps.favorites,
            places = deps.places, settingsFlow = deps.settings.settings, savedPlacesRepo = deps.savedPlaces,
        )
    }

    /** Full-screen YouTube (m.youtube.com without address bar). Own session, no bookmarks; park-only like video. */
    val youtubeKiosk by lazy { BrowserScreenState(scope, InMemoryBookmarkStore(emptyList()), home = BrowserDefaults.YOUTUBE_HOME) }
}

/**
 * Car sections. [railPriority]: when the screen is too short for every rail item at 76 dp, the lowest priorities
 * leave the rail first (they stay reachable from the "Tümü" slot and Home tiles). Navigation, media and Trip stay.
 * Sections outside [railOrder] (Trafik) are reached from Home only and show a back arrow to Home.
 */
enum class CarSection(val railPriority: Int) {
    HOME(0), NAV(1), MEDIA(2), FUEL(4), TRIP(3), WEATHER(6), PLACES(7), PHARMACY(8), EARTHQUAKE(9), SETTINGS(5), TRAFFIC(Int.MAX_VALUE);

    companion object {
        /** Rail order (top → bottom). */
        val railOrder: List<CarSection> = listOf(HOME, NAV, MEDIA, TRIP, FUEL, WEATHER, PLACES, PHARMACY, EARTHQUAKE, SETTINGS)

        /** The [capacity] highest-priority sections, in rail order (pure, unit tested). */
        fun railFor(capacity: Int): List<CarSection> {
            val keep = railOrder.sortedBy { it.railPriority }.take(capacity.coerceIn(1, railOrder.size)).toSet()
            return railOrder.filter { it in keep }
        }

        /**
         * Rail for [capacity] slots: every section when they all fit; otherwise the highest-priority sections plus a
         * last "Tümü" slot ([RailLayout.more]) that opens the all-apps page, so no section is ever unreachable from
         * the rail. Pure, unit tested.
         */
        fun railLayout(capacity: Int): RailLayout =
            if (capacity >= railOrder.size) RailLayout(railOrder, more = false) else RailLayout(railFor((capacity - 1).coerceAtLeast(1)), more = true)
    }
}

/** Sections shown in the rail and whether a trailing "Tümü" slot follows them. */
data class RailLayout(val sections: List<CarSection>, val more: Boolean) {
    init {
        require(sections.isNotEmpty())
    }
}

enum class MediaTab { RADIO, SPOTIFY, LOCAL, TV, YOUTUBE, BROWSER }

/**
 * In-memory navigation of the car UI (no back stack beyond one sub-level per section).
 * Immersive states ([youtubeKiosk], [tvFullscreen]) hide the rail, status bar and mini player; Back leaves them first.
 */
@Stable
class CarNavState(initialSection: CarSection = CarSection.HOME, initialTab: MediaTab = MediaTab.RADIO) {
    var section by mutableStateOf(initialSection)
    var mediaTab by mutableStateOf(initialTab)
    var nowPlayingOpen by mutableStateOf(false)

    /** Home sub-page with every section as a launcher tile ("Tümü"). */
    var allAppsOpen by mutableStateOf(false)

    /** m.youtube.com full screen, no URL chrome. Only opened while video is allowed; closed when the gate closes. */
    var youtubeKiosk by mutableStateOf(false)

    /** TV player full screen. Closed when the gate closes. */
    var tvFullscreen by mutableStateOf(false)

    /** True while the frame chrome (rail, status bar, mini player) is hidden. */
    val immersive: Boolean get() = youtubeKiosk || (tvFullscreen && section == CarSection.MEDIA && mediaTab == MediaTab.TV)

    fun open(target: CarSection) {
        section = target
        allAppsOpen = false
        youtubeKiosk = false
        tvFullscreen = false
        if (target != CarSection.MEDIA) nowPlayingOpen = false
    }

    fun openMedia(tab: MediaTab) {
        open(CarSection.MEDIA)
        mediaTab = tab
        nowPlayingOpen = false
    }

    fun openNowPlaying() {
        open(CarSection.MEDIA)
        nowPlayingOpen = true
    }

    /**
     * YouTube entry point (home shortcut, media hub tab, YouTube section): the full-screen mobile site when video is
     * allowed ([videoAllowed]), otherwise the YouTube tab, which explains the lock.
     */
    fun openYouTube(videoAllowed: Boolean) {
        openMedia(MediaTab.YOUTUBE)
        youtubeKiosk = videoAllowed
    }
}
