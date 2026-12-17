package com.innova.drive.ui.phone.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.AccentColor
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.platform.OnboardingStepStore
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Bounds for numeric preferences (shared with onboarding). */
object SettingsLimits {
    const val CONSUMPTION_MIN = 3.0
    const val CONSUMPTION_MAX = 25.0
    const val CONSUMPTION_STEP = 0.1
    const val TANK_MIN = 20.0
    const val TANK_MAX = 120.0
    const val TANK_STEP = 1.0
    const val BREAK_MIN = 30
    const val BREAK_MAX = 240
    const val BREAK_STEP = 15

    fun consumption(v: Double): Double = ((v.coerceIn(CONSUMPTION_MIN, CONSUMPTION_MAX)) * 10).roundToInt() / 10.0
    fun tank(v: Double): Double = v.coerceIn(TANK_MIN, TANK_MAX).roundToInt().toDouble()
    fun breakMinutes(v: Int): Int = v.coerceIn(BREAK_MIN, BREAK_MAX)
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val environment: PhoneEnvironment,
    private val stepStore: OnboardingStepStore,
) : ViewModel() {

    /** null until the first value is read from storage (never shows defaults as if they were saved). */
    val settings: StateFlow<AppSettings?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Installed app version (Ayarlar › Hakkında › Sürüm). */
    val appVersion: String get() = environment.appVersion

    private fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.update(transform) }
    }

    fun setLanguage(tag: String) {
        update { it.copy(languageTag = tag) }
        environment.applyLanguage(tag)
    }

    fun setTheme(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setAccent(accent: AccentColor) = update { it.copy(accentColor = accent) }
    fun setFuelType(type: FuelType) = update { it.copy(defaultFuelType = type) }
    fun setFuelSort(sort: FuelSort) = update { it.copy(fuelSort = sort) }
    fun toggleBrand(brand: String) = update {
        it.copy(preferredBrands = if (brand in it.preferredBrands) it.preferredBrands - brand else it.preferredBrands + brand)
    }

    fun changeConsumption(delta: Double) = update { it.copy(consumptionLPer100Km = SettingsLimits.consumption(it.consumptionLPer100Km + delta)) }
    fun changeTank(delta: Double) = update { it.copy(tankCapacityLiters = SettingsLimits.tank(it.tankCapacityLiters + delta)) }
    fun changeBreakMinutes(delta: Int) = update { it.copy(breakReminderMinutes = SettingsLimits.breakMinutes(it.breakReminderMinutes + delta)) }

    fun setLowData(v: Boolean) = update { it.copy(lowDataMode = v) }
    fun setTripRecording(v: Boolean) = update { it.copy(tripRecordingEnabled = v) }
    fun setVoiceAlerts(v: Boolean) = update { it.copy(voiceAlertsEnabled = v) }
    fun setAlertFrequency(f: AlertFrequency) = update { it.copy(alertFrequency = f) }
    fun setLongTripMode(v: Boolean) = update { it.copy(longTripMode = v) }
    fun setWinterMode(v: Boolean) = update { it.copy(winterMode = v) }
    fun setReduceAnimations(v: Boolean) = update { it.copy(reduceAnimations = v) }
    fun setResumePlayback(v: Boolean) = update { it.copy(resumePlaybackOnConnect = v) }

    /** OSM speed-limit display. Speed cameras are never shown (KTY md. 101). */
    fun setSpeedLimit(v: Boolean) = update { it.copy(speedLimitEnabled = v) }
    fun setEarthquakeAlerts(v: Boolean) = update { it.copy(earthquakeAlertsEnabled = v) }
    fun setAutoSaveParking(v: Boolean) = update { it.copy(autoSaveParking = v) }
    fun setPreTripWeatherAlerts(v: Boolean) = update { it.copy(preTripWeatherAlerts = v) }

    /**
     * Experimental car screen. The `:car` CarComponentSwitcher observes this setting and swaps the POI and
     * surface car-app services; Android Auto picks it up after the phone reconnects.
     */
    fun setAdvancedCarScreen(v: Boolean) = update { it.copy(advancedCarScreenEnabled = v) }

    /** Re-opens the first-run wizard from step 1. */
    fun restartOnboarding() {
        stepStore.save(0)
        update { it.copy(onboardingCompleted = false) }
    }
}
