package com.innova.drive.ui.car.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.FitLine
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.SegmentedTab
import com.innova.drive.core.design.components.SegmentedTabs
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.navigation.MapModel
import com.innova.drive.core.navigation.RouteSketch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.TripStats
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.BreakStatus
import com.innova.drive.ui.car.state.SaveParkedState
import com.innova.drive.ui.car.state.TripScreenState
import com.innova.drive.ui.car.state.breakStatus
import kotlin.math.roundToInt

@Composable
internal fun TripScreen(state: TripScreenState) {
    val trip by state.activeTrip.collectAsState()
    val parked by state.lastParked.collectAsState()
    val reminder by state.reminderMinutes.collectAsState()
    val save by state.saveState.collectAsState()
    val navigate = rememberNavigateAction()
    val parkedName = stringResource(R.string.car_trip_parked_name)
    val gutter = GroupGap
    val onRoute = { p: ParkedLocation -> navigate(NavigationTarget(parkedName, p.location)) }
    val showHistory by state.showHistory.collectAsState()
    val total by state.totalMeters.collectAsState()
    Column(Modifier.fillMaxSize().padding(ScreenPadding)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SegmentedTabs(
                listOf(SegmentedTab(false, stringResource(R.string.car_trip_tab_now)), SegmentedTab(true, stringResource(R.string.car_trip_tab_history))),
                showHistory,
                state::setShowHistory,
                Modifier.weight(1f).testTag("trip_tabs"),
            )
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.testTag("trip_total")) {
                Text(stringResource(R.string.car_trip_total), style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textSecondary, maxLines = 1)
                FitLine(oneDecimal(total / 1000) + " " + stringResource(R.string.car_unit_km), InnovaTheme.typography.titleSmall, InnovaTheme.colors.textPrimary)
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        if (showHistory) {
            TripHistory(state, Modifier.weight(1f))
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Narrow windows (split screen, short units): one scrolling column so nothing is squeezed into a word per line.
                if (maxWidth < 600.dp) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gutter)) {
                        TripStatGrid(trip, gutter)
                        HeadingCard(trip, compassSize = 72.dp)
                        BreakCard(breakStatus(trip, reminder))
                        ParkedCard(parked, save, onSave = state::saveParkedLocation, onRoute = onRoute)
                    }
                } else {
                    // Short frames (CN7 with the top band and the media bar: ~180 dp left) use smaller figures, so the
                    // whole grid is visible above the media bar instead of its second row being cut by it.
                    val short = maxHeight < ShortTripHeight
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gutter * 2)) {
                        Column(Modifier.weight(0.6f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gutter)) {
                            TripStatGrid(trip, gutter, dense = short)
                            BreakCard(breakStatus(trip, reminder))
                        }
                        Column(Modifier.weight(0.4f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gutter)) {
                            HeadingCard(trip, compassSize = if (short) 64.dp else 96.dp)
                            ParkedCard(parked, save, onSave = state::saveParkedLocation, onRoute = onRoute)
                        }
                    }
                }
            }
        }
    }
}

/** Past trips (newest first); a tap shows the trip's recorded path and figures. */
@Composable
private fun TripHistory(state: TripScreenState, modifier: Modifier) {
    val list by state.history.collectAsState()
    val selected by state.selected.collectAsState()
    val track by state.track.collectAsState()
    val zone = LocalCarZone.current
    val sel = selected
    if (sel != null) {
        BoxWithConstraints(modifier.fillMaxWidth().testTag("trip_detail")) {
            val wide = maxWidth >= 600.dp
            val sketch: @Composable (Modifier) -> Unit = { m ->
                Box(m.clip(RoundedCornerShape(InnovaTheme.shapes.small))) {
                    val pts = track
                    if (pts == null) {
                        LoadingSkeleton(rows = 2)
                    } else {
                        RouteSketch(MapModel(null, null, track = pts.map { it.point }), Modifier.fillMaxSize())
                    }
                }
            }
            val facts: @Composable (Modifier) -> Unit = { m ->
                Column(m.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(GroupGap)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InnovaIconButton(InnovaIcons.Back, stringResource(R.string.car_navi_back), state::closeTrip)
                        Text(tripTitle(sel, zone), style = InnovaTheme.typography.title, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                        BigStat(InnovaIcons.Distance, stringResource(R.string.car_trip_distance), oneDecimal(sel.distanceMeters / 1000), stringResource(R.string.car_unit_km), Modifier.weight(1f))
                        BigStat(InnovaIcons.Timer, stringResource(R.string.car_trip_duration), durationText(sel.movingDuration), null, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                        BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_avg_speed), sel.averageSpeedKmh.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f))
                        BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_max_speed), sel.maxSpeedKmh.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f))
                    }
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(GroupGap)) {
                    facts(Modifier.weight(0.5f).fillMaxHeight())
                    sketch(Modifier.weight(0.5f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(GroupGap)) {
                    facts(Modifier.weight(0.6f).fillMaxWidth())
                    sketch(Modifier.weight(0.4f).fillMaxWidth())
                }
            }
        }
        return
    }
    if (list.isEmpty()) {
        Box(modifier.fillMaxWidth()) { EmptyView(stringResource(R.string.car_trip_history_empty), icon = InnovaIcons.Trip) }
        return
    }
    LazyColumn(modifier.fillMaxWidth().testTag("trip_history")) {
        items(list, key = { it.id }) { t ->
            ListRow(
                title = tripTitle(t, zone),
                subtitle = durationText(t.movingDuration) + " · " + stringResource(R.string.car_trip_avg_short, t.averageSpeedKmh.roundToInt()) + " · " + stringResource(R.string.car_trip_max_short, t.maxSpeedKmh.roundToInt()),
                trailingValue = oneDecimal(t.distanceMeters / 1000) + " " + stringResource(R.string.car_unit_km),
                leading = { Icon(InnovaIcons.RouteMap, null, tint = InnovaTheme.colors.textSecondary) },
                onClick = { state.openTrip(t) },
                modifier = Modifier.testTag("trip_row_${t.id}"),
            )
        }
    }
}

private val TripDateFormat: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm", java.util.Locale.forLanguageTag("tr-TR"))

private fun tripTitle(t: TripStats, zone: java.time.ZoneId): String = TripDateFormat.format(t.startedAt.atZone(zone))

private const val DenseScale = 0.62f

/** Below this content height the trip figures are set smaller ([TripStatGrid] `dense`). */
internal val ShortTripHeight = 240.dp

@Composable
private fun TripStatGrid(t: TripStats?, gutter: androidx.compose.ui.unit.Dp, dense: Boolean = false) {
    if (t == null) {
        // Trips start by themselves when the car moves (AutoTripRecorder); no manual start.
        InfoBlock(InnovaIcons.Trip, stringResource(R.string.car_trip_none)) {
            BlockLine(stringResource(R.string.car_trip_none_body))
        }
        return
    }
    Column(Modifier.testTag(if (dense) "trip_stats_dense" else "trip_stats"), verticalArrangement = Arrangement.spacedBy(if (dense) gutter / 2 else gutter)) {
        Row(horizontalArrangement = Arrangement.spacedBy(gutter)) {
            BigStat(InnovaIcons.Distance, stringResource(R.string.car_trip_distance), oneDecimal(t.distanceMeters / 1000), stringResource(R.string.car_unit_km), Modifier.weight(1f), dense)
            BigStat(InnovaIcons.Timer, stringResource(R.string.car_trip_duration), durationText(t.movingDuration), null, Modifier.weight(1f), dense)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gutter)) {
            t.currentSpeedKmh?.let { v ->
                BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_now_speed), v.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f).testTag("trip_speed_now"), dense)
            }
            BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_avg_speed), t.averageSpeedKmh.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f), dense)
            BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_max_speed), t.maxSpeedKmh.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f), dense)
        }
    }
}

@Composable
private fun BigStat(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, unit: String?, modifier: Modifier, dense: Boolean = false) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val valueStyle = if (dense) type.numericLarge.copy(fontSize = type.numericLarge.fontSize * DenseScale, lineHeight = type.numericLarge.lineHeight * DenseScale) else type.numericLarge
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(label, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            FitLine(value, valueStyle, colors.textPrimary, Modifier.weight(1f, fill = false))
            if (unit != null) {
                Spacer(Modifier.width(InnovaTheme.spacing.xs))
                Text(unit, style = type.body, color = colors.textSecondary, maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = if (dense) 4.dp else 10.dp))
            }
        }
    }
}

@Composable
private fun BreakCard(status: BreakStatus) {
    val (tone, body) = when (status) {
        BreakStatus.Disabled -> AlertTone.INFO to stringResource(R.string.car_trip_break_disabled)
        BreakStatus.NoTrip -> AlertTone.INFO to stringResource(R.string.car_trip_break_no_trip)
        is BreakStatus.Remaining -> AlertTone.SUCCESS to stringResource(R.string.car_trip_break_remaining, minutesText(status.minutes))
        BreakStatus.Due -> AlertTone.WARNING to stringResource(R.string.car_trip_break_due)
    }
    InfoBlock(InnovaIcons.Clock, stringResource(R.string.car_trip_break), Modifier.fillMaxWidth(), tint = tone.color()) {
        BlockLine(body, color = if (tone == AlertTone.WARNING) tone.color() else InnovaTheme.colors.textSecondary)
    }
}

@Composable
private fun HeadingCard(trip: TripStats?, compassSize: androidx.compose.ui.unit.Dp = 96.dp) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val bearing = trip?.currentBearingDegrees
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Compass(bearing, Modifier.size(compassSize))
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.car_trip_heading), style = type.bodySmall, color = colors.textSecondary, maxLines = 1, softWrap = false)
                FitLine(
                    bearing?.let { stringResource(R.string.car_bearing, compassLabel(it), (it.roundToInt() % 360 + 360) % 360) } ?: stringResource(R.string.car_no_value),
                    type.numeric,
                    colors.textPrimary,
                )
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                Text(stringResource(R.string.car_trip_altitude), style = type.bodySmall, color = colors.textSecondary, maxLines = 1, softWrap = false)
                FitLine(
                    trip?.currentAltitudeMeters?.let { stringResource(R.string.car_distance_m, it.roundToInt()) } ?: stringResource(R.string.car_no_value),
                    type.numeric,
                    colors.textPrimary,
                )
            }
        }
    }
}

/** Minimal compass rose: ring, north tick, heading needle. Tokens only. */
@Composable
private fun Compass(bearing: Float?, modifier: Modifier) {
    val colors = InnovaTheme.colors
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(colors.outlineStrong, radius = r - 1.dp.toPx(), center = c, style = Stroke(1.5.dp.toPx()))
            for (i in 0 until 8) {
                rotate(i * 45f, c) {
                    val len = if (i % 2 == 0) 8.dp.toPx() else 4.dp.toPx()
                    drawLine(if (i == 0) colors.primary else colors.textTertiary, Offset(c.x, c.y - r + 3.dp.toPx()), Offset(c.x, c.y - r + 3.dp.toPx() + len), strokeWidth = 2.dp.toPx())
                }
            }
            if (bearing != null) {
                rotate(bearing, c) {
                    val path = Path().apply {
                        moveTo(c.x, c.y - r * 0.62f)
                        lineTo(c.x + r * 0.16f, c.y + r * 0.18f)
                        lineTo(c.x, c.y + r * 0.06f)
                        lineTo(c.x - r * 0.16f, c.y + r * 0.18f)
                        close()
                    }
                    drawPath(path, colors.primary)
                }
            } else {
                drawCircle(colors.textTertiary, radius = 3.dp.toPx(), center = c)
            }
        }
    }
}

@Composable
private fun ParkedCard(parked: ParkedLocation?, save: SaveParkedState, onSave: () -> Unit, onRoute: (ParkedLocation) -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val zone = LocalCarZone.current
    InfoBlock(InnovaIcons.Parking, stringResource(R.string.car_trip_parked), Modifier.fillMaxWidth()) {
        if (parked == null) {
            BlockLine(stringResource(R.string.car_trip_parked_none), color = colors.textTertiary)
        } else {
            BlockLine(stringResource(R.string.car_trip_parked_at, updatedText(parked.savedAt)), color = colors.textPrimary)
            parked.note?.let { BlockLine(it) }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        PrimaryButton(
            stringResource(R.string.car_trip_save_parked),
            onClick = onSave,
            icon = InnovaIcons.SaveLocation,
            loading = save == SaveParkedState.Saving,
            modifier = Modifier.fillMaxWidth(),
        )
        when (save) {
            SaveParkedState.Saved -> Text(stringResource(R.string.car_trip_saved), style = type.bodySmall, color = colors.success, modifier = Modifier.padding(top = 4.dp))
            SaveParkedState.NoLocation -> Text(stringResource(R.string.car_trip_no_location), style = type.bodySmall, color = colors.warning, modifier = Modifier.padding(top = 4.dp))
            else -> Unit
        }
        if (parked != null) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            SecondaryButton(stringResource(R.string.car_navigate), onClick = { onRoute(parked) }, icon = InnovaIcons.Navigate, modifier = Modifier.fillMaxWidth())
        }
    }
}
