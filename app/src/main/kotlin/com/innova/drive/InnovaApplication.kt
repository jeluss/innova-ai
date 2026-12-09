package com.innova.drive

import android.app.Application
import com.innova.drive.car.CarComponentSwitcher
import com.innova.drive.car.CarConnectionMonitor
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.model.SettingsRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

@HiltAndroidApp
class InnovaApplication : Application() {

    @Inject lateinit var carConnectionMonitor: CarConnectionMonitor
    @Inject lateinit var carComponentSwitcher: CarComponentSwitcher
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Feeds Android Auto connection state into SafetyController even when no car-app session is open.
        carConnectionMonitor.start()
        // Enables exactly one of the POI / surface car-app services according to the phone setting.
        carComponentSwitcher.bind(appScope, settingsRepository)
    }
}
