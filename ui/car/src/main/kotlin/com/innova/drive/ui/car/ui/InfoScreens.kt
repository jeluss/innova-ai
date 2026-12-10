package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SourceAttribution
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.rememberInteractionVisuals
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.EarthquakeScreenState
import com.innova.drive.ui.car.state.PharmacyList
import com.innova.drive.ui.car.state.PharmacyScreenState
import com.innova.drive.ui.car.state.QuakeFilter
import com.innova.drive.ui.car.state.differingMagnitudes
import com.innova.drive.ui.car.state.filterQuakes
import com.innova.drive.ui.car.state.isProvisional
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Calm full-width banner (tinted icon + one or two lines), used for must-see notices. */
@Composable
internal fun NoticeBanner(icon: ImageVector, text: String, tone: AlertTone, modifier: Modifier = Modifier) {
    val c = tone.color()
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.copy(alpha = 0.12f), shape)
            .border(1.dp, c.copy(alpha = 0.35f), shape)
            .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(text, style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = InnovaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private val DayMonthYear: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", TurkishLocale)

// ---------------- Nöbetçi eczane ----------------

@Composable
internal fun PharmacyScreen(state: PharmacyScreenState) {
    val ui by state.state.collectAsState()
    val navigate = rememberNavigateAction()
    val toast = LocalCarToast.current
    val noLocation = stringResource(R.string.car_pharmacy_no_location)
    Column(Modifier.fillMaxSize().padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NoticeBanner(InnovaIcons.Verify, stringResource(R.string.car_pharmacy_verify), AlertTone.WARNING, Modifier.weight(1f).testTag("pharmacy_verify"))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            InnovaIconButton(InnovaIcons.Refresh, stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = state::refresh, tint = InnovaTheme.colors.textSecondary)
        }
        UiStateView(ui, Modifier.weight(1f).fillMaxWidth(), onRetry = state::refresh) { list, _ ->
            PharmacyList(list, onNavigate = { p ->
                val loc = p.location
                if (loc == null) toast(noLocation) else navigate(NavigationTarget(p.name, loc, p.address))
            })
        }
    }
}

@Composable
private fun PharmacyList(list: PharmacyList, onNavigate: (Pharmacy) -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val zone = LocalCarZone.current
    val today = (LocalCarNow.current ?: Instant.now()).atZone(zone).toLocalDate()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
        val coverage = list.coverage
        val header = if (list.onDuty && coverage != null) {
            stringResource(R.string.car_pharmacy_header_on_duty, coverage.provinceName, (list.dutyDate ?: today).format(DayMonthYear))
        } else {
            stringResource(R.string.car_pharmacy_header_unknown)
        }
        Text(header, style = type.label, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val dutyDate = list.dutyDate
        when {
            list.onDuty && dutyDate != null && dutyDate != today ->
                Text(stringResource(R.string.car_pharmacy_date_stale, dutyDate.format(DayMonthYear)), style = type.caption, color = colors.warning, maxLines = 1)
            list.noDutySourceHere ->
                Text(stringResource(R.string.car_pharmacy_no_duty_here), style = type.caption, color = colors.textTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            list.dutyError != null ->
                Text(stringResource(R.string.car_pharmacy_duty_failed, appErrorMessage(list.dutyError)), style = type.caption, color = colors.warning, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (list.pharmacies.isEmpty()) {
            EmptyView(stringResource(R.string.car_pharmacy_empty), icon = InnovaIcons.Pharmacy, modifier = Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(list.pharmacies, key = { it.id }) { p -> PharmacyRow(p) { onNavigate(p) } }
            }
        }
        SourceAttribution(
            if (list.onDuty && coverage != null) coverage.attribution else stringResource(com.innova.drive.core.design.R.string.innova_attribution_osm),
            Modifier.testTag("pharmacy_attribution"),
        )
    }
}

@Composable
private fun PharmacyRow(p: Pharmacy, onNavigate: () -> Unit) {
    val colors = InnovaTheme.colors
    val onDuty = p.dutyStatus == PharmacyDutyStatus.ON_DUTY
    val subtitle = if (onDuty) {
        listOfNotNull(p.district, p.phone?.let { stringResource(R.string.car_pharmacy_phone, it) }).joinToString(" • ").ifEmpty { null }
    } else {
        // OSM has no duty roster: every OSM row says so explicitly.
        stringResource(R.string.car_pharmacy_unknown)
    }
    ListRow(
        title = p.name,
        subtitle = subtitle,
        leading = { RowIcon(InnovaIcons.Pharmacy, tint = if (onDuty) colors.success else colors.textSecondary) },
        trailingValue = p.distanceMeters?.let { distanceText(it) },
        trailingCaption = if (onDuty) stringResource(R.string.car_pharmacy_on_duty) else null,
        trailingCaptionColor = colors.success,
        onClick = onNavigate,
        trailingContent = {
            InnovaIconButton(
                InnovaIcons.Navigate,
                stringResource(R.string.car_pharmacy_route),
                onClick = onNavigate,
                enabled = p.location != null,
                tint = colors.primary,
            )
        },
    )
}

// ---------------- Depremler ----------------

@Composable
internal fun EarthquakeScreen(state: EarthquakeScreenState) {
    val feed by state.feed.collectAsState()
    val filter by state.filter.collectAsState()
    val minMag by state.minMagnitude.collectAsState()
    val maxKm by state.maxDistanceKm.collectAsState()
    Column(Modifier.fillMaxSize().padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        // Always visible, whatever the loading state: this is not an early-warning system.
        NoticeBanner(InnovaIcons.Info, stringResource(R.string.car_quake_disclaimer), AlertTone.WARNING, Modifier.testTag("quake_disclaimer"))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InnovaChip(stringResource(R.string.car_quake_filter_all), filter == QuakeFilter.ALL, { state.setFilter(QuakeFilter.ALL) })
            InnovaChip(stringResource(R.string.car_quake_filter_nearby, maxKm.roundToInt()), filter == QuakeFilter.NEARBY, { state.setFilter(QuakeFilter.NEARBY) }, icon = InnovaIcons.NearMe)
            InnovaChip(stringResource(R.string.car_quake_filter_significant, oneDecimal(minMag)), filter == QuakeFilter.SIGNIFICANT, { state.setFilter(QuakeFilter.SIGNIFICANT) })
            InnovaIconButton(InnovaIcons.Refresh, stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = state::refresh, tint = InnovaTheme.colors.textSecondary)
        }
        UiStateView(feed, Modifier.weight(1f).fillMaxWidth(), onRetry = state::refresh) { data, _ ->
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
                val issues = buildList {
                    data.failedSources.keys.sortedBy { it.ordinal }.forEach { add(stringResource(R.string.car_quake_source_failed, agencyName(it))) }
                    data.cachedSources.sortedBy { it.ordinal }.forEach { add(stringResource(R.string.car_quake_cached, agencyName(it))) }
                }
                if (issues.isNotEmpty()) {
                    Text(issues.joinToString(" • "), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.warning, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val visible = remember(data, filter, minMag, maxKm) { filterQuakes(data.events, filter, minMag, maxKm) }
                if (visible.isEmpty()) {
                    EmptyView(stringResource(R.string.car_quake_none), icon = InnovaIcons.Earthquake, modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
                        items(visible, key = { it.id }) { e -> QuakeRow(e) }
                    }
                }
            }
        }
        SourceAttribution(stringResource(R.string.car_quake_attribution), Modifier.testTag("quake_attribution"))
    }
}

@Composable
internal fun agencyName(source: EarthquakeSource): String = stringResource(
    when (source) {
        EarthquakeSource.AFAD -> R.string.car_quake_afad
        EarthquakeSource.KANDILLI -> R.string.car_quake_kandilli
    },
)

@Composable
private fun magnitudeTone(m: Double): AlertTone = when {
    m >= 5.0 -> AlertTone.DANGER
    m >= 4.0 -> AlertTone.WARNING
    else -> AlertTone.INFO
}

/** Relative time ("12 dk önce") + clock, from the frame clock (tests pin it). */
@Composable
private fun quakeTimeText(time: Instant): String {
    val now = LocalCarNow.current ?: Instant.now()
    val mins = Duration.between(time, now).toMinutes().coerceAtLeast(0)
    val rel = when {
        mins < 1 -> stringResource(R.string.car_quake_just_now)
        mins < 60 -> stringResource(R.string.car_quake_minutes_ago, mins.toInt())
        else -> stringResource(R.string.car_quake_hours_ago, (mins / 60).toInt())
    }
    return rel + " • " + updatedText(time)
}

/**
 * One event: magnitude badge, place, time, distance. Both agencies' magnitudes when they differ; Kandilli "İlksel"
 * is marked provisional. Rows are focusable (no action) so rotary / D-pad can scroll the list.
 */
@Composable
private fun QuakeRow(e: Earthquake) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val tone = magnitudeTone(e.magnitude)
    val magLabel = stringResource(R.string.car_quake_magnitude_cd, oneDecimal(e.magnitude))
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = InnovaTheme.sizes.listRow)
            .clip(shape)
            .background(if (visuals.focused) colors.focusFill else colors.surface, shape)
            .focusRing(visuals.focused, shape)
            .focusable(interactionSource = source)
            .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
                .background(tone.color().copy(alpha = 0.16f))
                .semantics { contentDescription = magLabel },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(oneDecimal(e.magnitude), style = type.numeric.copy(fontWeight = FontWeight.Bold), color = tone.color(), maxLines = 1)
            Text(e.magnitudeType, style = type.caption, color = colors.textSecondary, maxLines = 1)
        }
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column(Modifier.weight(1f)) {
            Text(e.place, style = type.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(quakeTimeText(e.time), stringResource(R.string.car_quake_depth, oneDecimal(e.depthKm))).joinToString(" • "),
                style = type.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val both = differingMagnitudes(e)
            val provisional = isProvisional(e) || e.reports.any { isProvisional(it) }
            if (both != null || provisional) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                    if (both != null) {
                        val first = stringResource(R.string.car_quake_agency_mag, agencyName(both.first.source), oneDecimal(both.first.magnitude))
                        val second = stringResource(R.string.car_quake_agency_mag, agencyName(both.second.source), oneDecimal(both.second.magnitude))
                        Text(
                            "$first · $second",
                            style = type.caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                    if (provisional) InfoPill(stringResource(R.string.car_quake_provisional), color = colors.warning)
                }
            }
        }
        e.distanceKm?.let { km ->
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(stringResource(R.string.car_distance_km, if (km < 10) oneDecimal(km) else km.roundToInt().toString()), style = type.numeric, color = colors.textPrimary, maxLines = 1)
        }
    }
}
