package com.innova.drive.ui.phone.diagnostics

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.components.InfoLine
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.platform.PhonePermission

@Composable
fun DiagnosticsRoute(onBack: () -> Unit, viewModel: DiagnosticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    DiagnosticsScreen(state, onBack, onShare = {
        PhoneIntents.shareText(
            context,
            subject = context.getString(R.string.phone_diag_share_subject),
            text = buildDiagnosticsReport(context, state),
            chooserTitle = context.getString(R.string.phone_diag_share),
        )
    })
}

private fun appNameRes(pkg: String): Int = when (pkg) {
    KnownPackages.ANDROID_AUTO -> R.string.phone_app_android_auto
    KnownPackages.GOOGLE_MAPS -> R.string.phone_app_google_maps
    else -> R.string.phone_app_spotify
}

private fun permissionRes(p: PhonePermission): Int = when (p) {
    PhonePermission.NOTIFICATIONS -> R.string.phone_perm_notifications
    PhonePermission.FINE_LOCATION -> R.string.phone_perm_fine_location
    PhonePermission.COARSE_LOCATION -> R.string.phone_perm_coarse_location
}

private fun ageText(context: android.content.Context, ms: Long?): String? =
    ms?.let { context.getString(R.string.phone_diag_seconds_ago, (it / 1000L).toInt()) }

/** Why video is (not) available on the car screen, from the safety diagnostics. */
private fun lockText(context: android.content.Context, s: com.innova.drive.core.model.SafetyState): String {
    val d = s.diagnostics
    return when (d.reason) {
        null -> context.getString(R.string.phone_diag_lock_open)
        "not_connected" -> context.getString(R.string.phone_diag_lock_not_connected)
        "no_car_speed" -> context.getString(R.string.phone_diag_lock_no_speed)
        "car_moving", "gps_moving", "car_creeping" -> context.getString(R.string.phone_diag_lock_moving)
        "car_speed_stale" -> context.getString(R.string.phone_diag_lock_stale)
        "gps_disagrees" -> context.getString(R.string.phone_diag_lock_gps)
        "hold_running" -> context.getString(R.string.phone_diag_lock_hold, ((d.holdRemainingMs ?: 0L) / 1000L).toInt())
        else -> context.getString(R.string.phone_diag_lock_waiting)
    }
}

private fun motionRes(m: MotionState): Int = when (m) {
    MotionState.PARKED -> R.string.phone_motion_parked
    MotionState.STOPPED -> R.string.phone_motion_stopped
    MotionState.MOVING -> R.string.phone_motion_moving
    MotionState.UNKNOWN -> R.string.phone_motion_unknown
}

private fun spotifyRes(s: SpotifyConnectionState): Int = when (s) {
    SpotifyConnectionState.NOT_CONFIGURED -> R.string.phone_spotify_state_not_configured
    SpotifyConnectionState.SPOTIFY_NOT_INSTALLED -> R.string.phone_spotify_state_not_installed
    SpotifyConnectionState.DISCONNECTED -> R.string.phone_spotify_state_disconnected
    SpotifyConnectionState.CONNECTING -> R.string.phone_spotify_state_connecting
    SpotifyConnectionState.CONNECTED -> R.string.phone_spotify_state_connected
    SpotifyConnectionState.AUTH_REQUIRED -> R.string.phone_spotify_state_auth
    SpotifyConnectionState.PREMIUM_REQUIRED -> R.string.phone_spotify_state_premium
    SpotifyConnectionState.ERROR -> R.string.phone_spotify_state_error
}

private fun keyRes(k: SecretKey): Int = when (k) {
    SecretKey.TOMTOM_API_KEY -> R.string.phone_key_tomtom
    SecretKey.YOUTUBE_API_KEY -> R.string.phone_key_youtube
    SecretKey.SPOTIFY_CLIENT_ID -> R.string.phone_key_spotify
    SecretKey.YANDEX_API_KEY -> R.string.phone_key_yandex
}

/** All rows of the diagnostics view as (label, value) pairs; used by the screen and the shared report. */
private data class DiagRow(val label: String, val value: String, val tone: Int = 0)

private fun rows(context: Context, s: DiagnosticsUiState): List<Pair<Int, List<DiagRow>>> {
    fun str(id: Int, vararg args: Any) = context.getString(id, *args)
    val yes = str(R.string.phone_yes)
    val no = str(R.string.phone_no)
    val unknown = str(R.string.phone_unknown)
    fun kmh(v: Float?) = v?.let { str(R.string.phone_speed_kmh, oneDecimal(it.toDouble())) } ?: unknown

    val app = listOf(
        DiagRow(str(R.string.phone_diag_app_version), s.appVersion),
        DiagRow(str(R.string.phone_diag_android), str(R.string.phone_diag_android_value, s.androidRelease, s.sdkInt)),
        DiagRow(str(R.string.phone_diag_device), s.device.ifBlank { unknown }),
    )
    val apps = s.apps.map { (pkg, info) ->
        DiagRow(
            str(appNameRes(pkg)),
            info?.let { str(R.string.phone_diag_installed_version, it.versionName ?: unknown) } ?: str(R.string.phone_diag_not_installed),
            if (info != null) 1 else 2,
        )
    }
    val perms = s.permissions.map { p ->
        DiagRow(
            str(permissionRes(p.permission)),
            when {
                !p.applies -> str(R.string.phone_diag_not_applicable)
                p.granted -> str(R.string.phone_diag_granted)
                else -> str(R.string.phone_diag_denied)
            },
            if (!p.applies || p.granted) 1 else 2,
        )
    }
    val net = s.network
    val network = listOf(
        DiagRow(str(R.string.phone_diag_online), net?.let { if (it.online) yes else no } ?: unknown, if (net?.online == true) 1 else 2),
        DiagRow(str(R.string.phone_diag_metered), net?.let { if (it.metered) yes else no } ?: unknown),
    )
    val keys = SecretKey.entries.map { k ->
        DiagRow(str(keyRes(k)), if (k in s.configuredKeys) str(R.string.phone_key_configured) else str(R.string.phone_key_missing), if (k in s.configuredKeys) 1 else 0)
    } + DiagRow(str(R.string.phone_diag_spotify_state), s.spotify?.let { str(spotifyRes(it)) } ?: unknown)
    val sa = s.safety
    val safety = listOf(
        DiagRow(str(R.string.phone_diag_car_connected), sa?.let { if (it.carConnected) yes else no } ?: unknown),
        DiagRow(str(R.string.phone_diag_motion), sa?.let { str(motionRes(it.motion)) } ?: unknown),
        DiagRow(str(R.string.phone_diag_car_speed_available), sa?.let { if (it.carSpeedAvailable) yes else no } ?: unknown),
        DiagRow(str(R.string.phone_diag_car_speed), kmh(sa?.lastCarSpeedKmh)),
        DiagRow(str(R.string.phone_diag_gps_speed), kmh(sa?.lastGpsSpeedKmh)),
        DiagRow(str(R.string.phone_diag_car_speed_age), ageText(context, sa?.diagnostics?.carSpeedSampleAgeMs) ?: unknown),
        DiagRow(str(R.string.phone_diag_gps_age), ageText(context, sa?.diagnostics?.gpsFixAgeMs) ?: unknown),
        DiagRow(str(R.string.phone_diag_speed_listeners), sa?.diagnostics?.activeSpeedListeners?.toString() ?: unknown),
        DiagRow(str(R.string.phone_diag_video_lock), sa?.let { lockText(context, it) } ?: unknown),
    )
    val car = s.carSurface?.let { carSurfaceRows(context, it) }
    return listOfNotNull(
        R.string.phone_diag_section_app to app,
        car?.let { R.string.phone_diag_section_car_surface to it },
        R.string.phone_diag_section_apps to apps,
        R.string.phone_diag_section_permissions to perms,
        R.string.phone_diag_section_network to network,
        R.string.phone_diag_section_keys to keys,
        R.string.phone_diag_section_safety to safety,
    )
}

private val UpdatedFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM.yyyy HH:mm")

/** "Araç ekranı": surface size and densities, the content area in dp, host areas, last update. Plain values. */
private fun carSurfaceRows(context: Context, m: CarSurfaceMetrics): List<DiagRow> {
    fun str(id: Int, vararg args: Any) = context.getString(id, *args)
    return listOfNotNull(
        DiagRow(str(R.string.phone_diag_car_surface), str(R.string.phone_diag_car_surface_value, m.widthPx, m.heightPx, m.hostDpi, m.usedDpi)),
        m.contentDp?.let { (w, h) -> DiagRow(str(R.string.phone_diag_car_content), str(R.string.phone_diag_car_content_value, w, h)) },
        m.stable?.let { DiagRow(str(R.string.phone_diag_car_stable), it) },
        m.visible?.let { DiagRow(str(R.string.phone_diag_car_visible), it) },
        m.updatedAtMillis?.let { DiagRow(str(R.string.phone_diag_car_updated), UpdatedFormat.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(it))) },
    )
}

/** Plain-text report for "Raporu paylaş". Contains no secrets: keys are reported only as configured / missing. */
fun buildDiagnosticsReport(context: Context, s: DiagnosticsUiState): String = buildString {
    appendLine(context.getString(R.string.phone_diag_share_subject))
    rows(context, s).forEach { (title, list) ->
        appendLine()
        appendLine("## " + context.getString(title))
        list.forEach { appendLine("- ${it.label}: ${it.value}") }
    }
}

@Composable
fun DiagnosticsScreen(state: DiagnosticsUiState, onBack: (() -> Unit)?, onShare: () -> Unit) {
    val context = LocalContext.current
    val sections = rows(context, state)
    PhoneScreen(title = stringResource(R.string.phone_diag_title), onBack = onBack) {
        sections.forEach { (title, list) ->
            item(key = title) {
                SettingsGroup(stringResource(title)) {
                    list.forEach { r ->
                        InfoLine(
                            r.label,
                            r.value,
                            valueColor = when (r.tone) {
                                1 -> InnovaTheme.colors.success
                                2 -> InnovaTheme.colors.warning
                                else -> null
                            },
                        )
                    }
                }
            }
        }
        item(key = "share") {
            PrimaryButton(
                stringResource(R.string.phone_diag_share),
                onShare,
                icon = PhoneIcons.Share,
                modifier = Modifier.fillMaxWidth().testTag("share_report"),
            )
        }
    }
}
