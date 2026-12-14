package com.innova.drive.ui.phone.settings

import com.innova.drive.ui.phone.components.RowTextInset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.alpha
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.ui.phone.components.InnovaChip
import com.innova.drive.ui.phone.components.ListRow
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.RowIcon
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.SegmentedTab
import com.innova.drive.ui.phone.components.SegmentedTabs
import com.innova.drive.core.design.components.SwitchRow
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.components.AccentPicker
import com.innova.drive.core.design.components.accentColorLabel
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.FuelBrands
import com.innova.drive.ui.phone.common.alertFrequencyLabel
import com.innova.drive.ui.phone.common.fuelSortLabel
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.common.themeLabel
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.Stepper
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneSwitchRow
import com.innova.drive.ui.phone.components.enterMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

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
}

@Composable
fun SettingsRoute(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsScreen(settings, viewModel, onNavigate)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: AppSettings?, vm: SettingsViewModel, onNavigate: (String) -> Unit) {
    var advancedTarget by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var confirmRestart by rememberSaveable { mutableStateOf(false) }

    PhoneScreen(title = stringResource(R.string.phone_tab_settings)) {
        if (settings == null) {
            item { LoadingSkeleton(rows = 6) }
            return@PhoneScreen
        }
        val s = settings
        item(key = "compat_hero") {
            // The most common support question ("INNOVA only shows as a media app") gets the screen's one filled surface.
            PhoneRow(
                stringResource(R.string.phone_v3_compat_title),
                subtitle = stringResource(R.string.phone_v3_compat_row_sub),
                icon = PhoneIcons.Compatibility,
                iconTint = InnovaTheme.colors.primary,
                showChevron = true,
                onClick = { onNavigate(SettingsLinks.COMPAT) },
                modifier = Modifier.enterMotion(0).testTag("row_compat"),
            )
        }
        item(key = "links") {
            SettingsGroup(stringResource(R.string.phone_settings_connections)) {
                PhoneRow(stringResource(R.string.phone_navset_title), subtitle = stringResource(R.string.phone_navset_row_sub), icon = InnovaIcons.Navigate, showChevron = true, onClick = { onNavigate(SettingsLinks.NAVIGATION) }, modifier = Modifier.testTag("row_navigation"))
                GroupDivider()
                PhoneRow(stringResource(R.string.phone_traffic_settings_title), subtitle = stringResource(R.string.phone_traffic_settings_row_sub), icon = InnovaIcons.Traffic, showChevron = true, onClick = { onNavigate(SettingsLinks.TRAFFIC) }, modifier = Modifier.testTag("row_traffic"))
                GroupDivider()
                PhoneRow(stringResource(R.string.phone_sources_title), subtitle = stringResource(R.string.phone_home_sources_sub), icon = PhoneIcons.VideoLibrary, showChevron = true, onClick = { onNavigate(SettingsLinks.SOURCES) })
                GroupDivider()
                PhoneRow(stringResource(R.string.phone_diag_title), subtitle = stringResource(R.string.phone_home_diag_sub), icon = PhoneIcons.Diagnostics, showChevron = true, onClick = { onNavigate(SettingsLinks.DIAGNOSTICS) })
            }
        }
        item(key = "appearance") {
            SettingsGroup(stringResource(R.string.phone_settings_appearance)) {
                ControlBlock(PhoneIcons.Language, stringResource(R.string.phone_settings_language), stringResource(R.string.phone_settings_language_sub)) {
                    SegmentedTabs(
                        tabs = SupportedLanguages.map { (tag, label) -> SegmentedTab(tag, stringResource(label)) },
                        selected = s.languageTag.take(2),
                        onSelect = vm::setLanguage,
                    )
                }
                GroupDivider()
                ControlBlock(InnovaIcons.ThemeAuto, stringResource(R.string.phone_settings_theme), null) {
                    SegmentedTabs(
                        tabs = ThemeMode.entries.map { SegmentedTab(it, themeLabel(it)) },
                        selected = s.themeMode,
                        onSelect = vm::setTheme,
                    )
                }
                GroupDivider()
                ControlBlock(InnovaIcons.Accent, stringResource(R.string.phone_settings_accent), accentColorLabel(s.accentColor)) {
                    AccentPicker(selected = s.accentColor, onSelect = vm::setAccent)
                }
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_settings_reduce_anim),
                    s.reduceAnimations,
                    vm::setReduceAnimations,
                    subtitle = stringResource(R.string.phone_settings_reduce_anim_sub),
                    icon = InnovaIcons.ReduceMotion,
                    modifier = Modifier.testTag("switch_reduce_animations"),
                )
            }
        }
        item(key = "fuel") {
            SettingsGroup(stringResource(R.string.phone_settings_fuel)) {
                ControlBlock(InnovaIcons.Fuel, stringResource(R.string.phone_settings_fuel_type), null) {
                    SegmentedTabs(
                        tabs = FuelType.entries.map { SegmentedTab(it, fuelTypeLabel(it)) },
                        selected = s.defaultFuelType,
                        onSelect = vm::setFuelType,
                    )
                }
                GroupDivider()
                ControlBlock(InnovaIcons.Sort, stringResource(R.string.phone_settings_fuel_sort), null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                        FuelSort.entries.forEach { sort ->
                            InnovaChip(fuelSortLabel(sort), selected = s.fuelSort == sort, onClick = { vm.setFuelSort(sort) })
                        }
                    }
                }
                GroupDivider()
                ControlBlock(InnovaIcons.Star, stringResource(R.string.phone_settings_brands), stringResource(R.string.phone_settings_brands_sub)) {
                    BrandChips(s.preferredBrands, vm::toggleBrand)
                }
                GroupDivider()
                StepperRow(
                    stringResource(R.string.phone_settings_consumption),
                    stringResource(R.string.phone_settings_consumption_sub),
                    stringResource(R.string.phone_l_per_100, oneDecimal(s.consumptionLPer100Km)),
                    onMinus = { vm.changeConsumption(-SettingsLimits.CONSUMPTION_STEP) },
                    onPlus = { vm.changeConsumption(SettingsLimits.CONSUMPTION_STEP) },
                    canMinus = s.consumptionLPer100Km > SettingsLimits.CONSUMPTION_MIN,
                    canPlus = s.consumptionLPer100Km < SettingsLimits.CONSUMPTION_MAX,
                )
                GroupDivider()
                StepperRow(
                    stringResource(R.string.phone_settings_tank),
                    null,
                    stringResource(R.string.phone_liters, s.tankCapacityLiters.toInt()),
                    onMinus = { vm.changeTank(-SettingsLimits.TANK_STEP) },
                    onPlus = { vm.changeTank(SettingsLimits.TANK_STEP) },
                    canMinus = s.tankCapacityLiters > SettingsLimits.TANK_MIN,
                    canPlus = s.tankCapacityLiters < SettingsLimits.TANK_MAX,
                )
            }
        }
        item(key = "driving") {
            SettingsGroup(stringResource(R.string.phone_settings_driving)) {
                PhoneSwitchRow(stringResource(R.string.phone_settings_trip_recording), s.tripRecordingEnabled, vm::setTripRecording, subtitle = stringResource(R.string.phone_settings_trip_recording_sub), icon = InnovaIcons.Trip, modifier = Modifier.testTag("switch_trip_recording"))
                GroupDivider()
                StepperRow(
                    stringResource(R.string.phone_settings_break),
                    stringResource(R.string.phone_settings_break_sub),
                    stringResource(R.string.phone_minutes, s.breakReminderMinutes),
                    onMinus = { vm.changeBreakMinutes(-SettingsLimits.BREAK_STEP) },
                    onPlus = { vm.changeBreakMinutes(SettingsLimits.BREAK_STEP) },
                    canMinus = s.breakReminderMinutes > SettingsLimits.BREAK_MIN,
                    canPlus = s.breakReminderMinutes < SettingsLimits.BREAK_MAX,
                )
                GroupDivider()
                PhoneSwitchRow(stringResource(R.string.phone_settings_long_trip), s.longTripMode, vm::setLongTripMode, subtitle = stringResource(R.string.phone_settings_long_trip_sub), icon = InnovaIcons.Distance,modifier = Modifier.testTag("switch_long_trip"))
                GroupDivider()
                PhoneSwitchRow(stringResource(R.string.phone_settings_winter), s.winterMode, vm::setWinterMode, subtitle = stringResource(R.string.phone_settings_winter_sub), icon = InnovaIcons.Snow, modifier = Modifier.testTag("switch_winter"))
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_v3_speed_limit),
                    s.speedLimitEnabled,
                    vm::setSpeedLimit,
                    subtitle = stringResource(R.string.phone_v3_speed_limit_sub),
                    icon = InnovaIcons.Speed,
                    modifier = Modifier.testTag("switch_speed_limit"),
                )
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_v3_auto_parking),
                    s.autoSaveParking,
                    vm::setAutoSaveParking,
                    subtitle = stringResource(R.string.phone_v3_auto_parking_sub),
                    icon = PhoneIcons.Parking,
                    modifier = Modifier.testTag("switch_auto_parking"),
                )
                GroupDivider()
                PhoneSwitchRow(
                    stringResource(R.string.phone_v3_pretrip_weather),
                    s.preTripWeatherAlerts,
                    vm::setPreTripWeatherAlerts,
                    subtitle = stringResource(R.string.phone_v3_pretrip_weather_sub),
                    icon = InnovaIcons.Weather,
                    modifier = Modifier.testTag("switch_pretrip_weather"),
                )
            }
        }
        item(key = "alerts") {
            SettingsGroup(stringResource(R.string.phone_settings_alerts)) {
                PhoneSwitchRow(stringResource(R.string.phone_settings_voice), s.voiceAlertsEnabled, vm::setVoiceAlerts, subtitle = stringResource(R.string.phone_settings_voice_sub), icon = PhoneIcons.Voice, modifier = Modifier.testTag("switch_voice"))
                GroupDivider()
                ControlBlock(PhoneIcons.Notifications, stringResource(R.string.phone_settings_alert_freq), null, enabled = s.voiceAlertsEnabled) {
                    SegmentedTabs(
                        tabs = AlertFrequency.entries.map { SegmentedTab(it, alertFrequencyLabel(it)) },
                        selected = s.alertFrequency,
                        onSelect = { if (s.voiceAlertsEnabled) vm.setAlertFrequency(it) },
                    )
                }
                GroupDivider()
                PhoneRow(
                    stringResource(R.string.phone_v3_quake_alerts),
                    subtitle = stringResource(if (s.earthquakeAlertsEnabled) R.string.phone_v3_quake_row_on else R.string.phone_v3_quake_row_off),
                    icon = PhoneIcons.Earthquake,
                    showChevron = true,
                    onClick = { onNavigate(SettingsLinks.EARTHQUAKES) },
                    modifier = Modifier.testTag("row_earthquakes"),
                )
            }
        }
        item(key = "media") {
            SettingsGroup(stringResource(R.string.phone_settings_media_data)) {
                PhoneSwitchRow(stringResource(R.string.phone_settings_resume), s.resumePlaybackOnConnect, vm::setResumePlayback, subtitle = stringResource(R.string.phone_settings_resume_sub), icon = PhoneIcons.ResumePlayback, modifier = Modifier.testTag("switch_resume"))
                GroupDivider()
                PhoneSwitchRow(stringResource(R.string.phone_settings_low_data), s.lowDataMode, vm::setLowData, subtitle = stringResource(R.string.phone_settings_low_data_sub), icon = InnovaIcons.LowData, modifier = Modifier.testTag("switch_low_data"))
            }
        }
        item(key = "aa") {
            SettingsGroup(stringResource(R.string.phone_settings_android_auto)) {
                PhoneRow(
                    title = stringResource(R.string.phone_settings_advanced),
                    subtitle = stringResource(if (s.advancedCarScreenEnabled) R.string.phone_settings_advanced_on else R.string.phone_settings_advanced_off),
                    icon = PhoneIcons.AdvancedScreen,
                    trailing = { StatusPill(stringResource(R.string.phone_experimental), AlertTone.WARNING) },
                    onClick = { advancedTarget = !s.advancedCarScreenEnabled },
                    modifier = Modifier.testTag("row_advanced"),
                )
            }
        }
        item(key = "advanced_keys") {

            SettingsGroup(stringResource(R.string.phone_settings_advanced_group)) {
                PhoneRow(
                    stringResource(R.string.phone_keys_title),
                    subtitle = stringResource(R.string.phone_settings_keys_optional_sub),
                    icon = InnovaIcons.Key,
                    iconTint = InnovaTheme.colors.textSecondary,
                    showChevron = true,
                    onClick = { onNavigate(SettingsLinks.KEYS) },
                    modifier = Modifier.testTag("row_keys"),
                )
            }
        }
        item(key = "setup") {
            SettingsGroup(stringResource(R.string.phone_settings_setup)) {
                PhoneRow(
                    stringResource(R.string.phone_settings_restart_onboarding),
                    subtitle = stringResource(R.string.phone_settings_restart_onboarding_sub),
                    icon = PhoneIcons.Restart,
                    showChevron = true,
                    onClick = { confirmRestart = true },
                )
            }
        }
        item(key = "about") {
            SettingsGroup(stringResource(R.string.phone_about_title)) {
                PhoneRow(
                    stringResource(R.string.phone_about_data_sources),
                    icon = InnovaIcons.Info,
                    showChevron = true,
                    onClick = { onNavigate(SettingsLinks.DATA_SOURCES) },
                    modifier = Modifier.testTag("row_data_sources"),
                )
            }
        }
    }

    advancedTarget?.let { enable ->
        InnovaDialog(
            title = stringResource(if (enable) R.string.phone_advanced_dialog_title_on else R.string.phone_advanced_dialog_title_off),
            body = stringResource(if (enable) R.string.phone_advanced_dialog_body_on else R.string.phone_advanced_dialog_body_off),
            icon = PhoneIcons.AdvancedScreen,
            tone = if (enable) AlertTone.WARNING else AlertTone.INFO,
            onDismiss = { advancedTarget = null },
            buttons = {
                SecondaryButton(stringResource(R.string.phone_cancel), { advancedTarget = null })
                PrimaryButton(
                    stringResource(if (enable) R.string.phone_advanced_enable else R.string.phone_advanced_disable),
                    {
                        vm.setAdvancedCarScreen(enable)
                        advancedTarget = null
                    },
                    modifier = Modifier.testTag("advanced_confirm"),
                )
            },
        ) {
            Text(stringResource(R.string.phone_advanced_dialog_reconnect), style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
        }
    }
    if (confirmRestart) {
        InnovaDialog(
            title = stringResource(R.string.phone_settings_restart_onboarding),
            body = stringResource(R.string.phone_restart_dialog_body),
            onDismiss = { confirmRestart = false },
            buttons = {
                SecondaryButton(stringResource(R.string.phone_cancel), { confirmRestart = false })
                PrimaryButton(stringResource(R.string.phone_restart_confirm), {
                    confirmRestart = false
                    vm.restartOnboarding()
                })
            },
        )
    }
}

/** Icon + title (+ subtitle) with the control underneath, aligned to the row text column. */
@Composable
fun ControlBlock(icon: ImageVector, title: String, subtitle: String?, enabled: Boolean = true, control: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = InnovaTheme.spacing.m)
            .then(if (enabled) Modifier else Modifier.alphaDisabled()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(icon)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f)) {
                Text(title, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
                if (subtitle != null) Text(subtitle, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            }
        }
        Box(Modifier.padding(start = RowTextInset, top = InnovaTheme.spacing.m)) { control() }
    }
}

private fun Modifier.alphaDisabled(): Modifier = this.alpha(DisabledAlpha)

/** Title + subtitle with a stepper underneath (never squeezes the title). */
@Composable
fun StepperRow(
    title: String,
    subtitle: String?,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    canMinus: Boolean,
    canPlus: Boolean,
    icon: ImageVector? = null,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                RowIcon(icon)
                Spacer(Modifier.width(InnovaTheme.spacing.l))
            } else {
                Spacer(Modifier.width(RowTextInset))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
                if (subtitle != null) Text(subtitle, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            }
        }
        Stepper(
            value = value,
            onDecrement = onMinus,
            onIncrement = onPlus,
            canDecrement = canMinus,
            canIncrement = canPlus,
            decrementLabel = stringResource(R.string.phone_decrease, title),
            incrementLabel = stringResource(R.string.phone_increase, title),
            // The 48 dp − button's own inset is pulled back so the glyph lines up with the title.
            modifier = Modifier.padding(start = RowTextInset, top = InnovaTheme.spacing.xs).offset(x = -InnovaTheme.spacing.m),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrandChips(selected: Set<String>, onToggle: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        FuelBrands.forEach { (key, name) ->
            InnovaChip(name, selected = key in selected, onClick = { onToggle(key) }, icon = if (key in selected) InnovaIcons.Success else null)
        }
    }
}
