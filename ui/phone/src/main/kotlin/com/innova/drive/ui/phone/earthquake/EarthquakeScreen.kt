package com.innova.drive.ui.phone.earthquake

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneClock
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.formatTime
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.common.relativeTimeText
import com.innova.drive.ui.phone.components.ChoiceChips
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.NoticeCard
import com.innova.drive.ui.phone.components.PhoneEmptyCard
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneSwitchRow
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.ValueBadge
import com.innova.drive.ui.phone.components.enterMotion
import com.innova.drive.ui.phone.settings.StepperRow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Platform side effects of the earthquake screen. */
class EarthquakeActions(
    /** Shows the Android 13+ notification permission dialog. */
    val requestNotificationPermission: () -> Unit,
    /** App notification settings (after the dialog was refused, or notifications switched off). */
    val openNotificationSettings: () -> Unit,
    val openAppSettings: () -> Unit,
)

@Composable
fun EarthquakeRoute(onBack: () -> Unit, viewModel: EarthquakeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.onNotificationPermissionResult() }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPlatform()
        viewModel.loadIfNeeded()
        onPauseOrDispose { }
    }
    EarthquakeScreen(
        state = state,
        onBack = onBack,
        vm = viewModel,
        actions = EarthquakeActions(
            requestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        .onFailure { PhoneIntents.openNotificationSettings(context) }
                } else {
                    PhoneIntents.openNotificationSettings(context)
                }
            },
            openNotificationSettings = { PhoneIntents.openNotificationSettings(context) },
            openAppSettings = { PhoneIntents.openAppSettings(context) },
        ),
    )
}

@Composable
fun EarthquakeScreen(state: EarthquakeUiState, onBack: (() -> Unit)?, vm: EarthquakeViewModel, actions: EarthquakeActions) {
    PhoneScreen(
        title = stringResource(R.string.phone_v3_quake_title),
        onBack = onBack,
        actions = { InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_refresh), { vm.refresh() }, Modifier.testTag("quake_refresh")) },
    ) {
        item(key = "disclaimer") {
            NoticeCard(
                title = stringResource(R.string.phone_v3_quake_disclaimer_title),
                body = stringResource(R.string.phone_v3_quake_disclaimer_body),
                tone = AlertTone.WARNING,
                modifier = Modifier.enterMotion(0).testTag("quake_disclaimer"),
            )
        }
        if (state.notificationsBlocked) {
            item(key = "notif_cta") {
                NoticeCard(
                    title = stringResource(R.string.phone_v3_quake_notif_missing),
                    body = stringResource(R.string.phone_v3_quake_notif_missing_body),
                    tone = AlertTone.DANGER,
                    icon = PhoneIcons.Notifications,
                    modifier = Modifier.testTag("quake_notif_cta"),
                ) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    val firstAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.notificationPermissionRequested
                    PrimaryButton(
                        stringResource(if (firstAsk) R.string.phone_v3_quake_notif_allow else R.string.phone_v3_open_notification_settings),
                        if (firstAsk) actions.requestNotificationPermission else actions.openNotificationSettings,
                        icon = PhoneIcons.Notifications,
                        modifier = Modifier.fillMaxWidth().testTag("quake_notif_button"),
                    )
                }
            }
        }
        item(key = "alerts") { AlertSettings(state.settings, state.hasLocationPermission, vm, actions) }
        item(key = "list_title") {
            SectionTitle(stringResource(R.string.phone_v3_quake_recent), supporting = stringResource(R.string.phone_v3_quake_recent_sub))
        }
        item(key = "filters") {
            ChoiceChips(
                EarthquakeLimits.filters.map { it to if (it == 0.0) stringResource(R.string.phone_v3_quake_filter_all) else stringResource(R.string.phone_v3_quake_filter_min, oneDecimal(it)) },
                state.minMagnitudeFilter,
                vm::setFilter,
                testTagPrefix = "quake_filter",
            )
        }
        when (val f = state.feed) {
            UiState.Loading -> item(key = "loading") { Panel(Modifier.fillMaxWidth()) { LoadingSkeleton(rows = 5) } }
            is UiState.Failed -> item(key = "error") {
                PhoneErrorCard(f.error, onRetry = { vm.refresh() }, onGrantLocation = actions.openAppSettings, modifier = Modifier.testTag("quake_error"))
            }
            is UiState.Ready -> {
                val prov = f.provenance
                if (f.staleError != null && prov != null) {
                    item(key = "stale") { StaleDataCaption(prov.fetchedAt, zone = LocalPhoneZone.current) }
                }
                f.data.failedSources.keys.takeIf { it.isNotEmpty() }?.let { failed ->
                    item(key = "partial") {
                        NoticeCard(
                            title = stringResource(R.string.phone_v3_quake_partial, failed.map { sourceShort(it) }.joinToString(", ")),
                            tone = AlertTone.INFO,
                            modifier = Modifier.testTag("quake_partial"),
                        )
                    }
                }
                val events = state.visibleEvents
                if (events.isEmpty()) {
                    item(key = "empty") {
                        PhoneEmptyCard(PhoneIcons.Earthquake, stringResource(R.string.phone_v3_quake_empty), body = stringResource(R.string.phone_v3_quake_empty_body))
                    }
                } else {
                    item(key = "events") {
                        SettingsGroup(null) {
                            events.forEachIndexed { i, e ->
                                if (i > 0) GroupDivider()
                                QuakeRow(e)
                            }
                        }
                    }
                }
            }
        }
        item(key = "attribution") {
            Text(
                stringResource(R.string.phone_v3_quake_attribution),
                style = InnovaTheme.typography.caption,
                color = InnovaTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = InnovaTheme.spacing.xs).testTag("quake_attribution"),
            )
        }
    }
}

@Composable
private fun AlertSettings(s: AppSettings?, hasLocation: Boolean, vm: EarthquakeViewModel, actions: EarthquakeActions) {
    SettingsGroup(stringResource(R.string.phone_v3_quake_alerts_group), footer = stringResource(R.string.phone_v3_quake_alerts_footer)) {
        if (s == null) {
            LoadingSkeleton(rows = 2)
            return@SettingsGroup
        }
        PhoneSwitchRow(
            stringResource(R.string.phone_v3_quake_alerts),
            s.earthquakeAlertsEnabled,
            vm::setAlertsEnabled,
            subtitle = stringResource(R.string.phone_v3_quake_alerts_sub),
            icon = PhoneIcons.Notifications,
            modifier = Modifier.testTag("switch_quake_alerts"),
        )
        if (s.earthquakeAlertsEnabled) {
            GroupDivider()
            StepperRow(
                stringResource(R.string.phone_v3_quake_min_mag),
                stringResource(R.string.phone_v3_quake_min_mag_sub),
                stringResource(R.string.phone_v3_quake_mag_value, oneDecimal(s.earthquakeMinMagnitude)),
                onMinus = { vm.changeMinMagnitude(-EarthquakeLimits.MAG_STEP) },
                onPlus = { vm.changeMinMagnitude(EarthquakeLimits.MAG_STEP) },
                canMinus = s.earthquakeMinMagnitude > EarthquakeLimits.MAG_MIN,
                canPlus = s.earthquakeMinMagnitude < EarthquakeLimits.MAG_MAX,
            )
            GroupDivider()
            StepperRow(
                stringResource(R.string.phone_v3_quake_distance),
                stringResource(R.string.phone_v3_quake_distance_sub),
                stringResource(R.string.phone_v3_km_value, s.earthquakeMaxDistanceKm.roundToInt()),
                onMinus = { vm.changeMaxDistance(-EarthquakeLimits.DIST_STEP) },
                onPlus = { vm.changeMaxDistance(EarthquakeLimits.DIST_STEP) },
                canMinus = s.earthquakeMaxDistanceKm > EarthquakeLimits.DIST_MIN,
                canPlus = s.earthquakeMaxDistanceKm < EarthquakeLimits.DIST_MAX,
            )
            if (!hasLocation) {
                GroupDivider()
                com.innova.drive.ui.phone.components.PhoneRow(
                    stringResource(R.string.phone_v3_quake_needs_location),
                    subtitle = stringResource(R.string.phone_v3_quake_needs_location_body),
                    icon = InnovaIcons.Places,
                    iconTint = InnovaTheme.colors.warning,
                    showChevron = true,
                    onClick = actions.openAppSettings,
                )
            }
        }
    }
}

private fun magnitudeTone(m: Double): AlertTone = when {
    m >= 5.0 -> AlertTone.DANGER
    m >= 4.0 -> AlertTone.WARNING
    else -> AlertTone.INFO
}

@Composable
private fun sourceShort(s: EarthquakeSource): String = stringResource(
    when (s) {
        EarthquakeSource.AFAD -> R.string.phone_v3_src_afad
        EarthquakeSource.KANDILLI -> R.string.phone_v3_src_kandilli
    },
)

/** Kandilli marks first automatic solutions "İlksel"; they are revised later. */
fun isProvisional(e: Earthquake): Boolean =
    e.reports.any { r -> r.solutionStatus?.trim()?.lowercase(java.util.Locale.forLanguageTag("tr"))?.startsWith("ilksel") == true } &&
        e.reports.none { it.source == EarthquakeSource.AFAD }

@Composable
private fun QuakeRow(e: Earthquake) {
    val colors = InnovaTheme.colors
    val zone = LocalPhoneZone.current
    val now = LocalPhoneClock.current.instant()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s + 2.dp).testTag("quake_${e.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ValueBadge(oneDecimal(e.magnitude), magnitudeTone(e.magnitude))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(e.place, style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val parts = listOfNotNull(
                stringResource(R.string.phone_v3_quake_when, relativeTimeText(e.time, now, zone), formatTime(e.time, zone)),
                stringResource(R.string.phone_v3_quake_depth, oneDecimal(e.depthKm)),
                e.distanceKm?.let { stringResource(R.string.phone_v3_quake_away, it.roundToInt()) },
            )
            Text(parts.joinToString(" • "), style = InnovaTheme.typography.caption, color = colors.textSecondary)
            // Each agency's own magnitude, as published.
            val byAgency = e.reports.distinctBy { it.source }.map { r ->
                stringResource(R.string.phone_v3_quake_agency_mag, sourceShort(r.source), oneDecimal(r.magnitude), r.magnitudeType)
            }.joinToString("  ·  ")
            Text(byAgency, style = InnovaTheme.typography.caption, color = colors.textTertiary)
            if (isProvisional(e)) InfoPill(stringResource(R.string.phone_v3_quake_provisional), color = colors.warning)
        }
    }
}

