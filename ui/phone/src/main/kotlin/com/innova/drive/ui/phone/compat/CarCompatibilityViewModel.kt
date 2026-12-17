package com.innova.drive.ui.phone.compat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.KnownInstallers
import com.innova.drive.ui.phone.platform.KnownPackages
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

enum class CheckStatus { OK, WARNING, INFO }

enum class CompatItem {
    ANDROID_AUTO, GOOGLE_MAPS, INSTALL_SOURCE, LOCATION_PERMISSION, LOCATION_SERVICE, NOTIFICATIONS,
    MEDIA_ACCESS, CAR_CONNECTION, CAR_SPEED, CAR_SCREEN_MODE,
}

/**
 * One line of the compatibility page. [variant] picks the explanation (e.g. LOCATION_PERMISSION: 0 precise,
 * 1 approximate, 2 none); [version] is shown for installed apps.
 */
data class CompatCheck(val item: CompatItem, val status: CheckStatus, val variant: Int = 0, val version: String? = null)

/** Everything the page reads from the device. Re-read on every resume (the user may come back from Settings). */
data class CompatUiState(
    val androidAuto: InstalledApp? = null,
    val googleMaps: InstalledApp? = null,
    val installer: String? = null,
    val fineLocation: Boolean = false,
    val coarseLocation: Boolean = false,
    val locationService: Boolean? = null,
    val notificationsApply: Boolean = true,
    val notificationsEnabled: Boolean = false,
    val mediaAccess: MediaSessionAccess? = null,
    val safety: SafetyState? = null,
    val advancedCarScreen: Boolean? = null,
) {
    val fromPlayStore: Boolean get() = KnownInstallers.isPlayStore(installer)
    val checks: List<CompatCheck> get() = buildCompatChecks(this)
    val warnings: Int get() = checks.count { it.status == CheckStatus.WARNING }
}

/** Pure: device facts → status lines. Nothing is guessed; unknown facts are INFO with an honest explanation. */
fun buildCompatChecks(s: CompatUiState): List<CompatCheck> {
    val safety = s.safety
    val connected = safety?.carConnected == true
    return listOf(
        CompatCheck(CompatItem.ANDROID_AUTO, if (s.androidAuto != null) CheckStatus.OK else CheckStatus.WARNING, version = s.androidAuto?.versionName),
        CompatCheck(CompatItem.GOOGLE_MAPS, if (s.googleMaps != null) CheckStatus.OK else CheckStatus.WARNING, version = s.googleMaps?.versionName),
        CompatCheck(CompatItem.INSTALL_SOURCE, if (s.fromPlayStore) CheckStatus.OK else CheckStatus.INFO, variant = if (s.fromPlayStore) 0 else 1),
        when {
            s.fineLocation -> CompatCheck(CompatItem.LOCATION_PERMISSION, CheckStatus.OK, 0)
            s.coarseLocation -> CompatCheck(CompatItem.LOCATION_PERMISSION, CheckStatus.WARNING, 1)
            else -> CompatCheck(CompatItem.LOCATION_PERMISSION, CheckStatus.WARNING, 2)
        },
        when (s.locationService) {
            true -> CompatCheck(CompatItem.LOCATION_SERVICE, CheckStatus.OK, 0)
            false -> CompatCheck(CompatItem.LOCATION_SERVICE, CheckStatus.WARNING, 1)
            null -> CompatCheck(CompatItem.LOCATION_SERVICE, CheckStatus.INFO, 2)
        },
        when {
            !s.notificationsApply || s.notificationsEnabled -> CompatCheck(CompatItem.NOTIFICATIONS, CheckStatus.OK, 0)
            else -> CompatCheck(CompatItem.NOTIFICATIONS, CheckStatus.WARNING, 1)
        },
        when (s.mediaAccess) {
            MediaSessionAccess.GRANTED -> CompatCheck(CompatItem.MEDIA_ACCESS, CheckStatus.OK, 0)
            MediaSessionAccess.NOT_GRANTED -> CompatCheck(CompatItem.MEDIA_ACCESS, CheckStatus.INFO, 1)
            null -> CompatCheck(CompatItem.MEDIA_ACCESS, CheckStatus.INFO, 2)
        },
        CompatCheck(CompatItem.CAR_CONNECTION, if (connected) CheckStatus.OK else CheckStatus.INFO, if (connected) 0 else 1),
        when {
            !connected -> CompatCheck(CompatItem.CAR_SPEED, CheckStatus.INFO, 2)
            safety?.carSpeedAvailable == true -> CompatCheck(CompatItem.CAR_SPEED, CheckStatus.OK, 0)
            else -> CompatCheck(CompatItem.CAR_SPEED, CheckStatus.WARNING, 1)
        },
        when (s.advancedCarScreen) {
            true -> CompatCheck(CompatItem.CAR_SCREEN_MODE, CheckStatus.INFO, 1)
            else -> CompatCheck(CompatItem.CAR_SCREEN_MODE, CheckStatus.OK, 0)
        },
    )
}

@HiltViewModel
class CarCompatibilityViewModel @Inject constructor(
    private val environment: PhoneEnvironment,
    safety: SafetyController,
    private val external: ExternalMediaController,
    settings: SettingsRepository,
) : ViewModel() {

    private val device = MutableStateFlow(read())

    val state: StateFlow<CompatUiState> = combine(
        device,
        safety.state,
        external.access.catch { emit(MediaSessionAccess.NOT_GRANTED) },
        settings.settings.map { true }, // full car screen is always on
    ) { d, s, a, adv -> d.copy(safety = s, mediaAccess = a, advancedCarScreen = adv) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), device.value)

    val androidAutoInstalled: Boolean get() = device.value.androidAuto != null

    /** Flattened listener component for the "Bildirim erişimi" deep link. */
    val listenerComponent: String? get() = runCatching { external.listenerComponent }.getOrNull()

    private fun read() = CompatUiState(
        androidAuto = environment.installedApp(KnownPackages.ANDROID_AUTO),
        googleMaps = environment.installedApp(KnownPackages.GOOGLE_MAPS),
        installer = environment.installerPackage(),
        fineLocation = environment.isGranted(PhonePermission.FINE_LOCATION),
        coarseLocation = environment.isGranted(PhonePermission.COARSE_LOCATION),
        locationService = environment.isLocationServiceEnabled(),
        notificationsApply = environment.applies(PhonePermission.NOTIFICATIONS),
        notificationsEnabled = environment.notificationsEnabled(),
    )

    /** Re-reads installed apps, permissions and notification access (call on resume). */
    fun refresh() {
        device.value = read()
        runCatching { external.refreshAccess() }
    }
}
