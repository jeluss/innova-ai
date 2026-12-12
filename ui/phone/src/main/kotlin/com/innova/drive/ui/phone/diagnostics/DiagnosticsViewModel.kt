package com.innova.drive.ui.phone.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.ui.phone.platform.InstalledApp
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
import kotlinx.coroutines.flow.stateIn

data class PermissionState(val permission: PhonePermission, val applies: Boolean, val granted: Boolean)

data class DiagnosticsUiState(
    val appVersion: String = "",
    val androidRelease: String = "",
    val sdkInt: Int = 0,
    val device: String = "",
    val apps: Map<String, InstalledApp?> = emptyMap(),
    val permissions: List<PermissionState> = emptyList(),
    val network: NetworkStatus? = null,
    /** Only which keys exist; never values. */
    val configuredKeys: Set<SecretKey> = emptySet(),
    val safety: SafetyState? = null,
    val spotify: SpotifyConnectionState? = null,
    /** Last car-surface geometry; null hides the "Araç ekranı" group. */
    val carSurface: CarSurfaceMetrics? = null,
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val environment: PhoneEnvironment,
    secrets: SecretStore,
    safety: SafetyController,
    spotify: SpotifyController,
) : ViewModel() {

    private val static = MutableStateFlow(read())

    val state: StateFlow<DiagnosticsUiState> = combine(
        static,
        environment.network,
        secrets.observeConfigured(),
        safety.state,
        spotify.connectionState.catch { emit(SpotifyConnectionState.ERROR) },
    ) { s, n, k, sa, sp -> s.copy(network = n, configuredKeys = k, safety = sa, spotify = sp) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), static.value)

    private fun read() = DiagnosticsUiState(
        appVersion = environment.appVersion,
        androidRelease = environment.androidRelease,
        sdkInt = environment.sdkInt,
        device = environment.deviceModel,
        apps = listOf(KnownPackages.ANDROID_AUTO, KnownPackages.GOOGLE_MAPS, KnownPackages.SPOTIFY).associateWith { environment.installedApp(it) },
        permissions = PhonePermission.entries.map { PermissionState(it, environment.applies(it), environment.isGranted(it)) },
        carSurface = environment.carSurfaceMetrics(),
    )

    /** Re-reads installed apps and permissions (called on resume). */
    fun refresh() {
        static.value = read()
    }
}
