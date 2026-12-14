package com.innova.drive.ui.phone.vehicle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.OilBarrel
import androidx.compose.material.icons.outlined.TireRepair
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MaintenanceItem
import com.innova.drive.core.model.MaintenanceKind
import com.innova.drive.core.model.MaintenanceStatus
import com.innova.drive.core.model.Vehicle
import com.innova.drive.core.model.maintenanceStatus
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneClock
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.TurkishLocale
import com.innova.drive.ui.phone.common.fuelTypeLabel
import com.innova.drive.ui.phone.components.ChoiceChips
import com.innova.drive.ui.phone.components.DangerButton
import com.innova.drive.ui.phone.components.EmptyView
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneCardShape
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.phoneCard
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateInput: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT)

internal fun parseDateInput(text: String): LocalDate? = runCatching { LocalDate.parse(text.trim(), DateInput) }.getOrNull()
internal fun formatDateInput(date: LocalDate): String = DateInput.format(date)
internal fun kmText(km: Int): String = NumberFormat.getIntegerInstance(TurkishLocale).format(km)

@Composable
internal fun today(): LocalDate = LocalDate.now(LocalPhoneClock.current.withZone(LocalPhoneZone.current))

@Composable
fun maintenanceKindLabel(kind: MaintenanceKind): String = stringResource(
    when (kind) {
        MaintenanceKind.OIL_CHANGE -> R.string.phone_maint_kind_oil
        MaintenanceKind.PERIODIC_SERVICE -> R.string.phone_maint_kind_periodic
        MaintenanceKind.INSPECTION -> R.string.phone_maint_kind_inspection
        MaintenanceKind.INSURANCE -> R.string.phone_maint_kind_insurance
        MaintenanceKind.TIRES -> R.string.phone_maint_kind_tires
        MaintenanceKind.OTHER -> R.string.phone_maint_kind_other
    },
)

fun maintenanceKindIcon(kind: MaintenanceKind): ImageVector = when (kind) {
    MaintenanceKind.OIL_CHANGE -> Icons.Outlined.OilBarrel
    MaintenanceKind.PERIODIC_SERVICE -> Icons.Outlined.Build
    MaintenanceKind.INSPECTION -> Icons.AutoMirrored.Outlined.FactCheck
    MaintenanceKind.INSURANCE -> PhoneIcons.Shield
    MaintenanceKind.TIRES -> Icons.Outlined.TireRepair
    MaintenanceKind.OTHER -> Icons.Outlined.Build
}

@Composable
private fun itemTitle(item: MaintenanceItem): String = item.title ?: maintenanceKindLabel(item.kind)

/** "5.000 km kaldı", "30 gün kaldı", both, "Gecikti", or the last date when nothing is known. */
@Composable
fun maintenanceStatusText(item: MaintenanceItem, status: MaintenanceStatus): String {
    val km = status.remainingKm
    val days = status.remainingDays
    val last = item.lastDate
    return when {
        status.overdue -> stringResource(R.string.phone_maint_overdue)
        km != null && days != null -> stringResource(R.string.phone_maint_both_left, kmText(km), days.toInt())
        km != null -> stringResource(R.string.phone_maint_km_left, kmText(km))
        days != null -> stringResource(R.string.phone_maint_days_left, days.toInt())
        last != null -> stringResource(R.string.phone_maint_last, formatDateInput(last))
        item.intervalKm != null -> stringResource(R.string.phone_maint_need_km)
        else -> ""
    }
}

/** Most urgent first: overdue, then fewest days (≈ 40 km a day for km-only items), unknown last. Pure. */
internal fun urgency(status: MaintenanceStatus): Long = when {
    !status.known -> Long.MAX_VALUE
    else -> minOf(status.remainingDays ?: Long.MAX_VALUE, status.remainingKm?.let { it / 40L } ?: Long.MAX_VALUE)
}

// ------------------------------------------------------------------ Araçlarım

@Composable
fun VehiclesRoute(onOpenMaintenance: () -> Unit, viewModel: VehicleViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Vehicle?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val day = today()
    PhoneScreen(title = stringResource(R.string.phone_vehicles_title)) {
        if (state.saveFailed) {
            item(key = "err") { MessageBanner(stringResource(R.string.phone_error_save), AlertTone.WARNING, viewModel::dismissError) }
        }
        val vehicles = state.vehicles
        when {
            vehicles == null -> Unit
            vehicles.isEmpty() -> item(key = "empty") {
                Column(Modifier.fillMaxWidth().phoneCard().padding(vertical = 8.dp)) {
                    EmptyView(stringResource(R.string.phone_vehicles_empty), body = stringResource(R.string.phone_vehicles_empty_body), icon = InnovaIcons.Car)
                }
            }
            else -> items(vehicles.size, key = { vehicles[it].id }) { i ->
                val v = vehicles[i]
                VehicleCard(v, active = v.id == state.activeId, onSelect = { viewModel.setActive(v.id) }, onEdit = { editing = v })
            }
        }
        item(key = "add") {
            SecondaryButton(stringResource(R.string.phone_vehicle_add), { adding = true }, Modifier.fillMaxWidth().testTag("vehicle_add"), icon = PhoneIcons.Add)
        }
        if (!vehicles.isNullOrEmpty()) {
            item(key = "maint_title") { SectionTitle(stringResource(R.string.phone_maint_title)) }
            item(key = "maint") {
                val active = state.active
                val next = state.activeMaintenance
                    .map { it to maintenanceStatus(it, active, day) }
                    .minByOrNull { urgency(it.second) }
                MaintenanceSummaryRow(next, onOpenMaintenance)
            }
        }
    }
    if (adding) {
        VehicleDialog(null, onDismiss = { adding = false }, onSave = { v -> viewModel.saveVehicle(v.copy(id = viewModel.newId())); adding = false }, onDelete = null)
    }
    editing?.let { v ->
        VehicleDialog(v, onDismiss = { editing = null }, onSave = { viewModel.saveVehicle(it); editing = null }, onDelete = { viewModel.deleteVehicle(v.id); editing = null })
    }
}

@Composable
private fun VehicleCard(v: Vehicle, active: Boolean, onSelect: () -> Unit, onEdit: () -> Unit) {
    val colors = InnovaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .phoneCard(selected = active)
            .innovaClickable(shape = PhoneCardShape, onClick = onSelect)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
            .testTag("vehicle_${v.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(InnovaIcons.Car, null, tint = if (active) colors.primary else colors.textSecondary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(v.name, style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1)
            val parts = listOfNotNull(v.year?.toString(), v.engine, v.odometerKm?.let { stringResource(R.string.phone_vehicle_km_value, kmText(it)) })
            if (parts.isNotEmpty()) Text(parts.joinToString(" • "), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1)
        }
        if (active) {
            Icon(Icons.Outlined.CheckCircle, stringResource(R.string.phone_vehicle_selected), tint = colors.primary, modifier = Modifier.size(24.dp))
        }
        InnovaIconButton(PhoneIcons.Edit, stringResource(R.string.phone_vehicle_edit_cd, v.name), onEdit, tint = colors.textSecondary)
    }
}

@Composable
private fun MaintenanceSummaryRow(next: Pair<MaintenanceItem, MaintenanceStatus>?, onOpen: () -> Unit) {
    val colors = InnovaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .phoneCard()
            .innovaClickable(shape = PhoneCardShape, onClick = onOpen)
            .padding(16.dp)
            .testTag("maintenance_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KindBadge(next?.first?.kind ?: MaintenanceKind.PERIODIC_SERVICE, overdue = next?.second?.overdue == true)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.phone_maint_title), style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            val sub = next?.let { (item, status) -> stringResource(R.string.phone_maint_next, itemTitle(item), maintenanceStatusText(item, status)) }
                ?: stringResource(R.string.phone_maint_empty)
            Text(sub, style = PhoneTheme.typography.bodySmall, color = if (next?.second?.overdue == true) colors.danger else colors.textSecondary, maxLines = 2)
        }
        Icon(InnovaIcons.Chevron, null, tint = colors.textSecondary)
    }
}

@Composable
private fun KindBadge(kind: MaintenanceKind, overdue: Boolean) {
    val colors = InnovaTheme.colors
    val tint = if (overdue) colors.danger else colors.primary
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(maintenanceKindIcon(kind), null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun VehicleDialog(initial: Vehicle?, onDismiss: () -> Unit, onSave: (Vehicle) -> Unit, onDelete: (() -> Unit)?) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var year by rememberSaveable { mutableStateOf(initial?.year?.toString().orEmpty()) }
    var engine by rememberSaveable { mutableStateOf(initial?.engine.orEmpty()) }
    var fuel by rememberSaveable { mutableStateOf(initial?.fuelType ?: FuelType.GASOLINE) }
    var km by rememberSaveable { mutableStateOf(initial?.odometerKm?.toString().orEmpty()) }
    var consumption by rememberSaveable { mutableStateOf(initial?.consumptionLPer100Km?.let { String.format(TurkishLocale, "%.1f", it) }.orEmpty()) }
    var tried by remember { mutableStateOf(false) }
    val yearValue = year.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
    val kmValue = km.trim().replace(".", "").takeIf { it.isNotEmpty() }?.toIntOrNull()
    val consumptionValue = consumption.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val yearBad = year.isNotBlank() && (yearValue == null || yearValue !in 1950..2100)
    val kmBad = km.isNotBlank() && (kmValue == null || kmValue < 0)
    val consBad = consumption.isNotBlank() && (consumptionValue == null || consumptionValue !in 1.0..40.0)
    val nameBad = name.isBlank()
    val invalid = stringResource(R.string.phone_invalid_number)
    InnovaDialog(
        title = stringResource(if (initial == null) R.string.phone_vehicle_new else R.string.phone_vehicle_edit),
        onDismiss = onDismiss,
        buttons = {
            if (onDelete != null) DangerButton(stringResource(R.string.phone_delete), onDelete)
            Spacer(Modifier.weight(1f))
            QuietButton(stringResource(R.string.phone_cancel), onDismiss)
            PrimaryButton(stringResource(R.string.phone_save), {
                tried = true
                if (!nameBad && !yearBad && !kmBad && !consBad) {
                    onSave(Vehicle(initial?.id ?: "", name.trim(), yearValue, engine.trim().ifEmpty { null }, fuel, kmValue, consumptionValue))
                }
            }, Modifier.testTag("vehicle_save"))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InnovaTextField(name, { name = it }, stringResource(R.string.phone_vehicle_name), placeholder = stringResource(R.string.phone_vehicle_name_hint), error = stringResource(R.string.phone_vehicle_name_required).takeIf { tried && nameBad }, testTag = "vehicle_name")
            InnovaTextField(year, { year = it.take(4) }, stringResource(R.string.phone_vehicle_year), keyboardType = KeyboardType.Number, error = invalid.takeIf { yearBad })
            InnovaTextField(engine, { engine = it }, stringResource(R.string.phone_vehicle_engine), placeholder = stringResource(R.string.phone_vehicle_engine_hint))
            Text(stringResource(R.string.phone_vehicle_fuel), style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            ChoiceChips(FuelType.entries.map { it to fuelTypeLabel(it) }, fuel, { fuel = it })
            InnovaTextField(km, { km = it.take(9) }, stringResource(R.string.phone_vehicle_km), keyboardType = KeyboardType.Number, error = invalid.takeIf { kmBad }, testTag = "vehicle_km")
            InnovaTextField(consumption, { consumption = it.take(5) }, stringResource(R.string.phone_vehicle_consumption), keyboardType = KeyboardType.Decimal, error = invalid.takeIf { consBad })
        }
    }
}

// ------------------------------------------------------------------ Bakım

@Composable
fun MaintenanceRoute(onBack: () -> Unit, viewModel: VehicleViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MaintenanceItem?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val day = today()
    val active = state.active
    PhoneScreen(title = stringResource(R.string.phone_maint_title), onBack = onBack, subtitle = active?.name) {
        if (state.saveFailed) {
            item(key = "err") { MessageBanner(stringResource(R.string.phone_error_save), AlertTone.WARNING, viewModel::dismissError) }
        }
        when {
            state.vehicles == null -> Unit
            active == null -> item(key = "novehicle") {
                Column(Modifier.fillMaxWidth().phoneCard().padding(vertical = 8.dp)) {
                    EmptyView(stringResource(R.string.phone_maint_no_vehicle), icon = InnovaIcons.Car)
                }
            }
            else -> {
                val items = state.activeMaintenance.map { it to maintenanceStatus(it, active, day) }.sortedBy { urgency(it.second) }
                if (items.isEmpty()) {
                    item(key = "empty") {
                        Column(Modifier.fillMaxWidth().phoneCard().padding(vertical = 8.dp)) {
                            EmptyView(stringResource(R.string.phone_maint_empty), body = stringResource(R.string.phone_maint_empty_body), icon = Icons.Outlined.Build)
                        }
                    }
                } else {
                    items(items.size, key = { items[it].first.id }) { i ->
                        val (item, status) = items[i]
                        MaintenanceCard(item, status) { editing = item }
                    }
                }
                item(key = "add") {
                    SecondaryButton(stringResource(R.string.phone_maint_add), { adding = true }, Modifier.fillMaxWidth().testTag("maint_add"), icon = PhoneIcons.Add)
                }
            }
        }
    }
    if (active != null) {
        if (adding) {
            MaintenanceDialog(null, active, day, onDismiss = { adding = false }, onSave = { viewModel.saveMaintenance(it.copy(id = viewModel.newId())); adding = false }, onDelete = null, onDone = null)
        }
        editing?.let { item ->
            MaintenanceDialog(
                item, active, day,
                onDismiss = { editing = null },
                onSave = { viewModel.saveMaintenance(it); editing = null },
                onDelete = { viewModel.deleteMaintenance(item.id); editing = null },
                onDone = { km -> viewModel.markDone(item.id, day, km); editing = null },
            )
        }
    }
}

@Composable
private fun MaintenanceCard(item: MaintenanceItem, status: MaintenanceStatus, onClick: () -> Unit) {
    val colors = InnovaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .phoneCard()
            .innovaClickable(shape = PhoneCardShape, onClick = onClick)
            .padding(16.dp)
            .testTag("maint_${item.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KindBadge(item.kind, status.overdue)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(itemTitle(item), style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1)
            val text = maintenanceStatusText(item, status)
            if (text.isNotEmpty()) Text(text, style = PhoneTheme.typography.bodySmall, color = if (status.overdue) colors.danger else colors.textSecondary)
        }
        Icon(InnovaIcons.Chevron, null, tint = colors.textSecondary)
    }
}

@Composable
private fun MaintenanceDialog(
    initial: MaintenanceItem?,
    vehicle: Vehicle,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (MaintenanceItem) -> Unit,
    onDelete: (() -> Unit)?,
    onDone: ((Int?) -> Unit)?,
) {
    var kind by rememberSaveable { mutableStateOf(initial?.kind ?: MaintenanceKind.OIL_CHANGE) }
    var title by rememberSaveable { mutableStateOf(initial?.title.orEmpty()) }
    var lastDate by rememberSaveable { mutableStateOf(formatDateInput(initial?.lastDate ?: today)) }
    var lastKm by rememberSaveable { mutableStateOf((initial?.lastKm ?: vehicle.odometerKm)?.toString().orEmpty()) }
    var intervalKm by rememberSaveable { mutableStateOf((initial?.intervalKm ?: if (initial == null) MaintenanceKind.OIL_CHANGE.defaultIntervalKm else null)?.toString().orEmpty()) }
    var intervalMonths by rememberSaveable { mutableStateOf((initial?.intervalMonths ?: if (initial == null) MaintenanceKind.OIL_CHANGE.defaultIntervalMonths else null)?.toString().orEmpty()) }
    var dueDate by rememberSaveable { mutableStateOf(initial?.dueDate?.let(::formatDateInput).orEmpty()) }
    val invalid = stringResource(R.string.phone_invalid_number)
    val badDate = stringResource(R.string.phone_maint_invalid_date)
    fun intOrNull(s: String) = s.trim().replace(".", "").takeIf { it.isNotEmpty() }?.toIntOrNull()
    val lastDateValue = parseDateInput(lastDate)
    val dueValue = parseDateInput(dueDate)
    val lastDateBad = lastDate.isNotBlank() && lastDateValue == null
    val dueBad = dueDate.isNotBlank() && dueValue == null
    val lastKmBad = lastKm.isNotBlank() && intOrNull(lastKm) == null
    val ikmBad = intervalKm.isNotBlank() && (intOrNull(intervalKm) ?: 0) <= 0
    val imBad = intervalMonths.isNotBlank() && (intOrNull(intervalMonths) ?: 0) <= 0
    val titleBad = kind == MaintenanceKind.OTHER && title.isBlank()
    val anyBad = lastDateBad || dueBad || lastKmBad || ikmBad || imBad || titleBad
    InnovaDialog(
        title = stringResource(if (initial == null) R.string.phone_maint_add else R.string.phone_maint_edit),
        onDismiss = onDismiss,
        buttons = {
            if (onDelete != null) DangerButton(stringResource(R.string.phone_delete), onDelete)
            Spacer(Modifier.weight(1f))
            QuietButton(stringResource(R.string.phone_cancel), onDismiss)
            PrimaryButton(stringResource(R.string.phone_save), {
                if (!anyBad) {
                    onSave(
                        MaintenanceItem(
                            id = initial?.id ?: "",
                            vehicleId = vehicle.id,
                            kind = kind,
                            title = title.trim().ifEmpty { null },
                            lastDate = lastDateValue,
                            lastKm = intOrNull(lastKm),
                            intervalKm = intOrNull(intervalKm),
                            intervalMonths = intOrNull(intervalMonths),
                            dueDate = dueValue,
                        ),
                    )
                }
            }, Modifier.testTag("maint_save"), enabled = !anyBad)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChips(
                MaintenanceKind.entries.map { it to maintenanceKindLabel(it) },
                kind,
                { k ->
                    kind = k
                    if (initial == null) {
                        intervalKm = k.defaultIntervalKm?.toString().orEmpty()
                        intervalMonths = k.defaultIntervalMonths?.toString().orEmpty()
                    }
                },
                testTagPrefix = "maint_kind",
            )
            if (kind == MaintenanceKind.OTHER) {
                InnovaTextField(title, { title = it }, stringResource(R.string.phone_maint_title_field))
            }
            InnovaTextField(lastDate, { lastDate = it.take(10) }, stringResource(R.string.phone_maint_last_date), keyboardType = KeyboardType.Number, error = badDate.takeIf { lastDateBad })
            InnovaTextField(lastKm, { lastKm = it.take(9) }, stringResource(R.string.phone_maint_last_km), keyboardType = KeyboardType.Number, error = invalid.takeIf { lastKmBad })
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InnovaTextField(intervalKm, { intervalKm = it.take(7) }, stringResource(R.string.phone_maint_interval_km), Modifier.weight(1f), keyboardType = KeyboardType.Number, error = invalid.takeIf { ikmBad })
                InnovaTextField(intervalMonths, { intervalMonths = it.take(3) }, stringResource(R.string.phone_maint_interval_months), Modifier.weight(1f), keyboardType = KeyboardType.Number, error = invalid.takeIf { imBad })
            }
            if (kind == MaintenanceKind.INSPECTION || kind == MaintenanceKind.INSURANCE || dueDate.isNotEmpty()) {
                InnovaTextField(dueDate, { dueDate = it.take(10) }, stringResource(R.string.phone_maint_due_date), keyboardType = KeyboardType.Number, error = badDate.takeIf { dueBad })
            }
            if (onDone != null) {
                SecondaryButton(stringResource(R.string.phone_maint_done), { onDone(intOrNull(lastKm)?.takeIf { it > (initial?.lastKm ?: -1) } ?: vehicle.odometerKm) }, Modifier.fillMaxWidth().testTag("maint_done"), icon = Icons.Outlined.CheckCircle)
            }
        }
    }
}
