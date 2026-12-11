@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.innova.drive.ui.phone.traffic

import androidx.compose.foundation.layout.FlowRow
import com.innova.drive.ui.phone.components.RowTextInset
import com.innova.drive.ui.phone.components.PhoneTheme
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.innova.drive.ui.car.state.WazeEmbed
import com.innova.drive.ui.car.ui.WazeMapLoad
import com.innova.drive.ui.car.ui.WazeMapWebView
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.common.NavigationIntents
import com.innova.drive.ui.phone.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.RowIcon
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.ListRow
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.GoogleMapsUrls
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.InnovaTextField
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.StaleDataCaption
import java.time.ZoneId

/** Route of "Ayarlar › Trafik" (registered by the phone nav graph). */
object TrafficLinks {
    const val SETTINGS = "settings/traffic"
}

/** Platform side of the keyless traffic actions; returns false instead of crashing. */
object PhoneTrafficIntents {
    /** Google Maps' own traffic layer via the official Maps URL; falls back to any handler (browser). */
    fun openTrafficMap(context: Context, center: GeoPoint?): Boolean {
        val uri = Uri.parse(GoogleMapsUrls.trafficMap(center))
        val candidates = listOf(
            Intent(Intent.ACTION_VIEW, uri).setPackage(NavigationIntents.GOOGLE_MAPS_PACKAGE),
            Intent(Intent.ACTION_VIEW, uri),
        )
        for (intent in candidates) {
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        return false
    }

    /** `google.navigation:` to the saved place: Google Maps shows live traffic and the ETA. */
    fun routeTo(context: Context, name: String, place: FavoriteLocation): Boolean =
        NavigationIntents.launch(context, NavigationTarget(name, place.location, place.address))
}

/** Actions of the keyless traffic UI (so screens are testable without starting activities). */
class TrafficActions(
    val showMap: () -> Unit,
    val routeTo: (FavoriteKind) -> Unit,
)

@Composable
fun rememberTrafficActions(state: TrafficUiState, onFailure: () -> Unit): TrafficActions {
    val context = LocalContext.current
    val homeName = stringResource(R.string.phone_traffic_home_target)
    val workName = stringResource(R.string.phone_traffic_work_target)
    return TrafficActions(
        showMap = { if (!PhoneTrafficIntents.openTrafficMap(context, state.center)) onFailure() },
        routeTo = { kind ->
            val place = state.place(kind)
            val name = if (kind == FavoriteKind.WORK) workName else homeName
            if (place == null || !PhoneTrafficIntents.routeTo(context, name, place)) onFailure()
        },
    )
}

// ------------------------------------------------------------------ home card

/** Home-screen traffic card (keyless). Hosts its own ViewModel; [onOpenSettings] opens Ayarlar › Trafik. */
@Composable
fun HomeTrafficRoute(onOpenSettings: () -> Unit, viewModel: TrafficViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshIfNeeded()
        onPauseOrDispose { }
    }
    var failed by remember { mutableStateOf(false) }
    val actions = rememberTrafficActions(state) { failed = true }
    Column {
        if (failed) {
            MessageBanner(stringResource(R.string.phone_traffic_maps_failed), AlertTone.WARNING, { failed = false }, Modifier.padding(bottom = InnovaTheme.spacing.s))
        }
        TrafficCard(state, actions, onOpenSettings)
    }
}

@Composable
fun TrafficCard(state: TrafficUiState, actions: TrafficActions, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val type = PhoneTheme.typography
    Column(modifier.fillMaxWidth().padding(top = InnovaTheme.spacing.l).testTag("home_traffic_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(InnovaIcons.Traffic)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Text(stringResource(R.string.phone_traffic_title), style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
            SecondaryButton(
                stringResource(R.string.phone_traffic_map_short),
                actions.showMap,
                icon = PhoneIcons.Map,
                modifier = Modifier.weight(1f).testTag("traffic_show_map"),
            )
            if (state.home != null) {
                SecondaryButton(
                    stringResource(R.string.phone_traffic_home_short),
                    { actions.routeTo(FavoriteKind.HOME) },
                    icon = InnovaIcons.Home,
                    modifier = Modifier.weight(1f).testTag("traffic_route_HOME"),
                )
            }
            if (state.work != null) {
                SecondaryButton(
                    stringResource(R.string.phone_traffic_work_short),
                    { actions.routeTo(FavoriteKind.WORK) },
                    icon = InnovaIcons.Navigate,
                    modifier = Modifier.weight(1f).testTag("traffic_route_WORK"),
                )
            }
        }
        if (!state.hasPlaces && state.loaded) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            Text(stringResource(R.string.phone_traffic_no_places), style = type.bodySmall, color = colors.textSecondary)
            GhostButton(stringResource(R.string.phone_traffic_set_places), onOpenSettings, icon = InnovaIcons.Places, modifier = Modifier.testTag("traffic_set_places"))
        }
        state.detail?.let { TrafficDetail(it) }
    }
}

@Composable
private fun TrafficDetail(detail: UiState<TrafficSummary>) {
    val colors = InnovaTheme.colors
    val type = PhoneTheme.typography
    Spacer(Modifier.height(InnovaTheme.spacing.m))
    Text(stringResource(R.string.phone_traffic_detail_title), style = type.label, color = colors.textSecondary)
    when (detail) {
        UiState.Loading -> InlineLoading()
        is UiState.Failed -> Text(
            if (detail.error is AppError.InvalidApiKey) stringResource(R.string.phone_traffic_detail_invalid) else appErrorMessage(detail.error),
            style = type.caption,
            color = colors.textSecondary,
            modifier = Modifier.testTag("traffic_detail_error"),
        )
        is UiState.Ready -> {
            val flow = detail.data.flow
            Text(
                if (flow != null) {
                    stringResource(R.string.phone_traffic_detail_flow, congestionLabel(flow.congestion), flow.currentSpeedKmh, flow.freeFlowSpeedKmh)
                } else {
                    stringResource(R.string.phone_traffic_detail_no_flow)
                },
                style = type.bodySmall,
                color = colors.textPrimary,
                modifier = Modifier.testTag("traffic_detail_flow"),
            )
            val n = detail.data.incidents.size
            Text(
                if (n == 0) stringResource(R.string.phone_traffic_detail_no_incidents) else stringResource(R.string.phone_traffic_detail_incidents, n),
                style = type.caption,
                color = if (n == 0) colors.textSecondary else colors.warning,
            )
            val p = detail.provenance
            if (detail.staleError != null && p != null) {
                StaleDataCaption(p.fetchedAt, zone = ZoneId.systemDefault())
            }
        }
    }
}

@Composable
private fun congestionLabel(level: CongestionLevel): String = stringResource(
    when (level) {
        CongestionLevel.FREE -> R.string.phone_congestion_FREE
        CongestionLevel.LIGHT -> R.string.phone_congestion_LIGHT
        CongestionLevel.MODERATE -> R.string.phone_congestion_MODERATE
        CongestionLevel.HEAVY -> R.string.phone_congestion_HEAVY
        CongestionLevel.STANDSTILL -> R.string.phone_congestion_STANDSTILL
        CongestionLevel.UNKNOWN -> R.string.phone_congestion_UNKNOWN
    },
)

// ------------------------------------------------------------------ Ayarlar › Trafik

@Composable
fun TrafficSettingsRoute(onBack: () -> Unit, onOpenKeys: () -> Unit, viewModel: TrafficViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    val actions = rememberTrafficActions(state) { failed = true }
    LifecycleResumeEffect(viewModel) {
        viewModel.locate()
        onPauseOrDispose { }
    }
    TrafficSettingsScreen(
        state = state,
        onRetryLocation = viewModel::locate,
        actions = actions,
        mapFailed = failed,
        onMapFailedShown = { failed = false },
        onSaveCurrent = viewModel::saveCurrentLocation,
        onSaveCoordinates = viewModel::saveCoordinates,
        onRemove = viewModel::remove,
        onMessageShown = viewModel::messageShown,
        onOpenKeys = onOpenKeys,
        onBack = onBack,
    )
}

@Composable
fun TrafficSettingsScreen(
    state: TrafficUiState,
    actions: TrafficActions,
    onSaveCurrent: (FavoriteKind) -> Unit,
    onSaveCoordinates: (FavoriteKind, String, String?) -> Boolean,
    onRemove: (FavoriteKind) -> Unit,
    onMessageShown: () -> Unit,
    onOpenKeys: () -> Unit,
    onBack: (() -> Unit)?,
    mapFailed: Boolean = false,
    onMapFailedShown: () -> Unit = {},
    onRetryLocation: () -> Unit = {},
    /** Live traffic map at the top; tests without a WebView can turn it off. */
    showLiveMap: Boolean = true,
) {
    var editing by rememberSaveable { mutableStateOf<FavoriteKind?>(null) }
    PhoneScreen(title = stringResource(R.string.phone_traffic_settings_title), onBack = onBack) {
        val msg = state.message
        if (msg != null || mapFailed) {
            item(key = "banner") {
                if (mapFailed) {
                    MessageBanner(stringResource(R.string.phone_traffic_maps_failed), AlertTone.WARNING, onMapFailedShown)
                } else if (msg != null) {
                    MessageBanner(messageText(msg), messageTone(msg), onMessageShown, Modifier.testTag("traffic_message"))
                }
            }
        }
        if (showLiveMap) {
            item(key = "live_map") { PhoneTrafficMap(state.center, state.located, onRetryLocation) }
        }
        item(key = "map") {
            SecondaryButton(
                stringResource(R.string.phone_traffic_show_map),
                actions.showMap,
                icon = PhoneIcons.Map,
                modifier = Modifier.fillMaxWidth().testTag("traffic_show_map"),
            )
        }
        item(key = "places") {
            SettingsGroup(stringResource(R.string.phone_traffic_places_title)) {
                PlaceBlock(FavoriteKind.HOME, state, onSaveCurrent, { editing = FavoriteKind.HOME }, onRemove, actions)
                GroupDivider()
                PlaceBlock(FavoriteKind.WORK, state, onSaveCurrent, { editing = FavoriteKind.WORK }, onRemove, actions)
            }
        }
        item(key = "advanced") {
            SettingsGroup(stringResource(R.string.phone_settings_advanced_group)) {
                ListRow(
                    stringResource(R.string.phone_traffic_advanced_line),
                    leading = { RowIcon(InnovaIcons.Key, tint = InnovaTheme.colors.textSecondary) },
                    showChevron = true,
                    onClick = onOpenKeys,
                    modifier = Modifier.testTag("traffic_advanced_keys"),
                )
            }
        }
    }
    editing?.let { kind ->
        CoordinatesDialog(
            kind = kind,
            initialNote = state.place(kind)?.address.orEmpty(),
            onSave = { text, note -> onSaveCoordinates(kind, text, note).also { if (it) editing = null } },
            onDismiss = { editing = null },
        )
    }
}

/**
 * Waze Live Map (official embed, no key) centred on the position. Re-centres only after moving more than
 * [WazeEmbed.RECENTER_METERS]; only embed.waze.com pages are shown (links out of the embed do nothing).
 */
@Composable
fun PhoneTrafficMap(center: GeoPoint?, located: Boolean, onRetryLocation: () -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    var shown by remember { mutableStateOf<GeoPoint?>(null) }
    LaunchedEffect(center) {
        val c = center ?: return@LaunchedEffect
        val s = shown
        if (s == null || s.distanceTo(c) > WazeEmbed.RECENTER_METERS) shown = c
    }
    var load by remember { mutableStateOf(WazeMapLoad.LOADING) }
    var generation by remember { mutableIntStateOf(0) }
    Box(
        modifier.fillMaxWidth().height(PhoneMapHeight).clip(shape).background(colors.surface).testTag("phone_traffic_map"),
        contentAlignment = Alignment.Center,
    ) {
        val point = shown
        when {
            point == null && !located -> InlineLoading()
            point == null -> MapMessage(appErrorMessage(AppError.LocationUnavailable), onRetryLocation)
            load == WazeMapLoad.FAILED -> MapMessage(stringResource(R.string.phone_traffic_live_map_failed)) {
                load = WazeMapLoad.LOADING
                generation += 1
            }
            else -> {
                key(generation) {
                    WazeMapWebView(
                        url = WazeEmbed.url(point),
                        allowTextInput = true,
                        onLoad = { load = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (load == WazeMapLoad.LOADING) {
                    InlineLoading(
                        Modifier
                            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
                            .background(colors.surfaceElevated)
                            .padding(horizontal = InnovaTheme.spacing.m),
                    )
                }
            }
        }
    }
}

private val PhoneMapHeight = 320.dp

@Composable
private fun MapMessage(text: String, onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(InnovaTheme.spacing.l)) {
        Text(text, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary, modifier = Modifier.testTag("phone_traffic_map_message"))
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        GhostButton(
            stringResource(com.innova.drive.core.design.R.string.innova_retry),
            onRetry,
            icon = InnovaIcons.Refresh,
            modifier = Modifier.testTag("phone_traffic_map_retry"),
        )
    }
}

@Composable
private fun PlaceBlock(
    kind: FavoriteKind,
    state: TrafficUiState,
    onSaveCurrent: (FavoriteKind) -> Unit,
    onEnterCoordinates: () -> Unit,
    onRemove: (FavoriteKind) -> Unit,
    actions: TrafficActions,
) {
    val place = state.place(kind)
    val title = stringResource(if (kind == FavoriteKind.WORK) R.string.phone_traffic_work else R.string.phone_traffic_home)
    Column(Modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.m).testTag("place_${kind.name}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(if (kind == FavoriteKind.WORK) InnovaIcons.Navigate else InnovaIcons.Home)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f)) {
                Text(title, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary)
                Text(
                    place?.address ?: stringResource(if (place == null) R.string.phone_traffic_not_set else R.string.phone_traffic_route_hint),
                    style = PhoneTheme.typography.bodySmall,
                    color = InnovaTheme.colors.textSecondary,
                )
            }
        }
        Column(Modifier.padding(start = RowTextInset, top = InnovaTheme.spacing.s)) {
            if (place != null) {
                SecondaryButton(
                    stringResource(if (kind == FavoriteKind.WORK) R.string.phone_traffic_to_work else R.string.phone_traffic_to_home),
                    { actions.routeTo(kind) },
                    icon = InnovaIcons.Navigate,
                    modifier = Modifier.fillMaxWidth().testTag("route_${kind.name}"),
                )
                Spacer(Modifier.height(InnovaTheme.spacing.xs))
            }
            FlowRow {
                GhostButton(
                    stringResource(R.string.phone_traffic_save_current),
                    { onSaveCurrent(kind) },
                    icon = InnovaIcons.Places,
                    enabled = state.busy == null,
                    modifier = Modifier.testTag("save_current_${kind.name}"),
                )
                GhostButton(stringResource(R.string.phone_traffic_enter_coordinates), onEnterCoordinates, modifier = Modifier.testTag("enter_coordinates_${kind.name}"))
                if (place != null) {
                    GhostButton(stringResource(R.string.phone_traffic_remove), { onRemove(kind) }, icon = PhoneIcons.Delete, modifier = Modifier.testTag("remove_${kind.name}"))
                }
            }
        }
    }
}

@Composable
private fun CoordinatesDialog(kind: FavoriteKind, initialNote: String, onSave: (String, String?) -> Boolean, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf(initialNote) }
    var invalid by remember { mutableStateOf(false) }
    InnovaDialog(
        title = stringResource(if (kind == FavoriteKind.WORK) R.string.phone_traffic_work else R.string.phone_traffic_home),
        onDismiss = onDismiss,
        icon = InnovaIcons.Places,
        buttons = {
            SecondaryButton(stringResource(R.string.phone_cancel), onDismiss)
            PrimaryButton(
                stringResource(R.string.phone_save),
                { invalid = !onSave(text, note.trim().ifEmpty { null }) },
                modifier = Modifier.testTag("coordinates_save"),
            )
        },
    ) {
        InnovaTextField(
            text,
            {
                text = it
                invalid = false
            },
            label = stringResource(R.string.phone_traffic_coordinates_label),
            placeholder = stringResource(R.string.phone_traffic_coordinates_placeholder),
            helper = stringResource(R.string.phone_traffic_coordinates_helper),
            error = if (invalid) stringResource(R.string.phone_traffic_coordinates_invalid) else null,
            keyboardType = KeyboardType.Text,
            testTag = "field_coordinates",
        )
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        InnovaTextField(note, { note = it.take(120) }, label = stringResource(R.string.phone_traffic_note_label), testTag = "field_note")
    }
}

@Composable
private fun messageText(m: TrafficMessage): String = stringResource(
    when (m) {
        TrafficMessage.SAVED_HOME -> R.string.phone_traffic_saved_home
        TrafficMessage.SAVED_WORK -> R.string.phone_traffic_saved_work
        TrafficMessage.REMOVED -> R.string.phone_traffic_removed
        TrafficMessage.NO_LOCATION -> R.string.phone_traffic_no_location
        TrafficMessage.SAVE_FAILED -> R.string.phone_traffic_save_failed
    },
)

private fun messageTone(m: TrafficMessage): AlertTone = when (m) {
    TrafficMessage.NO_LOCATION, TrafficMessage.SAVE_FAILED -> AlertTone.WARNING
    else -> AlertTone.SUCCESS
}
