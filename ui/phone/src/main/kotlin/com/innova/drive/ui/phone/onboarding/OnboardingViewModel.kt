package com.innova.drive.ui.phone.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.keys.KeyValidation
import com.innova.drive.ui.phone.keys.KeyValidator
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.KnownInstallers
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.platform.OnboardingStepStore
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import com.innova.drive.ui.phone.settings.SettingsLimits
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingStep { LANGUAGE, ANDROID_AUTO, AA_ALL_SCREENS, PERMISSIONS, SPOTIFY, LOCATION, FUEL, WEATHER_TRAFFIC, CAR_TEST, SUMMARY }

/** What the device currently looks like; re-read whenever the user comes back to the app. */
data class EnvironmentSnapshot(
    val androidAuto: InstalledApp? = null,
    val googleMaps: InstalledApp? = null,
    val spotifyApp: InstalledApp? = null,
    val notificationsApply: Boolean = true,
    val notificationsGranted: Boolean = false,
    val fineLocation: Boolean = false,
    val coarseLocation: Boolean = false,
    /** Installer package of INNOVA; null = sideloaded (Android Auto "Unknown sources" needed). */
    val installer: String? = null,
) {
    val anyLocation: Boolean get() = fineLocation || coarseLocation
    val fromPlayStore: Boolean get() = KnownInstallers.isPlayStore(installer)
}

sealed interface LocationCheck {
    data object Idle : LocationCheck
    data object Running : LocationCheck
    data class Found(val point: GeoPoint) : LocationCheck
    data object Unavailable : LocationCheck
}

enum class SummaryItem { LANGUAGE, ANDROID_AUTO, AA_ALL_SCREENS, GOOGLE_MAPS, NOTIFICATIONS, LOCATION, SPOTIFY, FUEL, WEATHER, TRAFFIC, CAR_CONNECTION }
enum class Readiness { READY, OPTIONAL, ACTION_NEEDED }
data class SummaryEntry(val item: SummaryItem, val readiness: Readiness)

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.LANGUAGE,
    val settings: AppSettings? = null,
    val environment: EnvironmentSnapshot = EnvironmentSnapshot(),
    /** Permissions were requested at least once in this wizard; afterwards we only offer system settings. */
    val permissionsRequested: Boolean = false,
    val configuredKeys: Set<SecretKey> = emptySet(),
    val spotifyConnection: SpotifyConnectionState = SpotifyConnectionState.NOT_CONFIGURED,
    val spotifyTest: ActionState = ActionState.Idle,
    val carConnected: Boolean = false,
    val locationCheck: LocationCheck = LocationCheck.Idle,
    val savedKey: SecretKey? = null,
) {
    val isFirst: Boolean get() = step.ordinal == 0
    val isLast: Boolean get() = step == OnboardingStep.SUMMARY
    val summary: List<SummaryEntry> get() = buildSummary(environment, configuredKeys, carConnected)
}

/** Pure readiness summary shown on the last step. */
fun buildSummary(env: EnvironmentSnapshot, keys: Set<SecretKey>, carConnected: Boolean): List<SummaryEntry> = listOf(
    SummaryEntry(SummaryItem.LANGUAGE, Readiness.READY),
    SummaryEntry(SummaryItem.ANDROID_AUTO, if (env.androidAuto != null) Readiness.READY else Readiness.ACTION_NEEDED),
    // "Unknown sources" cannot be read from the phone; Play Store installs do not need it.
    SummaryEntry(SummaryItem.AA_ALL_SCREENS, if (env.fromPlayStore) Readiness.READY else Readiness.OPTIONAL),
    SummaryEntry(SummaryItem.GOOGLE_MAPS, if (env.googleMaps != null) Readiness.READY else Readiness.ACTION_NEEDED),
    SummaryEntry(SummaryItem.NOTIFICATIONS, if (!env.notificationsApply || env.notificationsGranted) Readiness.READY else Readiness.OPTIONAL),
    SummaryEntry(SummaryItem.LOCATION, if (env.anyLocation) Readiness.READY else Readiness.ACTION_NEEDED),
    SummaryEntry(SummaryItem.SPOTIFY, if (SecretKey.SPOTIFY_CLIENT_ID in keys) Readiness.READY else Readiness.OPTIONAL),
    SummaryEntry(SummaryItem.FUEL, Readiness.READY),
    SummaryEntry(SummaryItem.WEATHER, if (env.anyLocation) Readiness.READY else Readiness.ACTION_NEEDED),
    // Keyless: Google Maps shows live traffic (no TomTom key needed).
    SummaryEntry(SummaryItem.TRAFFIC, if (env.googleMaps != null) Readiness.READY else Readiness.OPTIONAL),
    SummaryEntry(SummaryItem.CAR_CONNECTION, if (carConnected) Readiness.READY else Readiness.OPTIONAL),
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val secrets: SecretStore,
    private val spotify: SpotifyController,
    safety: SafetyController,
    private val environment: PhoneEnvironment,
    private val stepStore: OnboardingStepStore,
) : ViewModel() {

    private val local = MutableStateFlow(
        OnboardingUiState(
            step = OnboardingStep.entries.getOrElse(stepStore.load()) { OnboardingStep.LANGUAGE },
            environment = snapshot(),
        ),
    )

    val state: StateFlow<OnboardingUiState> = combine(
        local,
        settingsRepository.settings,
        secrets.observeConfigured(),
        spotify.connectionState.catch { emit(SpotifyConnectionState.ERROR) },
        safety.state.map { it.carConnected },
    ) { l, s, keys, conn, car ->
        l.copy(settings = s, configuredKeys = keys, spotifyConnection = conn, carConnected = car)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    private fun snapshot() = EnvironmentSnapshot(
        androidAuto = environment.installedApp(KnownPackages.ANDROID_AUTO),
        googleMaps = environment.installedApp(KnownPackages.GOOGLE_MAPS),
        spotifyApp = environment.installedApp(KnownPackages.SPOTIFY),
        notificationsApply = environment.applies(PhonePermission.NOTIFICATIONS),
        notificationsGranted = environment.isGranted(PhonePermission.NOTIFICATIONS),
        fineLocation = environment.isGranted(PhonePermission.FINE_LOCATION),
        coarseLocation = environment.isGranted(PhonePermission.COARSE_LOCATION),
        installer = environment.installerPackage(),
    )

    // ---- navigation ----

    fun next() = goTo(local.value.step.ordinal + 1)
    fun back() = goTo(local.value.step.ordinal - 1)

    fun goTo(index: Int) {
        val step = OnboardingStep.entries.getOrNull(index) ?: return
        stepStore.save(step.ordinal)
        local.update { it.copy(step = step, savedKey = null) }
        refreshEnvironment()
    }

    /** Marks onboarding complete; the app root then switches to the main UI. */
    fun finish() {
        viewModelScope.launch {
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            stepStore.save(0)
        }
    }

    // ---- environment / permissions ----

    fun refreshEnvironment() = local.update { it.copy(environment = snapshot()) }

    /** Requested permissions so far; the UI launches the system dialog only for these. */
    fun permissionsToRequest(): List<PhonePermission> {
        val env = local.value.environment
        return buildList {
            if (env.notificationsApply && !env.notificationsGranted) add(PhonePermission.NOTIFICATIONS)
            if (!env.fineLocation) {
                add(PhonePermission.FINE_LOCATION)
                add(PhonePermission.COARSE_LOCATION)
            }
        }
    }

    fun onPermissionsResult() {
        local.update { it.copy(permissionsRequested = true, environment = snapshot()) }
    }

    // ---- language ----

    fun setLanguage(tag: String) {
        val current = state.value.settings?.languageTag
        viewModelScope.launch { settingsRepository.update { it.copy(languageTag = tag) } }
        if (current != tag) environment.applyLanguage(tag)
    }

    // ---- fuel preferences ----

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun setFuelType(type: FuelType) = updateSettings { it.copy(defaultFuelType = type) }
    fun toggleBrand(brand: String) = updateSettings {
        it.copy(preferredBrands = if (brand in it.preferredBrands) it.preferredBrands - brand else it.preferredBrands + brand)
    }
    fun changeConsumption(delta: Double) = updateSettings { it.copy(consumptionLPer100Km = SettingsLimits.consumption(it.consumptionLPer100Km + delta)) }
    fun changeTank(delta: Double) = updateSettings { it.copy(tankCapacityLiters = SettingsLimits.tank(it.tankCapacityLiters + delta)) }

    // ---- secrets (optional Spotify client id; TomTom only under Ayarlar › Gelişmiş) ----

    fun saveSecret(key: SecretKey, raw: String): KeyValidation {
        val v = KeyValidator.validate(key, raw)
        if (v == KeyValidation.OK) {
            viewModelScope.launch {
                secrets.put(key, raw.trim())
                local.update { it.copy(savedKey = key) }
            }
        }
        return v
    }

    fun connectSpotify() {
        if (local.value.spotifyTest == ActionState.Running) return
        local.update { it.copy(spotifyTest = ActionState.Running) }
        viewModelScope.launch {
            val r = safeCall { spotify.connect() }
            local.update {
                it.copy(spotifyTest = if (r is DataResult.Error) ActionState.Failed(r.error) else ActionState.Done)
            }
        }
    }

    // ---- location ----

    fun checkLocation() {
        local.update { it.copy(locationCheck = LocationCheck.Running) }
        viewModelScope.launch {
            val p = environment.currentLocation()
            local.update { it.copy(locationCheck = if (p != null) LocationCheck.Found(p) else LocationCheck.Unavailable) }
        }
    }
}
