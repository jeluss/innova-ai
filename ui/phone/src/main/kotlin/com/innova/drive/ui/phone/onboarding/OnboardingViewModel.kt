package com.innova.drive.ui.phone.onboarding

import android.Manifest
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
import com.innova.drive.ui.phone.common.secretTail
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

/**
 * Only what is needed to get going; everything else lives in Ayarlar. Every step changes something real:
 * language, runtime permissions, Android Auto readiness, media control access (+ Spotify client id), summary.
 */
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
    /** RECORD_AUDIO (voice search on the car screen); read through the UI's [MicrophoneCheck]. */
    val microphone: Boolean = false,
    /** Installer package of INNOVA; not the Play Store → Android Auto needs "Bilinmeyen kaynaklar". */
    val installer: String? = null,
) {
    val anyLocation: Boolean get() = fineLocation || coarseLocation
    val fromPlayStore: Boolean get() = KnownInstallers.isPlayStore(installer)
}

enum class SummaryItem { ANDROID_AUTO, AA_ALL_SCREENS, GOOGLE_MAPS, LOCATION, NOTIFICATIONS, MICROPHONE, MEDIA_CONTROL, CAR_CONNECTION }

/** Wizard step where a summary item is handled (summary rows jump back there). */
fun SummaryItem.step(): OnboardingStep = when (this) {
    SummaryItem.LOCATION, SummaryItem.NOTIFICATIONS, SummaryItem.MICROPHONE -> OnboardingStep.PERMISSIONS
    SummaryItem.ANDROID_AUTO, SummaryItem.AA_ALL_SCREENS, SummaryItem.GOOGLE_MAPS, SummaryItem.CAR_CONNECTION -> OnboardingStep.ANDROID_AUTO
    SummaryItem.MEDIA_CONTROL -> OnboardingStep.MEDIA
}

/** Reads RECORD_AUDIO; the platform enum has no microphone entry, so the route supplies it. */
fun interface MicrophoneCheck {
    fun granted(): Boolean
}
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
    /** Last 4 chars of the stored Spotify client id (masked display only). */
    val spotifyTail: String? = null,
) {
    val isFirst: Boolean get() = step.ordinal == 0
    val isLast: Boolean get() = step == OnboardingStep.DONE
    val summary: List<SummaryEntry> get() = buildSummary(environment, mediaAccess, carConnected)

    /** Runtime permissions of the Izinler step are all granted. */
    val permissionsComplete: Boolean
        get() = environment.anyLocation && environment.microphone && (!environment.notificationsApply || environment.notificationsGranted)

    /** The step's own action is still open: the footer offers "Atla" instead of "İleri". */
    val stepPending: Boolean
        get() = when (step) {
            OnboardingStep.PERMISSIONS -> !permissionsComplete
            OnboardingStep.MEDIA -> mediaAccess != MediaSessionAccess.GRANTED
            else -> false
        }
}

/** Pure readiness summary shown on the last step. */
fun buildSummary(env: EnvironmentSnapshot, mediaAccess: MediaSessionAccess?, carConnected: Boolean): List<SummaryEntry> = buildList {
    add(SummaryEntry(SummaryItem.ANDROID_AUTO, if (env.androidAuto != null) Readiness.READY else Readiness.ACTION_NEEDED))
    // Play Store installs never need "Bilinmeyen kaynaklar"; for others the phone cannot read the switch.
    if (!env.fromPlayStore) add(SummaryEntry(SummaryItem.AA_ALL_SCREENS, Readiness.OPTIONAL))
    add(SummaryEntry(SummaryItem.GOOGLE_MAPS, if (env.googleMaps != null) Readiness.READY else Readiness.ACTION_NEEDED))
    add(SummaryEntry(SummaryItem.LOCATION, if (env.anyLocation) Readiness.READY else Readiness.ACTION_NEEDED))
    add(SummaryEntry(SummaryItem.NOTIFICATIONS, if (!env.notificationsApply || env.notificationsGranted) Readiness.READY else Readiness.OPTIONAL))
    add(SummaryEntry(SummaryItem.MICROPHONE, if (env.microphone) Readiness.READY else Readiness.OPTIONAL))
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

    private var microphoneCheck: MicrophoneCheck? = null

    init {
        // Masked tail of an already stored client id (the full value is not kept in state).
        viewModelScope.launch {
            val stored = try {
                secrets.get(SecretKey.SPOTIFY_CLIENT_ID)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val tail = stored?.let(::secretTail)
            local.update { it.copy(spotifyTail = tail) }
        }
    }

    /** The route supplies the RECORD_AUDIO check; the snapshot is re-read with it. */
    fun attachMicrophoneCheck(check: MicrophoneCheck) {
        microphoneCheck = check
        local.update { it.copy(environment = snapshot()) }
    }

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
        microphone = microphoneCheck?.let { runCatching { it.granted() }.getOrDefault(false) } ?: false,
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

    /** Manifest names for the one system dialog of the Izinler step (location, notifications, microphone). */
    fun permissionNamesToRequest(): List<String> = buildList {
        addAll(permissionsToRequest().map { it.manifestName })
        if (!local.value.environment.microphone) add(Manifest.permission.RECORD_AUDIO)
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

    // ---- Spotify client id (same key sheet as Ayarlar → API anahtarları) ----

    fun saveSecret(key: SecretKey, raw: String): KeyValidation {
        val v = KeyValidator.validate(key, raw)
        if (v == KeyValidation.OK) {
            val value = raw.trim()
            viewModelScope.launch {
                secrets.put(key, value)
                local.update {
                    it.copy(savedKey = key, spotifyTail = if (key == SecretKey.SPOTIFY_CLIENT_ID) secretTail(value) else it.spotifyTail)
                }
            }
        }
        return v
    }

    fun clearSecret(key: SecretKey) {
        viewModelScope.launch {
            secrets.put(key, null)
            local.update { it.copy(savedKey = null, spotifyTail = if (key == SecretKey.SPOTIFY_CLIENT_ID) null else it.spotifyTail) }
            if (key == SecretKey.SPOTIFY_CLIENT_ID) runCatching { spotify.disconnect() }
        }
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
