package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Box
import com.innova.drive.core.design.components.LineEdge
import com.innova.drive.core.design.components.hairlineEdge
import com.innova.drive.core.design.components.selectionBar

import androidx.compose.foundation.background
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.UiStateView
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

/** Must-see notice, v4: status icon + one or two lines on the canvas, a 2 dp bar in the tone colour on the leading edge. */
@Composable
internal fun NoticeBanner(icon: ImageVector, text: String, tone: AlertTone, modifier: Modifier = Modifier) {
    val c = tone.color()
    Row(
        modifier
            .fillMaxWidth()
            .selectionBar(true, LineEdge.START, width = 2.dp, length = 1f, color = c)
            .padding(start = InnovaTheme.spacing.m, end = InnovaTheme.spacing.m, top = InnovaTheme.spacing.xs, bottom = InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(text, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
        UiStateView(ui, Modifier.weight(1f).fillMaxWidth(), onRetry = state::refresh) { list, _ ->
            PharmacyList(list, onRefresh = state::refresh, onNavigate = { p ->
                val loc = p.location
                if (loc == null) toast(noLocation) else navigate(NavigationTarget(p.name, loc, p.address))
            })
        }
    }
}

@Composable
private fun PharmacyList(list: PharmacyList, onRefresh: () -> Unit, onNavigate: (Pharmacy) -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val zone = LocalCarZone.current
    val today = (carNow() ?: Instant.now()).atZone(zone).toLocalDate()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
        val coverage = list.coverage
        val header = if (list.onDuty && coverage != null) {
            stringResource(R.string.car_pharmacy_header_on_duty, coverage.provinceName, (list.dutyDate ?: today).format(DayMonthYear))
        } else {
            stringResource(R.string.car_pharmacy_header_unknown)
        }
        // The header carries the roster's own date, so an old list is visible as such without extra copy.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(header, style = type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            InnovaIconButton(InnovaIcons.Refresh, stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = onRefresh, tint = colors.textSecondary)
        }
        if (list.pharmacies.isEmpty()) {
            EmptyView(stringResource(R.string.car_pharmacy_empty), icon = InnovaIcons.Pharmacy, modifier = Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(list.pharmacies, key = { it.id }) { p -> PharmacyRow(p) { onNavigate(p) } }
            }
        }
    }
}

@Composable
private fun PharmacyRow(p: Pharmacy, onNavigate: () -> Unit) {
    val colors = InnovaTheme.colors
    val onDuty = p.dutyStatus == PharmacyDutyStatus.ON_DUTY
    // Only roster entries get the "Nöbetçi" mark; OSM entries are plain pharmacies.
    val subtitle = listOfNotNull(p.district ?: p.address, p.phone).joinToString(" • ").ifEmpty { null }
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
                tint = colors.textPrimary,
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
        // Filters scroll on narrow panels; refresh stays pinned at the end.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InnovaChip(stringResource(R.string.car_quake_filter_all), filter == QuakeFilter.ALL, { state.setFilter(QuakeFilter.ALL) })
                InnovaChip(stringResource(R.string.car_quake_filter_nearby, maxKm.roundToInt()), filter == QuakeFilter.NEARBY, { state.setFilter(QuakeFilter.NEARBY) }, icon = InnovaIcons.NearMe)
                InnovaChip(stringResource(R.string.car_quake_filter_significant, oneDecimal(minMag)), filter == QuakeFilter.SIGNIFICANT, { state.setFilter(QuakeFilter.SIGNIFICANT) })
            }
            InnovaIconButton(InnovaIcons.Refresh, stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = state::refresh, tint = InnovaTheme.colors.textSecondary)
        }
        UiStateView(feed, Modifier.weight(1f).fillMaxWidth(), onRetry = state::refresh) { data, _ ->
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
                val visible = remember(data, filter, minMag, maxKm) { filterQuakes(data.events, filter, minMag, maxKm) }
                if (visible.isEmpty()) {
                    EmptyView(stringResource(R.string.car_quake_none), icon = InnovaIcons.Earthquake, modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        items(visible, key = { it.id }) { e -> QuakeRow(e) }
                    }
                }
            }
        }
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

/** Relative time ("12 dk önce"), from the frame clock (tests pin it). */
@Composable
private fun quakeTimeText(time: Instant): String {
    val now = carNow() ?: Instant.now()
    val mins = Duration.between(time, now).toMinutes().coerceAtLeast(0)
    return when {
        mins < 1 -> stringResource(R.string.car_quake_just_now)
        mins < 60 -> stringResource(R.string.car_quake_minutes_ago, mins.toInt())
        else -> stringResource(R.string.car_quake_hours_ago, (mins / 60).toInt())
    }
}

/**
 * One event: magnitude badge, place, time, distance. Both agencies' magnitudes when they differ; Kandilli "İlksel"
 * is marked provisional. Rows are focusable (no action) so rotary / D-pad can scroll the list.
 */
@Composable
private fun QuakeRow(e: Earthquake) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val tone = magnitudeTone(e.magnitude)
    val magLabel = stringResource(R.string.car_quake_magnitude_cd, oneDecimal(e.magnitude))
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = InnovaTheme.sizes.listRow)
            .hairlineEdge(LineEdge.BOTTOM)
            .background(if (visuals.focused) colors.focusFill else colors.background.copy(alpha = 0f), shape)
            .focusRing(visuals.focused, shape)
            .focusable(interactionSource = source)
            .padding(horizontal = InnovaTheme.spacing.l, vertical = InnovaTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The magnitude is the row's number: large, light, tabular, in the tone colour only when it matters (no box).
        Box(
            Modifier
                .width(if (InnovaTheme.sizes.compact) 56.dp else 72.dp)
                .semantics { contentDescription = magLabel },
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                oneDecimal(e.magnitude),
                style = type.numericLarge.copy(fontSize = type.headline.fontSize, lineHeight = type.headline.lineHeight),
                color = if (tone == AlertTone.INFO) colors.textPrimary else tone.color(),
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.width(InnovaTheme.spacing.l))
        Column(Modifier.weight(1f)) {
            Text(e.place, style = type.titleSmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                quakeTimeText(e.time),
                style = type.bodySmall,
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
                            style = type.bodySmall,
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
