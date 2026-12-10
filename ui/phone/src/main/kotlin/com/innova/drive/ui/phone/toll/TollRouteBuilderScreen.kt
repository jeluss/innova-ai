package com.innova.drive.ui.phone.toll

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.GhostButton
import com.innova.drive.core.design.components.Hairline
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.TurkishLocale
import com.innova.drive.ui.phone.common.moneyText
import com.innova.drive.ui.phone.components.ConfirmDeleteDialog
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneEmptyCard
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill

@Composable
fun TollRouteBuilderRoute(onDone: () -> Unit, viewModel: TollRouteViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TollRouteBuilderScreen(state, viewModel, onDone)
}

/**
 * Route builder: name, items (bridges/tunnels and motorway entry → exit segments), live total, save. Pickers replace
 * the content full-screen (long station lists need the room); Back steps out of them first.
 */
@Composable
fun TollRouteBuilderScreen(state: TollRouteUiState, vm: TollRouteViewModel, onDone: () -> Unit) {
    LaunchedEffect(state.save, state.delete) {
        if (state.save == ActionState.Done || state.delete == ActionState.Done) onDone()
    }
    val picker = state.picker
    BackHandler(enabled = picker != null) { vm.pickerBack() }
    if (picker != null) {
        TollPickerScreen(state, picker, vm)
    } else {
        BuilderContent(state, vm, onDone)
    }
}

@Composable
private fun BuilderContent(state: TollRouteUiState, vm: TollRouteViewModel, onBack: () -> Unit) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    PhoneScreen(
        title = stringResource(if (state.routeId == null) R.string.phone_toll_builder_new else R.string.phone_toll_builder_edit),
        onBack = onBack,
    ) {
        if (!state.ready) {
            item(key = "loading") { Panel(Modifier.fillMaxWidth()) { LoadingSkeleton(rows = 3) } }
            return@PhoneScreen
        }
        if (state.missing) {
            item(key = "missing") {
                PhoneEmptyCard(PhoneIcons.SavedRoute, stringResource(R.string.phone_toll_route_missing), Modifier.testTag("toll_route_missing"))
            }
            return@PhoneScreen
        }
        item(key = "name") {
            InnovaTextField(
                value = state.name,
                onValueChange = vm::setName,
                label = stringResource(R.string.phone_toll_name_label),
                placeholder = stringResource(R.string.phone_toll_name_placeholder),
                imeAction = ImeAction.Done,
                testTag = "toll_name",
            )
        }
        item(key = "items_header") { SectionTitle(stringResource(R.string.phone_toll_items)) }
        item(key = "items") {
            if (state.items.isEmpty()) {
                Panel(Modifier.fillMaxWidth().testTag("toll_items_empty")) {
                    Text(stringResource(R.string.phone_toll_items_empty), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
                }
            } else {
                SettingsGroup(null) {
                    val includedIds = state.items.flatMap { it.tariff?.includedCrossingIds.orEmpty() }.toSet()
                    state.items.forEachIndexed { i, item ->
                        if (i > 0) GroupDivider()
                        BuilderItemRow(item, includedInFare = (item.item as? TollRouteItem.Crossing)?.crossingId in includedIds, onRemove = { vm.remove(item.key) })
                    }
                }
            }
        }
        item(key = "add") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                SecondaryButton(stringResource(R.string.phone_toll_add_crossing), vm::openCrossingPicker, Modifier.weight(1f).testTag("toll_add_crossing"), icon = PhoneIcons.Add)
                SecondaryButton(stringResource(R.string.phone_toll_add_motorway), vm::openMotorwayPicker, Modifier.weight(1f).testTag("toll_add_motorway"), icon = PhoneIcons.Add)
            }
        }
        state.estimate?.let { estimate ->
            item(key = "total") { TotalCard(estimate, onRetry = vm::retryEstimate) }
        }
        item(key = "save") {
            Column(verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                PrimaryButton(
                    stringResource(R.string.phone_save),
                    vm::save,
                    Modifier.fillMaxWidth().testTag("toll_save"),
                    icon = PhoneIcons.Save,
                    enabled = state.canSave,
                    loading = state.save == ActionState.Running,
                )
                if (state.save is ActionState.Failed) {
                    MessageBanner(stringResource(R.string.phone_toll_save_failed), AlertTone.WARNING, vm::dismissActionError, Modifier.testTag("toll_save_failed"))
                }
                if (state.routeId != null) {
                    GhostButton(
                        stringResource(R.string.phone_toll_delete_route),
                        { confirmDelete = true },
                        Modifier.fillMaxWidth().testTag("toll_delete_route"),
                        icon = PhoneIcons.Delete,
                        enabled = state.delete != ActionState.Running,
                    )
                    if (state.delete is ActionState.Failed) {
                        MessageBanner(stringResource(R.string.phone_toll_delete_failed), AlertTone.WARNING, vm::dismissActionError, Modifier.testTag("toll_delete_failed"))
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_toll_delete_title),
            body = stringResource(R.string.phone_toll_delete_body, state.name),
            confirmText = stringResource(R.string.phone_delete),
            onConfirm = {
                confirmDelete = false
                vm.deleteRoute()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun BuilderItemRow(item: TollBuilderItem, includedInFare: Boolean, onRemove: () -> Unit) {
    val colors = InnovaTheme.colors
    val t = item.tariff
    val (title, subtitle) = when (val i = item.item) {
        is TollRouteItem.Crossing -> (t?.route ?: i.crossingId) to (t?.let { nightBandsText(it) })
        is TollRouteItem.Motorway -> (t?.route ?: stringResource(R.string.phone_toll_segment, i.entry, i.exit)) to
            (if (t != null) stringResource(R.string.phone_toll_segment, i.entry, i.exit) else null)
    }
    Row(
        Modifier.fillMaxWidth().padding(start = InnovaTheme.spacing.m, top = InnovaTheme.spacing.s, bottom = InnovaTheme.spacing.s).testTag("toll_item_${item.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(if (item.item is TollRouteItem.Motorway) PhoneIcons.Motorway else PhoneIcons.Toll)
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            when {
                t == null -> StatusPill(stringResource(R.string.phone_toll_not_in_tariff), AlertTone.WARNING, Modifier.padding(top = InnovaTheme.spacing.xs).testTag("toll_unresolved_${item.key}"))
                includedInFare -> StatusPill(stringResource(R.string.phone_toll_included_in_fare), AlertTone.SUCCESS, Modifier.padding(top = InnovaTheme.spacing.xs).testTag("toll_absorbed_${item.key}"))
                else -> BridgeRulePills(t, item.key.toString())
            }
        }
        if (t != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            PriceText(moneyText(t.class1PriceTry))
        }
        InnovaIconButton(InnovaIcons.Close, stringResource(R.string.phone_toll_remove), onRemove, Modifier.testTag("toll_remove_${item.key}"), iconSize = InnovaTheme.sizes.iconSmall)
    }
}

/** Live total: what is charged, in order, including bridges a fare requires separately. */
@Composable
private fun TotalCard(estimate: UiState<TollEstimate>, onRetry: () -> Unit) {
    val colors = InnovaTheme.colors
    when (estimate) {
        UiState.Loading -> Panel(Modifier.fillMaxWidth()) { InlineLoading() }
        is UiState.Failed -> PhoneErrorCard(estimate.error, Modifier.testTag("toll_total_error"), onRetry = onRetry)
        is UiState.Ready -> {
            val e = estimate.data
            Panel(Modifier.fillMaxWidth().testTag("toll_total_card"), contentPadding = PaddingValues(InnovaTheme.spacing.l)) {
                e.lines.forEachIndexed { i, line ->
                    Row(Modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tariffTitle(line.tariff), style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (line.addedForRoute) {
                                StatusPill(stringResource(R.string.phone_toll_auto_added), AlertTone.INFO, Modifier.padding(top = InnovaTheme.spacing.xxs).testTag("toll_line_auto_${line.tariff.id}"))
                            } else if (line.tariff.includedCrossingIds.isNotEmpty()) {
                                StatusPill(stringResource(R.string.phone_toll_bridge_included), AlertTone.SUCCESS, Modifier.padding(top = InnovaTheme.spacing.xxs))
                            }
                        }
                        Spacer(Modifier.width(InnovaTheme.spacing.s))
                        Text(moneyText(line.priceTry), style = InnovaTheme.typography.numeric, color = colors.textSecondary, maxLines = 1, modifier = Modifier.testTag("toll_line_$i"))
                    }
                }
                Hairline(Modifier.padding(vertical = InnovaTheme.spacing.s))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.phone_toll_total),
                        style = InnovaTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    PriceText(moneyText(e.totalTry), Modifier.testTag("toll_total"), large = true)
                }
                if (e.unresolved.isNotEmpty()) {
                    StatusPill(stringResource(R.string.phone_toll_not_in_tariff), AlertTone.WARNING, Modifier.padding(top = InnovaTheme.spacing.s))
                }
                e.tariffDate?.let { date -> TariffDateLine(date, Modifier.padding(top = InnovaTheme.spacing.s)) }
            }
        }
    }
}

// ------------------------------------------------------------------ pickers

@Composable
private fun TollPickerScreen(state: TollRouteUiState, picker: TollPicker, vm: TollRouteViewModel) {
    var query by rememberSaveable(picker::class.simpleName, (picker as? TollPicker.Exit)?.entry) { mutableStateOf("") }
    val (title, subtitle) = when (picker) {
        TollPicker.Crossing -> stringResource(R.string.phone_toll_pick_crossing) to null
        TollPicker.Motorway -> stringResource(R.string.phone_toll_pick_motorway) to null
        is TollPicker.Entry -> stringResource(R.string.phone_toll_pick_entry) to picker.motorway.name
        is TollPicker.Exit -> stringResource(R.string.phone_toll_pick_exit) to stringResource(R.string.phone_toll_from_entry, picker.entry)
    }
    PhoneScreen(title = title, subtitle = subtitle, onBack = vm::pickerBack, actions = {
        InnovaIconButton(InnovaIcons.Close, stringResource(R.string.phone_dismiss), vm::closePicker, Modifier.testTag("toll_picker_close"))
    }) {
        when (picker) {
            TollPicker.Crossing -> pickerList(state.crossings, vm::retryPicker) { list ->
                item(key = "crossings") {
                    SettingsGroup(null) {
                        list.forEachIndexed { i, t ->
                            if (i > 0) GroupDivider()
                            CrossingRow(t, Modifier.testTag("toll_pick_crossing_${t.id}"), onClick = { vm.pickCrossing(t) })
                        }
                    }
                }
            }
            TollPicker.Motorway -> pickerList(state.motorways, vm::retryPicker) { list ->
                item(key = "motorways") {
                    SettingsGroup(null) {
                        list.forEachIndexed { i, m ->
                            if (i > 0) GroupDivider()
                            PhoneRow(m.name, icon = PhoneIcons.Motorway, showChevron = true, onClick = { vm.pickMotorway(m) }, modifier = Modifier.testTag("toll_pick_motorway_${m.id}"))
                        }
                    }
                }
            }
            is TollPicker.Entry -> pickerList(picker.entries, vm::retryPicker) { list ->
                searchField(list.size, query) { query = it }
                val shown = list.filter { matches(it, query) }
                item(key = "entries") {
                    StationGroup(shown) {
                        shown.forEachIndexed { i, station ->
                            if (i > 0) GroupDivider()
                            PhoneRow(station, showChevron = true, onClick = { vm.pickEntry(station) }, modifier = Modifier.testTag("toll_pick_entry_$station"))
                        }
                    }
                }
            }
            is TollPicker.Exit -> pickerList(picker.exits, vm::retryPicker) { list ->
                searchField(list.size, query) { query = it }
                val shown = list.filter { matches(it.exit.orEmpty(), query) }
                item(key = "exits") {
                    StationGroup(shown) {
                        shown.forEachIndexed { i, fare ->
                            if (i > 0) GroupDivider()
                            ExitRow(fare, onClick = { vm.pickExit(fare) })
                        }
                    }
                }
            }
        }
    }
}

private fun matches(station: String, query: String): Boolean =
    query.isBlank() || station.lowercase(TurkishLocale).contains(query.trim().lowercase(TurkishLocale))

private const val SEARCH_FROM = 8

private fun androidx.compose.foundation.lazy.LazyListScope.searchField(size: Int, query: String, onChange: (String) -> Unit) {
    if (size < SEARCH_FROM) return
    item(key = "search") {
        InnovaTextField(
            value = query,
            onValueChange = onChange,
            label = stringResource(R.string.phone_toll_search),
            leadingIcon = InnovaIcons.Search,
            imeAction = ImeAction.Search,
            testTag = "toll_search",
        )
    }
}

@Composable
private fun <T> StationGroup(shown: List<T>, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    if (shown.isEmpty()) {
        Panel(Modifier.fillMaxWidth().testTag("toll_no_match")) {
            Text(stringResource(R.string.phone_toll_no_match), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
        }
    } else {
        SettingsGroup(null, content = content)
    }
}

private fun <T> androidx.compose.foundation.lazy.LazyListScope.pickerList(
    state: UiState<List<T>>,
    onRetry: () -> Unit,
    ready: androidx.compose.foundation.lazy.LazyListScope.(List<T>) -> Unit,
) {
    when (state) {
        UiState.Loading -> item(key = "picker_loading") { Panel(Modifier.fillMaxWidth()) { LoadingSkeleton(rows = 5, withLeading = false) } }
        is UiState.Failed -> item(key = "picker_error") { PhoneErrorCard(state.error, Modifier.testTag("toll_picker_error"), onRetry = onRetry) }
        is UiState.Ready -> ready(state.data)
    }
}

@Composable
private fun ExitRow(fare: TollTariff, onClick: () -> Unit) {
    val exit = fare.exit.orEmpty()
    PhoneRow(
        title = exit,
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                PriceText(moneyText(fare.class1PriceTry))
                BridgeRulePills(fare, "exit_$exit")
            }
        },
        onClick = onClick,
        modifier = Modifier.testTag("toll_pick_exit_$exit"),
    )
}
