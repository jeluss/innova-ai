package com.innova.drive.ui.car

import com.innova.drive.core.common.ConnectivityMonitor
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SpeedLimitRepository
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
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow

/**
 * Location for the car UI. Deliberately tiny so `:ui:car` does not depend on `:core:location`;
 * the app module binds it to the real location provider.
 */
interface CarUiLocationSource {
    /** Best current fix (may wait briefly for one); null when unavailable or permission missing. */
    suspend fun current(): GeoPoint?

    /** Continuous fixes; null emissions mean "location lost". */
    val updates: Flow<GeoPoint?>
}

/**
 * Hilt entry point used by [InnovaCarRoot]. A `Presentation` on a `VirtualDisplay` is not a
 * `ComponentActivity`, so the car UI pulls its dependencies from the application component instead of
 * `hiltViewModel()`. Every member must be bound in the SingletonComponent by the owning modules
 * (`CarUiLocationSource` by the orchestrator/app).
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface CarUiEntryPoint {
    fun settingsRepository(): SettingsRepository
    fun safetyController(): SafetyController
    fun fuelRepository(): FuelRepository
    fun weatherRepository(): WeatherRepository
    fun trafficRepository(): TrafficRepository
    fun favoriteLocationRepository(): FavoriteLocationRepository
    fun placesRepository(): PlacesRepository
    fun tripRepository(): TripRepository
    fun radioRepository(): RadioRepository
    fun tvRepository(): TvRepository
    fun youTubeRepository(): YouTubeRepository
    fun spotifyController(): SpotifyController
    fun localMediaRepository(): LocalMediaRepository
    fun connectivityMonitor(): ConnectivityMonitor
    fun carUiLocationSource(): CarUiLocationSource
    /** Bound by `:data:spotify` (system media sessions; keyless). */
    fun externalMediaController(): ExternalMediaController
    /** Bound by `:data:pharmacy`. */
    fun pharmacyRepository(): PharmacyRepository
    /** Bound by `:data:earthquake`. */
    fun earthquakeRepository(): EarthquakeRepository
    /** Bound by `:data:speedlimit`. */
    fun speedLimitRepository(): SpeedLimitRepository
    /** Bound by `:data:traffic` (TomTom Routing v3). */
    fun navigationRepository(): com.innova.drive.core.model.NavigationRepository
    /** Bound by `:core:navigation`. */
    fun navigationSession(): com.innova.drive.core.model.NavigationSession
    /** Bound by `:data:traffic` (TomTom Search). */
    fun placeSearchRepository(): com.innova.drive.core.model.PlaceSearchRepository
    /** Bound by `:core:settings`. */
    fun secretStore(): com.innova.drive.core.model.SecretStore
    /** Bound by `:core:navigation`. */
    fun savedPlacesRepository(): com.innova.drive.core.model.SavedPlacesRepository
}
