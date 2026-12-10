package com.innova.drive.ui.phone.pharmacy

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.common.NavigationIntents
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.StaleDataCaption
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.formatDayMonth
import com.innova.drive.ui.phone.common.formatClock
import com.innova.drive.ui.phone.components.ChoiceChips
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.HeroHeader
import com.innova.drive.ui.phone.components.HeroPanel
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.NoticeCard
import com.innova.drive.ui.phone.components.PhoneEmptyCard
import com.innova.drive.ui.phone.components.PhoneErrorCard
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.components.enterMotion

/** Side effects of the pharmacy screen; return false when nothing could handle them. */
class PharmacyActions(
    val call: (String) -> Boolean,
    val navigate: (Pharmacy) -> Boolean,
    val openUrl: (String) -> Boolean,
    val openAppSettings: () -> Unit,
)

@Composable
fun PharmacyRoute(onBack: () -> Unit, viewModel: PharmacyViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.loadIfNeeded()
        onPauseOrDispose { }
    }
    PharmacyScreen(
        state = state,
        onBack = onBack,
        onSelect = viewModel::select,
        onRefresh = { viewModel.refresh() },
        actions = PharmacyActions(
            call = { PhoneIntents.dial(context, it) },
            navigate = { p ->
                val loc = p.location
                when {
                    loc != null -> NavigationIntents.launch(context, NavigationTarget(p.name, loc, p.address))
                    p.address != null -> PhoneIntents.mapSearch(context, listOfNotNull(p.name, p.address, p.district).joinToString(", "))
                    else -> false
                }
            },
            openUrl = { PhoneIntents.openUrl(context, it) },
            openAppSettings = { PhoneIntents.openAppSettings(context) },
        ),
    )
}

@Composable
fun PharmacyScreen(
    state: PharmacyUiState,
    onBack: (() -> Unit)?,
    onSelect: (PharmacyMode) -> Unit,
    onRefresh: () -> Unit,
    actions: PharmacyActions,
) {
    // Where the last call/navigate/open failed: shown right there, so it is never scrolled out of view.
    var failedAt by rememberSaveable { mutableStateOf<String?>(null) }
    PhoneScreen(
        title = stringResource(R.string.phone_v3_pharmacy_title),
        onBack = onBack,
        actions = { InnovaIconButton(InnovaIcons.Refresh, stringResource(R.string.phone_refresh), onRefresh, Modifier.testTag("pharmacy_refresh")) },
    ) {
        item(key = "verify") {
            NoticeCard(
                title = stringResource(R.string.phone_v3_pharmacy_verify),
                body = stringResource(R.string.phone_v3_pharmacy_verify_body),
                tone = AlertTone.WARNING,
                icon = PhoneIcons.Call,
                modifier = Modifier.enterMotion(0).testTag("pharmacy_verify"),
            )
        }
        item(key = "modes") {
            val options = buildList {
                add(PharmacyMode.Auto to stringResource(R.string.phone_v3_pharmacy_mode_auto))
                state.coverage.forEach { add(PharmacyMode.Province(it.plateCode) to it.provinceName) }
                add(PharmacyMode.Osm to stringResource(R.string.phone_v3_pharmacy_mode_osm))
            }
            ChoiceChips(options, state.mode, onSelect, testTagPrefix = "pharmacy_mode", tagOf = { it.key() })
        }
        when (val c = state.content) {
            UiState.Loading -> item(key = "loading") { Panel(Modifier.fillMaxWidth()) { LoadingSkeleton(rows = 4) } }
            is UiState.Failed -> item(key = "error") {
                PhoneErrorCard(c.error, onRetry = onRetry(onRefresh), onGrantLocation = actions.openAppSettings, modifier = Modifier.testTag("pharmacy_error"))
            }
            is UiState.Ready -> {
                val list = c.data
                item(key = "hero") { ListHeader(list, state) }
                val prov = c.provenance
                if (c.staleError != null && prov != null) {
                    item(key = "stale") { StaleDataCaption(prov.fetchedAt, zone = LocalPhoneZone.current) }
                }
                if (list.pharmacies.isEmpty()) {
                    item(key = "empty") {
                        PhoneEmptyCard(
                            InnovaIcons.Pharmacy,
                            stringResource(if (list.onDuty != null) R.string.phone_v3_pharmacy_empty_duty else R.string.phone_v3_pharmacy_empty_osm),
                            body = stringResource(R.string.phone_v3_pharmacy_empty_body),
                            actionText = if (list.onDuty != null) stringResource(R.string.phone_v3_pharmacy_show_osm) else null,
                            onAction = if (list.onDuty != null) ({ onSelect(PharmacyMode.Osm) }) else null,
                        )
                    }
                } else {
                    list.pharmacies.forEachIndexed { i, p ->
                        item(key = "ph_${p.id}") {
                            PharmacyCard(
                                p,
                                Modifier.enterMotion(i + 1),
                                failed = failedAt == p.id,
                                onDismissFailure = { failedAt = null },
                                onCall = { phone -> failedAt = if (actions.call(phone)) null else p.id },
                                onNavigate = { failedAt = if (actions.navigate(p)) null else p.id },
                            )
                        }
                    }
                }
            }
        }
        item(key = "coverage_title") { SectionTitle(stringResource(R.string.phone_v3_pharmacy_coverage), supporting = stringResource(R.string.phone_v3_pharmacy_coverage_sub)) }
        if (failedAt == COVERAGE) {
            item(key = "coverage_failed") { MessageBanner(stringResource(R.string.phone_v3_action_failed), AlertTone.WARNING, { failedAt = null }) }
        }
        item(key = "coverage") { CoverageList(state.coverage, onOpen = { failedAt = if (actions.openUrl(it)) null else COVERAGE }) }
        item(key = "osm_attr") {
            Text(
                stringResource(R.string.phone_v3_osm_attribution),
                style = InnovaTheme.typography.caption,
                color = InnovaTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = InnovaTheme.spacing.xs),
            )
        }
    }
}

private fun onRetry(onRefresh: () -> Unit): () -> Unit = onRefresh

@Composable
private fun ListHeader(list: PharmacyList, state: PharmacyUiState) {
    val duty = list.onDuty
    if (duty != null) {
        HeroPanel(Modifier.testTag("pharmacy_duty_header"), accent = InnovaTheme.colors.success) {
            HeroHeader(
                icon = InnovaIcons.Pharmacy,
                tone = AlertTone.SUCCESS,
                eyebrow = duty.dutyDate?.let { stringResource(R.string.phone_v3_pharmacy_duty_date, formatDayMonth(it)) }
                    ?: stringResource(R.string.phone_v3_pharmacy_duty_eyebrow),
                title = stringResource(R.string.phone_v3_pharmacy_duty_title, duty.coverage.provinceName),
            )
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Text(
                stringResource(R.string.phone_v3_pharmacy_source, duty.coverage.sourceName),
                style = InnovaTheme.typography.caption,
                color = InnovaTheme.colors.textSecondary,
            )
            Text(duty.coverage.attribution, style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textTertiary)
        }
    } else {
        NoticeCard(
            title = stringResource(R.string.phone_v3_pharmacy_unknown_title),
            body = stringResource(
                when (list.fallback) {
                    FallbackReason.PROVINCE_NOT_COVERED -> R.string.phone_v3_pharmacy_fallback_not_covered
                    FallbackReason.PROVINCE_UNKNOWN -> R.string.phone_v3_pharmacy_fallback_unknown
                    else -> R.string.phone_v3_pharmacy_fallback_user
                },
            ),
            tone = AlertTone.INFO,
            icon = InnovaIcons.Info,
            modifier = Modifier.testTag("pharmacy_fallback"),
        )
    }
    if (!state.hasLocationPermission) {
        Text(
            stringResource(R.string.phone_v3_pharmacy_no_location_distance),
            style = InnovaTheme.typography.caption,
            color = InnovaTheme.colors.textTertiary,
            modifier = Modifier.padding(top = InnovaTheme.spacing.s, start = InnovaTheme.spacing.xs),
        )
    }
}

private const val COVERAGE = "coverage"

@Composable
private fun PharmacyCard(
    p: Pharmacy,
    modifier: Modifier,
    failed: Boolean,
    onDismissFailure: () -> Unit,
    onCall: (String) -> Unit,
    onNavigate: () -> Unit,
) {
    val colors = InnovaTheme.colors
    Panel(modifier.fillMaxWidth().testTag("pharmacy_${p.id}")) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = InnovaTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val place = listOfNotNull(p.district, p.distanceMeters?.let { distanceText(it) }).joinToString(" • ")
                if (place.isNotEmpty()) Text(place, style = InnovaTheme.typography.caption, color = colors.textSecondary)
            }
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            if (p.dutyStatus == PharmacyDutyStatus.ON_DUTY) {
                StatusPill(stringResource(R.string.phone_v3_pharmacy_on_duty), AlertTone.SUCCESS)
            }
        }
        if (p.dutyStatus == PharmacyDutyStatus.UNKNOWN) {
            Spacer(Modifier.height(InnovaTheme.spacing.xs))
            StatusPill(stringResource(R.string.phone_v3_pharmacy_status_unknown), AlertTone.INFO, Modifier.testTag("status_unknown"))
        }
        p.address?.let {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            Text(it, style = InnovaTheme.typography.bodySmall, color = colors.textPrimary)
        }
        p.note?.let {
            Text(it, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, modifier = Modifier.padding(top = InnovaTheme.spacing.xs))
        }
        p.duty?.startsAt?.let { start ->
            Text(
                // Source-local time, shown exactly as published (no zone conversion).
                stringResource(R.string.phone_v3_pharmacy_duty_from, formatDayMonth(start.toLocalDate()), formatClock(start.toLocalTime())),
                style = InnovaTheme.typography.caption,
                color = colors.textTertiary,
                modifier = Modifier.padding(top = InnovaTheme.spacing.xs),
            )
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
            val phone = p.phone
            PrimaryButton(
                stringResource(R.string.phone_v3_pharmacy_call),
                { if (phone != null) onCall(phone) },
                icon = PhoneIcons.Call,
                enabled = phone != null,
                modifier = Modifier.weight(1f).testTag("call_${p.id}"),
            )
            SecondaryButton(
                stringResource(R.string.phone_v3_pharmacy_navigate),
                onNavigate,
                icon = InnovaIcons.Navigate,
                enabled = p.location != null || p.address != null,
                modifier = Modifier.weight(1f).testTag("nav_${p.id}"),
            )
        }
        if (failed) {
            MessageBanner(
                stringResource(R.string.phone_v3_action_failed),
                AlertTone.WARNING,
                onDismissFailure,
                Modifier.padding(top = InnovaTheme.spacing.s).testTag("action_failed_${p.id}"),
            )
        }
        Text(
            stringResource(R.string.phone_v3_pharmacy_source, p.sourceName),
            style = InnovaTheme.typography.caption,
            color = colors.textTertiary,
            modifier = Modifier.padding(top = InnovaTheme.spacing.s),
        )
    }
}

@Composable
private fun CoverageList(coverage: List<PharmacyCoverage>, onOpen: (String) -> Unit) {
    SettingsGroup(null, footer = stringResource(R.string.phone_v3_pharmacy_coverage_footer)) {
        if (coverage.isEmpty()) {
            PhoneRow(stringResource(R.string.phone_v3_pharmacy_coverage_none), icon = InnovaIcons.Info)
        }
        coverage.forEachIndexed { i, c ->
            if (i > 0) GroupDivider()
            PhoneRow(
                title = c.provinceName,
                subtitle = c.sourceName + "\n" + c.attribution,
                icon = InnovaIcons.Pharmacy,
                trailing = { InnovaIconButton(PhoneIcons.Web, stringResource(R.string.phone_v3_open_source_site, c.sourceName), { onOpen(c.sourceUrl) }) },
                modifier = Modifier.testTag("coverage_${c.plateCode}"),
            )
        }
    }
}
