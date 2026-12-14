package com.innova.drive.ui.car

import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SpeedLimitRepository
import com.innova.drive.ui.car.state.BookmarkStore
import com.innova.drive.ui.car.state.InMemoryBookmarkStore
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.model.YouTubeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/** Plain dependency bundle for the car UI (no Hilt types), so tests can pass fakes. */
class CarUiDeps(
    val settings: SettingsRepository,
    val safety: SafetyController,
    val fuel: FuelRepository,
    val weather: WeatherRepository,
    val traffic: TrafficRepository,
    val places: PlacesRepository,
    val trip: TripRepository,
    val radio: RadioRepository,
    val tv: TvRepository,
    val youtube: YouTubeRepository,
    val spotify: SpotifyController,
    val localMedia: LocalMediaRepository,
    val location: CarUiLocationSource,
    val network: StateFlow<NetworkStatus>,
    /** Ev / İş places for the keyless traffic shortcuts (Google Maps navigation). */
    val favorites: FavoriteLocationRepository = NoFavoriteLocations,
    /** Keyless now-playing/controls of other apps' media sessions (Spotify without a client id). */
    val externalMedia: ExternalMediaController? = null,
    /** Nöbetçi eczane (İzmir/Ankara on-duty + OSM fallback). Null → the screen shows "unsupported". */
    val pharmacy: PharmacyRepository? = null,
    /** AFAD + Kandilli recent events (post-event information only). */
    val earthquakes: EarthquakeRepository? = null,
    /** OSM speed limits. Its speed-camera output is never shown (KTY md. 101). */
    val speedLimit: SpeedLimitRepository? = null,
    /** Park-only browser bookmarks (stored locally on the phone). */
    val bookmarks: BookmarkStore = InMemoryBookmarkStore(),
    /** TomTom routes (user key). Null → the navigation screen shows "unsupported". */
    val navigation: com.innova.drive.core.model.NavigationRepository? = null,
    /** The app-wide guidance session (shared with the phone). */
    val navSession: com.innova.drive.core.model.NavigationSession? = null,
    /** TomTom address search. */
    val placeSearch: com.innova.drive.core.model.PlaceSearchRepository? = null,
    /** Only used to know whether a TomTom key is configured. */
    val secrets: com.innova.drive.core.model.SecretStore? = null,
    /** Saved navigation places (phone Ayarlar › Navigasyon). */
    val savedPlaces: com.innova.drive.core.model.SavedPlacesRepository? = null,
) {
    companion object {
        fun from(entryPoint: CarUiEntryPoint, bookmarks: BookmarkStore = InMemoryBookmarkStore()): CarUiDeps = CarUiDeps(
            settings = entryPoint.settingsRepository(),
            safety = entryPoint.safetyController(),
            fuel = entryPoint.fuelRepository(),
            weather = entryPoint.weatherRepository(),
            traffic = entryPoint.trafficRepository(),
            places = entryPoint.placesRepository(),
            trip = entryPoint.tripRepository(),
            radio = entryPoint.radioRepository(),
            tv = entryPoint.tvRepository(),
            youtube = entryPoint.youTubeRepository(),
            spotify = entryPoint.spotifyController(),
            localMedia = entryPoint.localMediaRepository(),
            location = entryPoint.carUiLocationSource(),
            network = entryPoint.connectivityMonitor().status,
            favorites = entryPoint.favoriteLocationRepository(),
            externalMedia = entryPoint.externalMediaController(),
            pharmacy = entryPoint.pharmacyRepository(),
            earthquakes = entryPoint.earthquakeRepository(),
            speedLimit = entryPoint.speedLimitRepository(),
            bookmarks = bookmarks,
            navigation = entryPoint.navigationRepository(),
            navSession = entryPoint.navigationSession(),
            placeSearch = entryPoint.placeSearchRepository(),
            secrets = entryPoint.secretStore(),
            savedPlaces = entryPoint.savedPlacesRepository(),
        )
    }
}

/** Read-only empty favourites (used when a host does not provide the repository, e.g. in tests). */
object NoFavoriteLocations : FavoriteLocationRepository {
    override val favorites: Flow<List<FavoriteLocation>> = flowOf(emptyList())
    override suspend fun save(kind: FavoriteKind, location: GeoPoint, address: String?) = Unit
    override suspend fun remove(kind: FavoriteKind) = Unit
}
