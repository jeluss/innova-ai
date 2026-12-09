package com.innova.drive.ui.car.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import com.innova.drive.core.design.components.AlertCard
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SectionHeader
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
    val gutter = InnovaTheme.spacing.m
    Row(Modifier.fillMaxSize().padding(ScreenPadding), horizontalArrangement = Arrangement.spacedBy(gutter)) {
        Column(Modifier.weight(0.62f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gutter)) {
            val t = trip
            if (t == null) {
                Panel(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.car_trip_none), style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary)
                    Text(stringResource(R.string.car_trip_none_body), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
                    Spacer(Modifier.height(InnovaTheme.spacing.m))
                    PrimaryButton(stringResource(R.string.car_trip_start), onClick = state::startTrip, icon = InnovaIcons.Play)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(gutter)) {
                    BigStat(InnovaIcons.Distance, stringResource(R.string.car_trip_distance), oneDecimal(t.distanceMeters / 1000), stringResource(R.string.car_unit_km), Modifier.weight(1f))
                    BigStat(InnovaIcons.Timer, stringResource(R.string.car_trip_duration), durationText(t.movingDuration), null, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gutter)) {
                    BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_avg_speed), t.averageSpeedKmh.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f))
                    BigStat(InnovaIcons.Speed, stringResource(R.string.car_trip_max_speed), t.maxSpeedKmh.roundToInt().toString(), stringResource(R.string.car_unit_kmh), Modifier.weight(1f))
                }
            }
            BreakCard(breakStatus(t, reminder))
            if (t != null) {
                SecondaryButton(stringResource(R.string.car_trip_stop), onClick = state::stopTrip, icon = InnovaIcons.Close)
            }
        }
        Column(Modifier.weight(0.38f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gutter)) {
            HeadingCard(trip)
            ParkedCard(parked, save, onSave = state::saveParkedLocation, onRoute = { p ->
                navigate(NavigationTarget(parkedName, p.location))
            })
        }
    }
}

@Composable
private fun BigStat(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, unit: String?, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Panel(modifier, contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = type.numericLarge.copy(fontSize = type.numericLarge.fontSize * 0.8f, lineHeight = type.numericLarge.lineHeight * 0.8f), color = colors.textPrimary, maxLines = 1)
            if (unit != null) {
                Spacer(Modifier.width(4.dp))
                Text(unit, style = type.body, color = colors.textSecondary, modifier = Modifier.padding(bottom = 6.dp))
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
    AlertCard(InnovaIcons.Clock, stringResource(R.string.car_trip_break), tone, Modifier.fillMaxWidth(), body = body)
}

@Composable
private fun HeadingCard(trip: TripStats?) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val bearing = trip?.currentBearingDegrees
    Panel(Modifier.fillMaxWidth(), contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Compass(bearing, Modifier.size(84.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.car_trip_heading), style = type.caption, color = colors.textSecondary)
                Text(
                    bearing?.let { stringResource(R.string.car_bearing, compassLabel(it), (it.roundToInt() % 360 + 360) % 360) } ?: stringResource(R.string.car_no_value),
                    style = type.numeric,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                Text(stringResource(R.string.car_trip_altitude), style = type.caption, color = colors.textSecondary)
                Text(
                    trip?.currentAltitudeMeters?.let { stringResource(R.string.car_distance_m, it.roundToInt()) } ?: stringResource(R.string.car_no_value),
                    style = type.numeric,
                    color = colors.textPrimary,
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
    Panel(Modifier.fillMaxWidth(), contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        SectionHeader(stringResource(R.string.car_trip_parked))
        if (parked == null) {
            Text(stringResource(R.string.car_trip_parked_none), style = type.bodySmall, color = colors.textTertiary)
        } else {
            Text(stringResource(R.string.car_trip_parked_at, formatClock(parked.savedAt, zone)), style = type.bodySmall, color = colors.textPrimary)
            parked.note?.let { Text(it, style = type.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        PrimaryButton(
            stringResource(R.string.car_trip_save_parked),
            onClick = onSave,
            icon = InnovaIcons.SaveLocation,
            loading = save == SaveParkedState.Saving,
            modifier = Modifier.fillMaxWidth(),
        )
        when (save) {
            SaveParkedState.Saved -> Text(stringResource(R.string.car_trip_saved), style = type.caption, color = colors.success, modifier = Modifier.padding(top = 4.dp))
            SaveParkedState.NoLocation -> Text(stringResource(R.string.car_trip_no_location), style = type.caption, color = colors.warning, modifier = Modifier.padding(top = 4.dp))
            else -> Unit
        }
        if (parked != null) {
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            SecondaryButton(stringResource(R.string.car_navigate), onClick = { onRoute(parked) }, icon = InnovaIcons.Navigate, modifier = Modifier.fillMaxWidth())
        }
    }
}
