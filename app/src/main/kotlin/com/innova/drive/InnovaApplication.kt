package com.innova.drive

import android.app.Application
import com.innova.drive.car.CarComponentSwitcher
import com.innova.drive.car.CarConnectionMonitor
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.model.SettingsRepository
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
        // Post-event earthquake notifications follow the user's setting (on by default).
        appScope.launch {
            settingsRepository.settings.map { it.earthquakeAlertsEnabled }.distinctUntilChanged().collect {
                EarthquakeAlertWorker.schedule(this@InnovaApplication, it)
            }
        }
    }
}
