package com.innova.drive.ui.phone.compat

import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.TextActions
import com.innova.drive.ui.phone.components.PhoneTheme
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.HeroHeader
import com.innova.drive.ui.phone.components.HeroPanel
import com.innova.drive.ui.phone.components.NoticeCard
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.enterMotion
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.video.MediaIntents

/** Platform actions of the compatibility page; tests pass recorders. */
class CompatActions(
    val openAndroidAutoSettings: () -> AaSettingsOutcome,
    val openStore: (String) -> Unit,
    val openAppSettings: () -> Unit,
    val openLocationSettings: () -> Unit,
    val openNotificationSettings: () -> Unit,
    val openNotificationAccess: () -> Unit,
)

@Composable
fun CarCompatibilityRoute(onBack: () -> Unit, viewModel: CarCompatibilityViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    CarCompatibilityScreen(
        state = state,
        onBack = onBack,
        actions = CompatActions(
            openAndroidAutoSettings = { PhoneIntents.openAndroidAutoSettings(context, viewModel.androidAutoInstalled) },
            openStore = { PhoneIntents.openStore(context, it) },
            openAppSettings = { PhoneIntents.openAppSettings(context) },
            openLocationSettings = { PhoneIntents.openLocationSettings(context) },
            openNotificationSettings = { PhoneIntents.openNotificationSettings(context) },
            openNotificationAccess = { MediaIntents.notificationAccessSettings(context, viewModel.listenerComponent) },
        ),
    )
}

@Composable
fun CarCompatibilityScreen(state: CompatUiState, onBack: (() -> Unit)?, actions: CompatActions) {
    val checks = state.checks
    PhoneScreen(title = stringResource(R.string.phone_v3_compat_title), onBack = onBack) {
        item(key = "hero") {
            val warnings = state.warnings
            HeroPanel(
                Modifier.enterMotion(0).testTag("compat_hero"),
                accent = if (warnings == 0) InnovaTheme.colors.success else InnovaTheme.colors.warning,
            ) {
                HeroHeader(
                    icon = PhoneIcons.Compatibility,
                    tone = if (warnings == 0) AlertTone.SUCCESS else AlertTone.WARNING,
                    eyebrow = stringResource(R.string.phone_v3_compat_eyebrow),
                    title = if (warnings == 0) stringResource(R.string.phone_v3_compat_all_ok) else stringResource(R.string.phone_v3_compat_n_warnings, warnings),
                )
            }
        }
        item(key = "checks") {
            SettingsGroup(null, Modifier.enterMotion(1)) {
                checks.forEachIndexed { i, c ->
                    if (i > 0) GroupDivider()
                    val action = checkAction(c, actions)
                    PhoneRow(
                        title = checkTitle(c.item),
                        subtitle = checkSubtitle(c),
                        icon = checkIcon(c.item),
                        trailing = { StatusPill(statusLabel(c.status), statusTone(c.status)) },
                        onClick = action,
                        modifier = Modifier.testTag("check_${c.item.name}"),
                    )
                }
            }
        }
        item(key = "car_speed_permission") {
            // CAR_SPEED is granted per app; a refused grant can only be changed in the app's permission settings.
            TextActions {
                QuietButton(
                    stringResource(R.string.phone_v3_car_speed_permission),
                    actions.openAppSettings,
                    icon = InnovaIcons.Speed,
                    modifier = Modifier.testTag("open_car_speed_permission"),
                )
            }
        }
        if (!state.fromPlayStore) {
            item(key = "steps_title") { SectionTitle(stringResource(R.string.phone_v3_aa_media_only_section)) }
            item(key = "steps") { UnknownSourcesCard(state.androidAuto != null, actions.openAndroidAutoSettings) }
        }
        item(key = "troubleshoot") {
            Panel(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.phone_v3_troubleshoot_title), style = PhoneTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary)
                Spacer(Modifier.height(InnovaTheme.spacing.m))
                NumberedSteps(stringArrayResource(R.array.phone_v3_steps_troubleshoot).toList())
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.fromPlayStore) {
            item(key = "restricted") {
                NoticeCard(
                    title = stringResource(R.string.phone_v3_restricted_title),
                    body = stringResource(R.string.phone_v3_restricted_body),
                    tone = AlertTone.INFO,
                    icon = PhoneIcons.Shield,
                ) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    TextActions {
                        GhostButton(
                            stringResource(R.string.phone_v3_open_app_info),
                            actions.openAppSettings,
                            icon = InnovaIcons.Settings,
                            modifier = Modifier.testTag("open_app_info"),
                        )
                    }
                }
            }
        }
        item(key = "tips_title") { SectionTitle(stringResource(R.string.phone_v3_tips_title)) }
        item(key = "tips") {
            SettingsGroup(null) {
                PhoneRow(stringResource(R.string.phone_v3_tip_usb_title), subtitle = stringResource(R.string.phone_v3_tip_usb_body), icon = PhoneIcons.Cable)
                GroupDivider()
                PhoneRow(stringResource(R.string.phone_v3_tip_wireless_title), subtitle = stringResource(R.string.phone_v3_tip_wireless_body), icon = PhoneIcons.Wireless)
                GroupDivider()
                PhoneRow(stringResource(R.string.phone_v3_tip_reconnect_title), subtitle = stringResource(R.string.phone_v3_tip_reconnect_body), icon = InnovaIcons.Refresh)
                GroupDivider()
                PhoneRow(stringResource(R.string.phone_v3_tip_battery_title), subtitle = stringResource(R.string.phone_v3_tip_battery_body), icon = PhoneIcons.Battery)
            }
        }
    }
}

private fun checkAction(c: CompatCheck, a: CompatActions): (() -> Unit)? = when {
    c.status == CheckStatus.OK -> null
    c.item == CompatItem.ANDROID_AUTO -> { { a.openStore(KnownPackages.ANDROID_AUTO) } }
    c.item == CompatItem.GOOGLE_MAPS -> { { a.openStore(KnownPackages.GOOGLE_MAPS) } }
    c.item == CompatItem.LOCATION_PERMISSION -> a.openAppSettings
    c.item == CompatItem.LOCATION_SERVICE -> a.openLocationSettings
    c.item == CompatItem.NOTIFICATIONS -> a.openNotificationSettings
    c.item == CompatItem.MEDIA_ACCESS -> a.openNotificationAccess
    c.item == CompatItem.CAR_SPEED && c.status == CheckStatus.WARNING -> a.openAppSettings
    else -> null
}

@Composable
private fun checkTitle(item: CompatItem): String = stringResource(
    when (item) {
        CompatItem.ANDROID_AUTO -> R.string.phone_app_android_auto
        CompatItem.GOOGLE_MAPS -> R.string.phone_app_google_maps
        CompatItem.INSTALL_SOURCE -> R.string.phone_v3_check_install
        CompatItem.LOCATION_PERMISSION -> R.string.phone_perm_location
        CompatItem.LOCATION_SERVICE -> R.string.phone_v3_check_location_service
        CompatItem.NOTIFICATIONS -> R.string.phone_perm_notifications
        CompatItem.MEDIA_ACCESS -> R.string.phone_v3_check_media_access
        CompatItem.CAR_CONNECTION -> R.string.phone_sum_car
        CompatItem.CAR_SPEED -> R.string.phone_v3_check_car_speed
        CompatItem.CAR_SCREEN_MODE -> R.string.phone_v3_check_screen_mode
    },
)

@Composable
private fun checkSubtitle(c: CompatCheck): String = when (c.item) {
    CompatItem.ANDROID_AUTO, CompatItem.GOOGLE_MAPS ->
        if (c.status == CheckStatus.OK) {
            stringResource(R.string.phone_diag_installed_version, c.version ?: stringResource(R.string.phone_unknown))
        } else {
            stringResource(R.string.phone_v3_check_not_installed_tap)
        }
    CompatItem.INSTALL_SOURCE -> stringResource(if (c.variant == 0) R.string.phone_v3_check_install_play else R.string.phone_v3_check_install_other)
    CompatItem.LOCATION_PERMISSION -> stringResource(
        when (c.variant) {
            0 -> R.string.phone_ob_loc_precise
            1 -> R.string.phone_v3_check_loc_approx
            else -> R.string.phone_v3_check_loc_none
        },
    )
    CompatItem.LOCATION_SERVICE -> stringResource(
        when (c.variant) {
            0 -> R.string.phone_v3_check_loc_service_on
            1 -> R.string.phone_v3_check_loc_service_off
            else -> R.string.phone_v3_check_unknown
        },
    )
    CompatItem.NOTIFICATIONS -> stringResource(if (c.variant == 0) R.string.phone_v3_check_notif_on else R.string.phone_v3_check_notif_off)
    CompatItem.MEDIA_ACCESS -> stringResource(
        when (c.variant) {
            0 -> R.string.phone_v3_check_media_on
            1 -> R.string.phone_v3_check_media_off
            else -> R.string.phone_v3_check_unknown
        },
    )
    CompatItem.CAR_CONNECTION -> stringResource(if (c.variant == 0) R.string.phone_v3_check_car_on else R.string.phone_v3_check_car_off)
    CompatItem.CAR_SPEED -> stringResource(
        when (c.variant) {
            0 -> R.string.phone_v3_check_speed_on
            1 -> R.string.phone_v3_check_speed_off
            else -> R.string.phone_v3_check_speed_unknown
        },
    )
    CompatItem.CAR_SCREEN_MODE -> stringResource(if (c.variant == 0) R.string.phone_v3_check_mode_templates else R.string.phone_v3_check_mode_surface)
}

private fun checkIcon(item: CompatItem): ImageVector = when (item) {
    CompatItem.ANDROID_AUTO -> InnovaIcons.Car
    CompatItem.GOOGLE_MAPS -> PhoneIcons.Map
    CompatItem.INSTALL_SOURCE -> PhoneIcons.Verified
    CompatItem.LOCATION_PERMISSION -> InnovaIcons.Places
    CompatItem.LOCATION_SERVICE -> InnovaIcons.NearMe
    CompatItem.NOTIFICATIONS -> PhoneIcons.Notifications
    CompatItem.MEDIA_ACCESS -> InnovaIcons.Media
    CompatItem.CAR_CONNECTION -> PhoneIcons.CarConnection
    CompatItem.CAR_SPEED -> InnovaIcons.Speed
    CompatItem.CAR_SCREEN_MODE -> PhoneIcons.AdvancedScreen
}

@Composable
private fun statusLabel(s: CheckStatus): String = stringResource(
    when (s) {
        CheckStatus.OK -> R.string.phone_ready
        CheckStatus.WARNING -> R.string.phone_action_needed
        CheckStatus.INFO -> R.string.phone_v3_status_info
    },
)

private fun statusTone(s: CheckStatus): AlertTone = when (s) {
    CheckStatus.OK -> AlertTone.SUCCESS
    CheckStatus.WARNING -> AlertTone.WARNING
    CheckStatus.INFO -> AlertTone.INFO
}
