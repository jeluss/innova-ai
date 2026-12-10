package com.innova.drive.ui.phone.toll

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.TintedIconCircle
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollKind
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.TollTimeBand
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.formatClock
import com.innova.drive.ui.phone.common.formatNumericDate
import com.innova.drive.ui.phone.common.moneyText
import com.innova.drive.ui.phone.components.ConfirmDeleteDialog
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneEmptyCard
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.enterMotion
import java.time.LocalTime

@Composable
fun TollRoute(
    onBack: () -> Unit,
    /** Opens the route builder; null = new route. */
    onOpenRoute: (String?) -> Unit,
    viewModel: TollViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.loadIfNeeded()
        onPauseOrDispose { }
    }
    TollScreen(
        state = state,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onNewRoute = { onOpenRoute(null) },
        onEditRoute = { onOpenRoute(it) },
        onDeleteRoute = viewModel::delete,
        onDismissDeleteFailure = viewModel::dismissDeleteFailure,
    )
}

/**
 * "Geçiş ücreti": saved routes with their totals (also on the car screen), then bridge and tunnel prices for an
 * otomobil, closed by the tariff date.
 */
@Composable
fun TollScreen(
    state: TollUiState,
    onBack: (() -> Unit)?,
    onRefresh: () -> Unit,
    onNewRoute: () -> Unit,
    onEditRoute: (String) -> Unit,
    onDeleteRoute: (String) -> Unit,
    onDismissDeleteFailure: () -> Unit,
) {
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }
    PhoneScreen(
        title = stringResource(R.string.phone_toll_title),
        onBack = onBack,
        actions = { InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_refresh), onRefresh, Modifier.testTag("toll_refresh")) },
    ) {
        item(key = "routes_header") {
            SectionTitle(
                stringResource(R.string.phone_toll_routes),
                trailing = {
                    InnovaIconButton(PhoneIcons.Add, stringResource(R.string.phone_toll_new_route), onNewRoute, Modifier.testTag("toll_new_route_icon"))
                },
            )
        }
        if (state.deleteFailed) {
            item(key = "delete_failed") {
                MessageBanner(stringResource(R.string.phone_toll_delete_failed), AlertTone.WARNING, onDismissDeleteFailure, Modifier.testTag("toll_delete_failed"))
            }
        }
        when (val r = state.routes) {
            UiState.Loading -> item(key = "routes_loading") { Panel(Modifier.fillMaxWidth()) { LoadingSkeleton(rows = 1) } }
            is UiState.Failed -> item(key = "routes_error") { PhoneErrorCard(r.error, Modifier.testTag("toll_routes_error"), onRetry = onRefresh) }
            is UiState.Ready -> if (r.data.isEmpty()) {
                item(key = "routes_empty") {
                    PhoneEmptyCard(
                        PhoneIcons.SavedRoute,
                        stringResource(R.string.phone_toll_routes_empty),
                        Modifier.enterMotion(0).testTag("toll_routes_empty"),
                        body = stringResource(R.string.phone_toll_routes_empty_body),
                        actionText = stringResource(R.string.phone_toll_new_route),
                        onAction = onNewRoute,
                    )
                }
            } else {
                r.data.forEachIndexed { i, summary ->
                    item(key = "route_${summary.route.id}") {
                        SavedRouteCard(summary, Modifier.enterMotion(i), onEdit = { onEditRoute(summary.route.id) }, onDelete = { confirmDelete = summary.route.id })
                    }
                }
            }
        }
        item(key = "crossings_header") { SectionTitle(stringResource(R.string.phone_toll_crossings)) }
        when (val c = state.crossings) {
            UiState.Loading -> item(key = "crossings_loading") { Panel(Modifier.fillMaxWidth()) { LoadingSkeleton(rows = 4) } }
            is UiState.Failed -> item(key = "crossings_error") { PhoneErrorCard(c.error, Modifier.testTag("toll_crossings_error"), onRetry = onRefresh) }
            is UiState.Ready -> {
                val prov = c.provenance
                if (c.staleError != null && prov != null) {
                    item(key = "crossings_stale") { TollStaleCaption(prov) }
                }
                item(key = "crossings") {
                    SettingsGroup(null, Modifier.enterMotion(2)) {
                        c.data.forEachIndexed { i, t ->
                            if (i > 0) GroupDivider()
                            CrossingRow(t, Modifier.testTag("toll_crossing_${t.id}"))
                        }
                    }
                }
                latestTariffDate(c.data)?.let { date ->
                    item(key = "tariff_date") { TariffDateLine(date) }
                }
            }
        }
    }
    val deleting = (state.routes as? UiState.Ready)?.data?.firstOrNull { it.route.id == confirmDelete }
    if (deleting != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_toll_delete_title),
            body = stringResource(R.string.phone_toll_delete_body, deleting.route.name),
            confirmText = stringResource(R.string.phone_delete),
            onConfirm = {
                onDeleteRoute(deleting.route.id)
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

// ------------------------------------------------------------------ pieces shared with the builder

/** Bands outside the daytime price (Avrasya Tüneli night), as "Gece 00:00–04:59 • 140,00 ₺". */
@Composable
internal fun nightBandsText(t: TollTariff): String? {
    val night = t.timeBands.filterNot { it.contains(LocalTime.NOON) }
    if (night.isEmpty()) return null
    val parts = ArrayList<String>(night.size)
    for (band in night) parts += nightBandText(band)
    return parts.joinToString(" • ")
}

@Composable
private fun nightBandText(band: TollTimeBand): String =
    stringResource(R.string.phone_toll_night, formatClock(band.from), formatClock(band.to), moneyText(band.class1PriceTry))

/** Display name of a fare: bridge/tunnel name, or "Giriş → Çıkış" for a motorway segment. */
@Composable
internal fun tariffTitle(t: TollTariff): String =
    if (t.kind == TollKind.MOTORWAY && t.entry != null && t.exit != null) stringResource(R.string.phone_toll_segment, t.entry!!, t.exit!!) else t.route

@Composable
internal fun PriceText(text: String, modifier: Modifier = Modifier, large: Boolean = false) {
    Text(
        text,
        style = if (large) {
            InnovaTheme.typography.headline.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)
        } else {
            InnovaTheme.typography.numeric.copy(fontWeight = FontWeight.SemiBold)
        },
        color = InnovaTheme.colors.textPrimary,
        maxLines = 1,
        modifier = modifier,
    )
}

/** "Tarife: 01.07.2026" — plain, small, no narration. */
@Composable
internal fun TariffDateLine(date: java.time.LocalDate, modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.phone_toll_tariff_date, formatNumericDate(date)),
        style = InnovaTheme.typography.caption,
        color = InnovaTheme.colors.textTertiary,
        modifier = modifier.padding(start = InnovaTheme.spacing.xs).testTag("toll_tariff_date"),
    )
}

/** Prices served from the last good copy (operator unreachable): "Son güncelleme 10.12.2026". */
@Composable
internal fun TollStaleCaption(prov: DataProvenance, modifier: Modifier = Modifier) {
    val date = prov.fetchedAt.atZone(LocalPhoneZone.current).toLocalDate()
    Row(modifier.padding(start = InnovaTheme.spacing.xs).testTag("toll_stale"), verticalAlignment = Alignment.CenterVertically) {
        Icon(InnovaIcons.Offline, null, tint = InnovaTheme.colors.warning, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.xs))
        Text(stringResource(R.string.phone_toll_stale, formatNumericDate(date)), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.warning)
    }
}

@Composable
internal fun CrossingRow(t: TollTariff, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    PhoneRow(
        title = t.route,
        subtitle = nightBandsText(t),
        icon = PhoneIcons.Toll,
        trailing = { PriceText(moneyText(t.class1PriceTry)) },
        onClick = onClick,
        modifier = modifier,
    )
}

/** Small pills under a fare: "köprü dahil" / "köprü ayrıca". */
@Composable
internal fun BridgeRulePills(t: TollTariff, keyTag: String) {
    if (t.includedCrossingIds.isEmpty() && t.separateCrossingIds.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs), modifier = Modifier.padding(top = InnovaTheme.spacing.xs)) {
        if (t.includedCrossingIds.isNotEmpty()) {
            StatusPill(stringResource(R.string.phone_toll_bridge_included), AlertTone.SUCCESS, Modifier.testTag("toll_included_$keyTag"))
        }
        if (t.separateCrossingIds.isNotEmpty()) {
            StatusPill(stringResource(R.string.phone_toll_bridge_separate), AlertTone.INFO, Modifier.testTag("toll_separate_$keyTag"))
        }
    }
}

@Composable
private fun SavedRouteCard(summary: TollRouteSummary, modifier: Modifier, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = InnovaTheme.colors
    val id = summary.route.id
    Panel(
        modifier.fillMaxWidth().testTag("toll_route_$id"),
        onClick = onEdit,
        onClickLabel = stringResource(R.string.phone_toll_edit),
        contentPadding = PaddingValues(start = InnovaTheme.spacing.l, top = InnovaTheme.spacing.m, bottom = InnovaTheme.spacing.m, end = InnovaTheme.spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconCircle(PhoneIcons.SavedRoute, AlertTone.INFO, size = 40.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(
                    summary.route.name,
                    style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                when (val e = summary.estimate) {
                    UiState.Loading -> InlineLoading(Modifier.padding(top = InnovaTheme.spacing.xs))
                    is UiState.Failed -> StatusPill(stringResource(R.string.phone_toll_route_outdated), AlertTone.WARNING, Modifier.padding(top = InnovaTheme.spacing.xs).testTag("toll_route_outdated_$id"))
                    is UiState.Ready -> {
                        Text(
                            e.data.lines.map { tariffTitle(it.tariff) }.joinToString(" + "),
                            style = InnovaTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (e.data.isOutdated()) {
                            StatusPill(stringResource(R.string.phone_toll_route_outdated), AlertTone.WARNING, Modifier.padding(top = InnovaTheme.spacing.xs).testTag("toll_route_outdated_$id"))
                        }
                    }
                }
            }
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            (summary.estimate as? UiState.Ready<TollEstimate>)?.let { PriceText(moneyText(it.data.totalTry), Modifier.testTag("toll_route_total_$id")) }
            InnovaIconButton(PhoneIcons.Delete, stringResource(R.string.phone_delete), onDelete, Modifier.testTag("toll_route_delete_$id"), iconSize = InnovaTheme.sizes.iconSmall)
        }
    }
}
