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
import com.innova.drive.parking.ParkingAutoSaver
import com.innova.drive.quake.EarthquakeAlertWorker
import com.innova.drive.weather.PreTripWeatherAlert
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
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

    override fun onCreate() {
        super.onCreate()
        // Feeds Android Auto connection state into SafetyController even when no car-app session is open.
        carConnectionMonitor.start()
        // Enables exactly one of the POI / surface car-app services according to the phone setting.
        carComponentSwitcher.bind(appScope, settingsRepository)
        // "Arabam nerede?": remember where the car is when Android Auto disconnects.
        parkingAutoSaver.start()
        // Estimated road-weather risk here and at Ev/İş when a drive starts (Android Auto connects).
        preTripWeatherAlert.start()
        // Warm the nearby caches (places, pharmacy, fuel, weather, speed limit) at start and whenever Android Auto
        // connects, so car screens open with data instead of a spinner.
        prefetchNearby()
        appScope.launch {
            safetyController.state.map { it.carConnected }.distinctUntilChanged().filter { it }.collect { prefetchNearby() }
        }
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
