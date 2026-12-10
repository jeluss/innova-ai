package com.innova.drive.ui.phone.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.MediaSessionAccess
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

/** Only what is needed to get going; everything else lives in Ayarlar. */
enum class OnboardingStep { WELCOME, PERMISSIONS, ANDROID_AUTO, MEDIA, DONE }

/** What the device currently looks like; re-read whenever the user comes back to the app. */
data class EnvironmentSnapshot(
    val androidAuto: InstalledApp? = null,
    val googleMaps: InstalledApp? = null,
    val spotifyApp: InstalledApp? = null,
    val notificationsApply: Boolean = true,
    val notificationsGranted: Boolean = false,
    val fineLocation: Boolean = false,
    val coarseLocation: Boolean = false,
    /** Installer package of INNOVA; not the Play Store → Android Auto needs "Bilinmeyen kaynaklar". */
    val installer: String? = null,
) {
    val anyLocation: Boolean get() = fineLocation || coarseLocation
    val fromPlayStore: Boolean get() = KnownInstallers.isPlayStore(installer)
}

enum class SummaryItem { ANDROID_AUTO, AA_ALL_SCREENS, GOOGLE_MAPS, LOCATION, NOTIFICATIONS, MEDIA_CONTROL, CAR_CONNECTION }
enum class Readiness { READY, OPTIONAL, ACTION_NEEDED }
data class SummaryEntry(val item: SummaryItem, val readiness: Readiness)

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val settings: AppSettings? = null,
    val environment: EnvironmentSnapshot = EnvironmentSnapshot(),
    /** Permissions were requested at least once in this wizard; afterwards we only offer system settings. */
    val permissionsRequested: Boolean = false,
    val configuredKeys: Set<SecretKey> = emptySet(),
    val spotifyConnection: SpotifyConnectionState = SpotifyConnectionState.NOT_CONFIGURED,
    val spotifyTest: ActionState = ActionState.Idle,
    val mediaAccess: MediaSessionAccess? = null,
    val carConnected: Boolean = false,
    val savedKey: SecretKey? = null,
) {
    val isFirst: Boolean get() = step.ordinal == 0
    val isLast: Boolean get() = step == OnboardingStep.DONE
    val summary: List<SummaryEntry> get() = buildSummary(environment, mediaAccess, carConnected)
}

/** Pure readiness summary shown on the last step. */
fun buildSummary(env: EnvironmentSnapshot, mediaAccess: MediaSessionAccess?, carConnected: Boolean): List<SummaryEntry> = buildList {
    add(SummaryEntry(SummaryItem.ANDROID_AUTO, if (env.androidAuto != null) Readiness.READY else Readiness.ACTION_NEEDED))
    // Play Store installs never need "Bilinmeyen kaynaklar"; for others the phone cannot read the switch.
    if (!env.fromPlayStore) add(SummaryEntry(SummaryItem.AA_ALL_SCREENS, Readiness.OPTIONAL))
    add(SummaryEntry(SummaryItem.GOOGLE_MAPS, if (env.googleMaps != null) Readiness.READY else Readiness.ACTION_NEEDED))
    add(SummaryEntry(SummaryItem.LOCATION, if (env.anyLocation) Readiness.READY else Readiness.ACTION_NEEDED))
    add(SummaryEntry(SummaryItem.NOTIFICATIONS, if (!env.notificationsApply || env.notificationsGranted) Readiness.READY else Readiness.OPTIONAL))
    add(SummaryEntry(SummaryItem.MEDIA_CONTROL, if (mediaAccess == MediaSessionAccess.GRANTED) Readiness.READY else Readiness.OPTIONAL))
    add(SummaryEntry(SummaryItem.CAR_CONNECTION, if (carConnected) Readiness.READY else Readiness.OPTIONAL))
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val secrets: SecretStore,
    private val spotify: SpotifyController,
    safety: SafetyController,
    private val environment: PhoneEnvironment,
    private val stepStore: OnboardingStepStore,
    private val external: ExternalMediaController,
) : ViewModel() {

    private val local = MutableStateFlow(
        OnboardingUiState(
            step = OnboardingStep.entries.getOrElse(stepStore.load()) { OnboardingStep.WELCOME },
            environment = snapshot(),
        ),
    )

    private val carAndMedia = combine(
        safety.state.map { it.carConnected },
        external.access.map<MediaSessionAccess, MediaSessionAccess?> { it }.catch { emit(null) },
    ) { car, media -> car to media }

    val state: StateFlow<OnboardingUiState> = combine(
        local,
        settingsRepository.settings,
        secrets.observeConfigured(),
        spotify.connectionState.catch { emit(SpotifyConnectionState.ERROR) },
        carAndMedia,
    ) { l, s, keys, conn, (car, media) ->
        l.copy(settings = s, configuredKeys = keys, spotifyConnection = conn, carConnected = car, mediaAccess = media)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    /** Flattened listener component for the "Bildirim erişimi" deep link. */
    val listenerComponent: String? get() = runCatching { external.listenerComponent }.getOrNull()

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

    fun refreshEnvironment() {
        local.update { it.copy(environment = snapshot()) }
        runCatching { external.refreshAccess() }
    }

    /** Permissions still missing; the UI launches the system dialog only for these. */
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

    // ---- optional Spotify client id (advanced) ----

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
}
