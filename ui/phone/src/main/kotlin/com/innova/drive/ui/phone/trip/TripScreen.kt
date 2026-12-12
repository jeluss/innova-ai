package com.innova.drive.ui.phone.trip

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.offset
import com.innova.drive.ui.phone.components.PhoneHairline
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.core.design.components.color
import com.innova.drive.ui.phone.components.SoftIcon
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.common.NavigationIntents
import com.innova.drive.ui.phone.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.EmptyView
import com.innova.drive.ui.phone.components.ListRow
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.RowIcon
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.SectionHeader
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.TripStats
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.durationText
import com.innova.drive.ui.phone.common.formatDateTime
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.common.priceText
import com.innova.drive.ui.phone.common.speedText
import com.innova.drive.ui.phone.components.ConfirmDeleteDialog
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun TripRoute(viewModel: TripViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var mapsFailed by rememberSaveable { mutableStateOf(false) }
    val parkedName = stringResource(R.string.phone_trip_parked_title)
    TripScreen(
        state = state,
        onOpenParked = { p -> mapsFailed = !NavigationIntents.launch(context, NavigationTarget(p.note ?: parkedName, p.location)) },
        onDeleteHistory = viewModel::deleteHistory,
        mapsFailed = mapsFailed,
        onDismissMapsError = { mapsFailed = false },
    )
}

@Composable
fun TripScreen(
    state: TripUiState,
    onOpenParked: (ParkedLocation) -> Unit,
    onDeleteHistory: () -> Unit,
    mapsFailed: Boolean = false,
    onDismissMapsError: () -> Unit = {},
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val zone = LocalPhoneZone.current
    PhoneScreen(title = stringResource(R.string.phone_trip_title)) {
        if (!state.recordingEnabled) {
            item(key = "off") {
                AlertCard(InnovaIcons.Info, stringResource(R.string.phone_trip_recording_off), AlertTone.WARNING, body = stringResource(R.string.phone_trip_recording_off_body))
            }
        }
        if (mapsFailed) {
            item(key = "maps_err") { MessageBanner(stringResource(R.string.phone_trip_maps_failed), AlertTone.WARNING, onDismissMapsError) }
        }
        item(key = "parked") { ParkedCard(state.parked, zone, onOpenParked) }
        state.active?.let { a ->
            item(key = "active") { ActiveTripCard(a) }
        }
        val history = state.history
        item(key = "history_header") {
            com.innova.drive.ui.phone.components.SectionTitle(stringResource(R.string.phone_trip_history))
        }
        when {
            history == null -> item(key = "loading") { LoadingSkeleton(rows = 4) }
            history.isEmpty() -> item(key = "empty") {
                Panel(Modifier.fillMaxWidth()) {
                    EmptyView(
                        stringResource(R.string.phone_trip_empty),
                        body = stringResource(R.string.phone_trip_empty_body),
                        icon = InnovaIcons.Trip,
                        modifier = Modifier.height(200.dp),
                    )
                }
            }
            else -> {
                item(key = "history") {
                    SettingsGroup(null) {
                        history.forEachIndexed { i, t ->
                            if (i > 0) GroupDivider()
                            TripRow(t, zone)
                        }
                    }
                }
                item(key = "delete") {
                  Column {
                    QuietButton(
                        stringResource(R.string.phone_trip_delete),
                        { confirmDelete = true },
                        icon = PhoneIcons.Delete,
                        loading = state.deleting,
                        modifier = Modifier.offset(x = -InnovaTheme.spacing.s).testTag("delete_history"),
                    )
                    if (state.deleteFailed) {
                        Text(
                            stringResource(R.string.phone_trip_delete_failed),
                            style = PhoneTheme.typography.caption,
                            color = InnovaTheme.colors.warning,
                            modifier = Modifier.padding(top = InnovaTheme.spacing.s),
                        )
                    }
                  }
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.phone_trip_delete_title),
            body = stringResource(R.string.phone_trip_delete_body, state.history?.size ?: 0),
            confirmText = stringResource(R.string.phone_delete),
            onConfirm = {
                confirmDelete = false
                onDeleteHistory()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun ParkedCard(parked: ParkedLocation?, zone: java.time.ZoneId, onOpen: (ParkedLocation) -> Unit) {
    val colors = InnovaTheme.colors
    // Flat block: bare glyph, saved time, note, coordinates and one text action; hairline below.
    Column(Modifier.fillMaxWidth().testTag("parked_card")) {
        Row(Modifier.padding(top = InnovaTheme.spacing.s), verticalAlignment = Alignment.Top) {
            RowIcon(InnovaIcons.Parking)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.phone_trip_parked_title), style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary)
                if (parked != null) {
                    parked.note?.let { Text(it, style = PhoneTheme.typography.bodySmall, color = colors.textPrimary) }
                    Text(
                        formatDateTime(parked.savedAt, zone) + " · " +
                            String.format(Locale.US, "%.5f, %.5f", parked.location.latitude, parked.location.longitude),
                        style = PhoneTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                        color = colors.textTertiary,
                    )
                    GhostButton(
                        stringResource(R.string.phone_trip_open_maps),
                        { onOpen(parked) },
                        icon = PhoneIcons.Map,
                        modifier = Modifier.offset(x = -InnovaTheme.spacing.s).testTag("open_maps"),
                    )
                } else {
                    Text(stringResource(R.string.phone_trip_parked_none), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
                    Text(stringResource(R.string.phone_trip_parked_hint), style = PhoneTheme.typography.caption, color = colors.textTertiary)
                    Spacer(Modifier.height(InnovaTheme.spacing.m))
                }
            }
        }
        PhoneHairline()
    }
}

@Composable
private fun ActiveTripCard(t: TripStats) {
    val colors = InnovaTheme.colors
    Panel(Modifier.fillMaxWidth(), selected = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.phone_trip_active), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary, modifier = Modifier.weight(1f))
            StatusPill(stringResource(R.string.phone_status_live), AlertTone.SUCCESS)
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l)) {
            Metric(stringResource(R.string.phone_trip_distance), distanceText(t.distanceMeters), Modifier.weight(1f))
            Metric(stringResource(R.string.phone_trip_duration), durationText(t.totalDuration), Modifier.weight(1f))
            Metric(stringResource(R.string.phone_trip_avg), speedText(t.averageSpeedKmh), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
        Text(value, style = PhoneTheme.typography.numeric, color = InnovaTheme.colors.textPrimary, maxLines = 1)
    }
}

@Composable
private fun TripRow(t: TripStats, zone: java.time.ZoneId) {
    val parts = buildList {
        add(durationText(t.totalDuration))
        add(stringResource(R.string.phone_trip_avg_short, oneDecimal(t.averageSpeedKmh)))
        t.estimatedFuelCostTry?.let { add(stringResource(R.string.phone_trip_cost, priceText(it))) }
    }
    ListRow(
        title = formatDateTime(t.startedAt, zone),
        subtitle = parts.joinToString(" • "),
        leading = { RowIcon(InnovaIcons.Trip) },
        trailingValue = distanceText(t.distanceMeters),
        trailingCaption = stringResource(R.string.phone_trip_max, oneDecimal(t.maxSpeedKmh)),
    )
}
