package com.innova.drive.ui.phone.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.FuelBrands
import com.innova.drive.ui.phone.common.fuelSortLabel
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneSwitchRow
import com.innova.drive.ui.phone.components.SettingsGroup

// ------------------------------------------------------------------ Ayarlar › Sürüş yardımı

@Composable
fun DrivingSettingsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    DrivingSettingsScreen(settings, viewModel, onBack)
}

@Composable
fun DrivingSettingsScreen(settings: AppSettings?, vm: SettingsViewModel, onBack: (() -> Unit)?) {
    PhoneScreen(title = stringResource(R.string.phone_set_driving_title), onBack = onBack) {
        val s = settings
        if (s == null) {
            item(key = "loading") { LoadingSkeleton(rows = 6) }
            return@PhoneScreen
        }
        item(key = "record") {
            SettingsGroup(stringResource(R.string.phone_set_group_record)) {
                PhoneSwitchRow(stringResource(R.string.phone_settings_trip_recording), s.tripRecordingEnabled, vm::setTripRecording, modifier = Modifier.testTag("switch_trip_recording"))
                GroupDivider(0.dp)
                PhoneSwitchRow(stringResource(R.string.phone_v3_auto_parking), s.autoSaveParking, vm::setAutoSaveParking, modifier = Modifier.testTag("switch_auto_parking"))
            }
        }
        item(key = "drive") {
            SettingsGroup(stringResource(R.string.phone_settings_driving)) {
                SettingsStepperRow(
                    stringResource(R.string.phone_settings_break),
                    stringResource(R.string.phone_minutes, s.breakReminderMinutes),
                    onMinus = { vm.changeBreakMinutes(-SettingsLimits.BREAK_STEP) },
                    onPlus = { vm.changeBreakMinutes(SettingsLimits.BREAK_STEP) },
                    canMinus = s.breakReminderMinutes > SettingsLimits.BREAK_MIN,
                    canPlus = s.breakReminderMinutes < SettingsLimits.BREAK_MAX,
                    modifier = Modifier.testTag("stepper_break"),
                )
                GroupDivider(0.dp)
                PhoneSwitchRow(stringResource(R.string.phone_v3_speed_limit), s.speedLimitEnabled, vm::setSpeedLimit, modifier = Modifier.testTag("switch_speed_limit"))
                GroupDivider(0.dp)
                PhoneSwitchRow(stringResource(R.string.phone_settings_long_trip), s.longTripMode, vm::setLongTripMode, modifier = Modifier.testTag("switch_long_trip"))
                GroupDivider(0.dp)
                PhoneSwitchRow(stringResource(R.string.phone_settings_winter), s.winterMode, vm::setWinterMode, modifier = Modifier.testTag("switch_winter"))
            }
        }
    }
}

// ------------------------------------------------------------------ Ayarlar › Yakıt

@Composable
fun FuelSettingsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    FuelSettingsScreen(settings, viewModel, onBack)
}

@Composable
fun FuelSettingsScreen(settings: AppSettings?, vm: SettingsViewModel, onBack: (() -> Unit)?) {
    PhoneScreen(title = stringResource(R.string.phone_set_fuel_title), onBack = onBack) {
        val s = settings
        if (s == null) {
            item(key = "loading") { LoadingSkeleton(rows = 6) }
            return@PhoneScreen
        }
        item(key = "type") {
            SettingsGroup(stringResource(R.string.phone_settings_fuel_type)) {
                FuelType.entries.forEachIndexed { i, t ->
                    if (i > 0) GroupDivider(0.dp)
                    SettingsChoiceRow(fuelTypeLabel(t), selected = s.defaultFuelType == t, onClick = { vm.setFuelType(t) }, modifier = Modifier.testTag("fuel_type_${t.name}"))
                }
            }
        }
        item(key = "sort") {
            SettingsGroup(stringResource(R.string.phone_settings_fuel_sort)) {
                FuelSort.entries.forEachIndexed { i, sort ->
                    if (i > 0) GroupDivider(0.dp)
                    SettingsChoiceRow(fuelSortLabel(sort), selected = s.fuelSort == sort, onClick = { vm.setFuelSort(sort) }, modifier = Modifier.testTag("fuel_sort_${sort.name}"))
                }
            }
        }
        item(key = "brands") {
            SettingsGroup(stringResource(R.string.phone_settings_brands)) {
                FuelBrands.forEachIndexed { i, (key, name) ->
                    if (i > 0) GroupDivider(0.dp)
                    SettingsChoiceRow(name, selected = key in s.preferredBrands, onClick = { vm.toggleBrand(key) }, multi = true, modifier = Modifier.testTag("brand_$key"))
                }
            }
        }
        item(key = "vehicle") {
            SettingsGroup(stringResource(R.string.phone_set_group_vehicle)) {
                SettingsStepperRow(
                    stringResource(R.string.phone_settings_consumption),
                    stringResource(R.string.phone_l_per_100, oneDecimal(s.consumptionLPer100Km)),
                    onMinus = { vm.changeConsumption(-SettingsLimits.CONSUMPTION_STEP) },
                    onPlus = { vm.changeConsumption(SettingsLimits.CONSUMPTION_STEP) },
                    canMinus = s.consumptionLPer100Km > SettingsLimits.CONSUMPTION_MIN,
                    canPlus = s.consumptionLPer100Km < SettingsLimits.CONSUMPTION_MAX,
                    modifier = Modifier.testTag("stepper_consumption"),
                )
                GroupDivider(0.dp)
                SettingsStepperRow(
                    stringResource(R.string.phone_settings_tank),
                    stringResource(R.string.phone_liters, s.tankCapacityLiters.toInt()),
                    onMinus = { vm.changeTank(-SettingsLimits.TANK_STEP) },
                    onPlus = { vm.changeTank(SettingsLimits.TANK_STEP) },
                    canMinus = s.tankCapacityLiters > SettingsLimits.TANK_MIN,
                    canPlus = s.tankCapacityLiters < SettingsLimits.TANK_MAX,
                    modifier = Modifier.testTag("stepper_tank"),
                )
            }
        }
    }
}
