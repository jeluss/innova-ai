package com.innova.drive

import android.app.Application
import com.innova.drive.car.CarComponentSwitcher
import com.innova.drive.car.CarConnectionMonitor
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.network.NearbyPrefetcher
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TripRepository
import com.innova.drive.parking.ParkingAutoSaver
import com.innova.drive.quake.EarthquakeAlertWorker
import com.innova.drive.weather.PreTripWeatherAlert
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

@HiltAndroidApp
class InnovaApplication : Application() {

    @Inject lateinit var carConnectionMonitor: CarConnectionMonitor
    @Inject lateinit var carComponentSwitcher: CarComponentSwitcher
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope
    @Inject lateinit var parkingAutoSaver: ParkingAutoSaver
    @Inject lateinit var preTripWeatherAlert: PreTripWeatherAlert
    @Inject lateinit var nearbyPrefetcher: NearbyPrefetcher
    @Inject lateinit var locationProvider: LocationProvider
    @Inject lateinit var safetyController: SafetyController
    @Inject lateinit var tripRepository: TripRepository
    @Inject lateinit var autoTripRecorder: com.innova.drive.data.trip.AutoTripRecorder
    /** TomTom map HTTP client (key header + monthly tile budget); handed to MapLibre lazily. */
    @Inject @com.innova.drive.core.common.TomTomMapHttp lateinit var mapHttp: dagger.Lazy<okhttp3.OkHttpClient>
    @Inject lateinit var mapKeys: dagger.Lazy<com.innova.drive.data.traffic.TomTomMapInterceptor>

    override fun onCreate() {
        super.onCreate()
        // Feeds Android Auto connection state into SafetyController even when no car-app session is open.
        carConnectionMonitor.start()
        com.innova.drive.core.navigation.InnovaMapSetup.install({ mapHttp.get() }, refreshKey = { mapKeys.get().reloadKey() })
        // Enables exactly one of the POI / surface car-app services according to the phone setting.
        carComponentSwitcher.bind(appScope, settingsRepository)
        // "Arabam nerede?": remember where the car is when Android Auto disconnects.
        parkingAutoSaver.start()
        // Estimated road-weather risk here and at Ev/İş when a drive starts (Android Auto connects).
        preTripWeatherAlert.start()
        // Warm the nearby caches (places, pharmacy, fuel, weather, speed limit) whenever Android Auto connects (and in
        // MainActivity.onStart), so car screens open with data. Not on process start: the system also starts the
        // process in the background (workers, media/notification-listener binding), where it would only cost battery.
        // A trip recording (GPS every 2 s) ends with the drive: it never keeps running after Android Auto disconnects.
        appScope.launch {
            var wasConnected = false
            safetyController.state.map { it.carConnected }.distinctUntilChanged().collect { connected ->
                if (connected) prefetchNearby()
                else if (wasConnected) runCatching { tripRepository.stopTrip() }
                wasConnected = connected
            }
        }
        // Trips start when the car moves and end after a long stop or when Android Auto disconnects (no manual start).
        autoTripRecorder.start(appScope)
        // Post-event earthquake notifications follow the user's setting (on by default).
        appScope.launch {
            settingsRepository.settings.map { it.earthquakeAlertsEnabled }.distinctUntilChanged().collect {
                EarthquakeAlertWorker.schedule(this@InnovaApplication, it)
            }
        }
    }

    /** Cheap to repeat: the prefetcher skips a ~1 km cell it warmed in the last few minutes. */
    fun prefetchNearby() {
        nearbyPrefetcher.prefetch { (locationProvider.quickLocation() as? DataResult.Success)?.data?.point }
    }
}
