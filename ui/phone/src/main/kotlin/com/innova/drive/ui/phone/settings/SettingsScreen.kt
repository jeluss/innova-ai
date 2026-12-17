package com.innova.drive.ui.phone.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AccentPicker
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.accentColorLabel
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.NavRouteType
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.alertFrequencyLabel
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.themeLabel
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneSwitchRow
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.SettingsGroup

/** Languages offered in the app. Turkish is complete; other languages fall back to Turkish strings. */
val SupportedLanguages: List<Pair<String, Int>> = listOf("tr" to R.string.phone_lang_tr, "en" to R.string.phone_lang_en)

object SettingsLinks {
    const val KEYS = "settings/keys"
    const val SOURCES = "settings/sources"
    const val DIAGNOSTICS = "settings/diagnostics"
    const val TRAFFIC = "settings/traffic"
    const val COMPAT = "settings/compat"
    const val EARTHQUAKES = "home/earthquakes"
    const val DATA_SOURCES = "settings/data_sources"
    const val NAVIGATION = "settings/navigation"
    const val DRIVING = "settings/driving"
    const val FUEL = "settings/fuel"
}

/** Which picker dialog of the root screen is open. */
private enum class RootDialog { LANGUAGE, THEME, ACCENT, ALERT_FREQUENCY, ADVANCED, ONBOARDING }

@Composable
fun SettingsRoute(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsScreen(settings, viewModel, onNavigate)
}

/**
 * Ayarlar: a short list of grouped rows. Each row shows its current value on the right, a switch, or a chevron to
 * its own screen. No explanations under rows or groups (CLAUDE.md "UI copy").
 */
@Composable
fun SettingsScreen(settings: AppSettings?, vm: SettingsViewModel, onNavigate: (String) -> Unit) {
    var dialog by rememberSaveable { mutableStateOf<RootDialog?>(null) }

    PhoneScreen(title = stringResource(R.string.phone_tab_settings)) {
        if (settings == null) {
            item(key = "loading") { LoadingSkeleton(rows = 8) }
            return@PhoneScreen
        }
        val s = settings
        item(key = "driving") {
            SettingsGroup(stringResource(R.string.phone_set_group_driving)) {
                SettingsRow(
                    stringResource(R.string.phone_navset_title),
                    value = routeTypeValue(s.navRouteType),
                    icon = InnovaIcons.Navigate,
                    onClick = { onNavigate(SettingsLinks.NAVIGATION) },
                    modifier = Modifier.testTag("row_navigation"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_traffic_settings_title),
                    icon = InnovaIcons.Traffic,
                    onClick = { onNavigate(SettingsLinks.TRAFFIC) },
                    modifier = Modifier.testTag("row_traffic"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_set_driving_title),
                    icon = InnovaIcons.Trip,
                    onClick = { onNavigate(SettingsLinks.DRIVING) },
                    modifier = Modifier.testTag("row_driving"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_set_fuel_title),
                    value = fuelTypeLabel(s.defaultFuelType),
                    icon = InnovaIcons.Fuel,
                    onClick = { onNavigate(SettingsLinks.FUEL) },
                    modifier = Modifier.testTag("row_fuel"),
                )
            }
        }
        item(key = "alerts") {
            SettingsGroup(stringResource(R.string.phone_set_group_alerts)) {
                PhoneSwitchRow(
                    stringResource(R.string.phone_settings_voice),
                    s.voiceAlertsEnabled,
                    vm::setVoiceAlerts,
                    icon = PhoneIcons.Voice,
                    modifier = Modifier.testTag("switch_voice"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_settings_alert_freq),
                    value = alertFrequencyLabel(s.alertFrequency),
                    icon = PhoneIcons.Notifications,
                    enabled = s.voiceAlertsEnabled,
                    onClick = { dialog = RootDialog.ALERT_FREQUENCY },
                    modifier = Modifier.testTag("row_alert_freq"),
                )
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_v3_pretrip_weather),
                    s.preTripWeatherAlerts,
                    vm::setPreTripWeatherAlerts,
                    icon = InnovaIcons.Weather,
                    modifier = Modifier.testTag("switch_pretrip_weather"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_v3_quake_alerts),
                    value = onOff(s.earthquakeAlertsEnabled),
                    icon = PhoneIcons.Earthquake,
                    onClick = { onNavigate(SettingsLinks.EARTHQUAKES) },
                    modifier = Modifier.testTag("row_earthquakes"),
                )
            }
        }
        item(key = "media") {
            SettingsGroup(stringResource(R.string.phone_set_group_media)) {
                SettingsRow(
                    stringResource(R.string.phone_sources_title),
                    icon = PhoneIcons.VideoLibrary,
                    onClick = { onNavigate(SettingsLinks.SOURCES) },
                    modifier = Modifier.testTag("row_sources"),
                )
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_settings_resume),
                    s.resumePlaybackOnConnect,
                    vm::setResumePlayback,
                    icon = PhoneIcons.ResumePlayback,
                    modifier = Modifier.testTag("switch_resume"),
                )
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_settings_low_data),
                    s.lowDataMode,
                    vm::setLowData,
                    icon = InnovaIcons.LowData,
                    modifier = Modifier.testTag("switch_low_data"),
                )
            }
        }
        item(key = "car") {
            SettingsGroup(stringResource(R.string.phone_set_group_car)) {
                SettingsRow(
                    stringResource(R.string.phone_v3_compat_title),
                    icon = PhoneIcons.Compatibility,
                    onClick = { onNavigate(SettingsLinks.COMPAT) },
                    modifier = Modifier.testTag("row_compat"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_set_advanced_screen),
                    value = onOff(s.advancedCarScreenEnabled),
                    icon = PhoneIcons.AdvancedScreen,
                    onClick = { dialog = RootDialog.ADVANCED },
                    modifier = Modifier.testTag("row_advanced"),
                )
            }
        }
        item(key = "appearance") {
            SettingsGroup(stringResource(R.string.phone_set_group_appearance)) {
                SettingsRow(
                    stringResource(R.string.phone_settings_language),
                    value = languageLabel(s.languageTag),
                    icon = PhoneIcons.Language,
                    onClick = { dialog = RootDialog.LANGUAGE },
                    modifier = Modifier.testTag("row_language"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_settings_theme),
                    value = themeLabel(s.themeMode),
                    icon = InnovaIcons.ThemeAuto,
                    onClick = { dialog = RootDialog.THEME },
                    modifier = Modifier.testTag("row_theme"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_settings_accent),
                    value = accentColorLabel(s.accentColor),
                    icon = InnovaIcons.Accent,
                    trailing = { AccentDot() },
                    onClick = { dialog = RootDialog.ACCENT },
                    modifier = Modifier.testTag("row_accent"),
                )
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_settings_reduce_anim),
                    s.reduceAnimations,
                    vm::setReduceAnimations,
                    icon = InnovaIcons.ReduceMotion,
                    modifier = Modifier.testTag("switch_reduce_animations"),
                )
            }
        }
        item(key = "accounts") {
            SettingsGroup(stringResource(R.string.phone_set_group_accounts)) {
                SettingsRow(
                    stringResource(R.string.phone_keys_title),
                    icon = InnovaIcons.Key,
                    onClick = { onNavigate(SettingsLinks.KEYS) },
                    modifier = Modifier.testTag("row_keys"),
                )
            }
        }
        item(key = "about") {
            SettingsGroup(stringResource(R.string.phone_about_title)) {
                SettingsRow(
                    stringResource(R.string.phone_about_data_sources),
                    icon = InnovaIcons.Info,
                    onClick = { onNavigate(SettingsLinks.DATA_SOURCES) },
                    modifier = Modifier.testTag("row_data_sources"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_diag_title),
                    icon = PhoneIcons.Diagnostics,
                    onClick = { onNavigate(SettingsLinks.DIAGNOSTICS) },
                    modifier = Modifier.testTag("row_diagnostics"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_set_onboarding),
                    icon = PhoneIcons.Restart,
                    onClick = { dialog = RootDialog.ONBOARDING },
                    modifier = Modifier.testTag("row_onboarding"),
                )
                GroupDivider()
                SettingsRow(
                    stringResource(R.string.phone_set_version),
                    value = vm.appVersion,
                    icon = PhoneIcons.Verified,
                    modifier = Modifier.testTag("row_version"),
                )
            }
        }
    }

    val s = settings ?: return
    when (dialog) {
        RootDialog.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.phone_settings_language),
            options = SupportedLanguages.map { (tag, label) -> tag to stringResource(label) },
            selected = s.languageTag.take(2),
            onSelect = vm::setLanguage,
            onDismiss = { dialog = null },
            tagPrefix = "lang",
        )
        RootDialog.THEME -> ChoiceDialog(
            title = stringResource(R.string.phone_settings_theme),
            options = ThemeMode.entries.map { it to themeLabel(it) },
            selected = s.themeMode,
            onSelect = vm::setTheme,
            onDismiss = { dialog = null },
            tagPrefix = "theme",
        )
        RootDialog.ALERT_FREQUENCY -> ChoiceDialog(
            title = stringResource(R.string.phone_settings_alert_freq),
            options = AlertFrequency.entries.map { it to alertFrequencyLabel(it) },
            selected = s.alertFrequency,
            onSelect = vm::setAlertFrequency,
            onDismiss = { dialog = null },
            tagPrefix = "alert_freq",
        )
        RootDialog.ACCENT -> InnovaDialog(
            title = stringResource(R.string.phone_settings_accent),
            onDismiss = { dialog = null },
            buttons = { PrimaryButton(stringResource(R.string.phone_set_done), { dialog = null }, modifier = Modifier.testTag("accent_done")) },
        ) {
            AccentPicker(selected = s.accentColor, onSelect = vm::setAccent)
        }
        RootDialog.ADVANCED -> AdvancedScreenDialog(enable = !s.advancedCarScreenEnabled, vm = vm, onDismiss = { dialog = null })
        RootDialog.ONBOARDING -> InnovaDialog(
            title = stringResource(R.string.phone_settings_restart_onboarding),
            body = stringResource(R.string.phone_restart_dialog_body),
            onDismiss = { dialog = null },
            buttons = {
                SecondaryButton(stringResource(R.string.phone_cancel), { dialog = null })
                PrimaryButton(stringResource(R.string.phone_restart_confirm), {
                    dialog = null
                    vm.restartOnboarding()
                })
            },
        )
        null -> Unit
    }
}

@Composable
private fun AdvancedScreenDialog(enable: Boolean, vm: SettingsViewModel, onDismiss: () -> Unit) {
    InnovaDialog(
        title = stringResource(if (enable) R.string.phone_advanced_dialog_title_on else R.string.phone_advanced_dialog_title_off),
        body = stringResource(if (enable) R.string.phone_advanced_dialog_body_on else R.string.phone_advanced_dialog_body_off),
        icon = PhoneIcons.AdvancedScreen,
        tone = if (enable) AlertTone.WARNING else AlertTone.INFO,
        onDismiss = onDismiss,
        buttons = {
            SecondaryButton(stringResource(R.string.phone_cancel), onDismiss)
            PrimaryButton(
                stringResource(if (enable) R.string.phone_advanced_enable else R.string.phone_advanced_disable),
                {
                    vm.setAdvancedCarScreen(enable)
                    onDismiss()
                },
                modifier = Modifier.testTag("advanced_confirm"),
            )
        },
    ) {
        Text(stringResource(R.string.phone_advanced_dialog_reconnect), style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
    }
}

@Composable
internal fun onOff(on: Boolean): String = stringResource(if (on) R.string.phone_set_on else R.string.phone_set_off)

@Composable
private fun languageLabel(tag: String): String =
    stringResource(SupportedLanguages.firstOrNull { it.first == tag.take(2) }?.second ?: R.string.phone_lang_tr)

@Composable
private fun routeTypeValue(t: NavRouteType): String = stringResource(
    when (t) {
        NavRouteType.FAST -> R.string.phone_navset_type_fast
        NavRouteType.SHORT -> R.string.phone_navset_type_short
        NavRouteType.EFFICIENT -> R.string.phone_navset_type_eco
    },
)
