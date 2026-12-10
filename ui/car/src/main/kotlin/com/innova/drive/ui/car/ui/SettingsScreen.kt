package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SegmentedTab
import com.innova.drive.core.design.components.SegmentedTabs
import com.innova.drive.core.design.components.SwitchRow
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.SettingsScreenState

/** Car-safe settings subset (theme, default fuel, low data, reduce animations). Full settings on the phone. */
@Composable
internal fun SettingsScreen(state: SettingsScreenState, onRequestExit: () -> Unit) {
    val settings by state.settings.collectAsState()
    val s = settings
    if (s == null) {
        LoadingSkeleton(Modifier.padding(ScreenPadding))
        return
    }
    val wide = !LocalCarLayout.current.compact
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
            LabeledPanel(stringResource(R.string.car_settings_theme), Modifier.weight(1f)) {
                SegmentedTabs(
                    listOf(
                        SegmentedTab(ThemeMode.AUTO, stringResource(R.string.car_settings_theme_auto), InnovaIcons.ThemeAuto.takeIf { wide }),
                        SegmentedTab(ThemeMode.DARK, stringResource(R.string.car_settings_theme_dark), InnovaIcons.ThemeDark.takeIf { wide }),
                        SegmentedTab(ThemeMode.LIGHT, stringResource(R.string.car_settings_theme_light), InnovaIcons.ThemeLight.takeIf { wide }),
                    ),
                    s.themeMode,
                    state::setTheme,
                )
            }
            LabeledPanel(stringResource(R.string.car_settings_fuel), Modifier.weight(1f)) {
                SegmentedTabs(FuelType.entries.map { SegmentedTab(it, fuelTypeLabel(it)) }, s.defaultFuelType, state::setDefaultFuel)
            }
        }
        Panel(Modifier.fillMaxWidth(), contentPadding = PaddingValues(InnovaTheme.spacing.xs)) {
            SwitchRow(
                stringResource(R.string.car_settings_low_data),
                s.lowDataMode,
                state::setLowDataMode,
                subtitle = stringResource(R.string.car_settings_low_data_sub),
                icon = InnovaIcons.LowData,
            )
            SwitchRow(
                stringResource(R.string.car_settings_reduce_motion),
                s.reduceAnimations,
                state::setReduceAnimations,
                subtitle = stringResource(R.string.car_settings_reduce_motion_sub),
                icon = InnovaIcons.ReduceMotion,
            )
            SwitchRow(
                stringResource(R.string.car_settings_speed_limit),
                s.speedLimitEnabled,
                state::setSpeedLimitEnabled,
                subtitle = stringResource(R.string.car_settings_speed_limit_sub),
                icon = InnovaIcons.SpeedLimit,
            )
            SwitchRow(
                stringResource(R.string.car_settings_quake_alerts),
                s.earthquakeAlertsEnabled,
                state::setEarthquakeAlerts,
                subtitle = stringResource(R.string.car_settings_quake_alerts_sub),
                icon = InnovaIcons.Earthquake,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(InnovaIcons.Phone, null, tint = InnovaTheme.colors.textSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(
                stringResource(R.string.car_settings_phone_hint),
                style = InnovaTheme.typography.bodySmall,
                color = InnovaTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            SecondaryButton(stringResource(R.string.car_settings_exit), onClick = onRequestExit, icon = InnovaIcons.Exit)
        }
    }
}

@Composable
private fun LabeledPanel(label: String, modifier: Modifier, content: @Composable () -> Unit) {
    Panel(modifier, contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        Text(label, style = InnovaTheme.typography.label, color = InnovaTheme.colors.textSecondary, modifier = Modifier.padding(bottom = InnovaTheme.spacing.s))
        Column(Modifier.fillMaxWidth()) { content() }
    }
}
