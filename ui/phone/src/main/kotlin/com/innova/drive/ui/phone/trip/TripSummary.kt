package com.innova.drive.ui.phone.trip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.TripStats
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.TurkishLocale
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.durationText
import com.innova.drive.ui.phone.common.formatMoney
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.common.speedText
import com.innova.drive.ui.phone.components.PhoneCard
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.RingGauge
import com.innova.drive.ui.phone.components.WeekBars
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters

/** This month vs last month and the current week (Mon–Sun) from recorded trips. Pure ([tripSummary]). */
data class TripSummary(
    val monthMeters: Double,
    val lastMonthMeters: Double,
    val monthMoving: Duration,
    /** Distance over moving time this month; null without moving time. */
    val monthAverageKmh: Double?,
    /** Kilometres per day, Monday first. */
    val weekKm: List<Double>,
    /** 0 = Monday … 6 = Sunday. */
    val todayIndex: Int,
)

fun tripSummary(trips: List<TripStats>, today: LocalDate, zone: ZoneId): TripSummary {
    val monthStart = today.withDayOfMonth(1)
    val lastMonthStart = monthStart.minusMonths(1)
    val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    var month = 0.0
    var last = 0.0
    var moving = Duration.ZERO
    val week = DoubleArray(7)
    trips.forEach { t ->
        val day = t.startedAt.atZone(zone).toLocalDate()
        when {
            !day.isBefore(monthStart) && !day.isAfter(today) -> {
                month += t.distanceMeters
                moving += t.movingDuration
            }
            !day.isBefore(lastMonthStart) && day.isBefore(monthStart) -> last += t.distanceMeters
        }
        val idx = java.time.temporal.ChronoUnit.DAYS.between(weekStart, day)
        if (idx in 0..6) week[idx.toInt()] += t.distanceMeters / 1000.0
    }
    val hours = moving.toMillis() / 3_600_000.0
    return TripSummary(
        monthMeters = month,
        lastMonthMeters = last,
        monthMoving = moving,
        monthAverageKmh = if (hours > 0.0) month / 1000.0 / hours else null,
        weekKm = week.toList(),
        todayIndex = today.dayOfWeek.value - 1,
    )
}

/** Ring fill: this month relative to last month (full once it is matched); empty month → 0. Pure. */
fun monthFraction(s: TripSummary): Float = when {
    s.monthMeters <= 0.0 -> 0f
    s.lastMonthMeters <= 0.0 -> 1f
    else -> (s.monthMeters / s.lastMonthMeters).toFloat().coerceIn(0f, 1f)
}

private fun kmWhole(meters: Double): String = NumberFormat.getIntegerInstance(TurkishLocale).format(Math.round(meters / 1000.0))

@Composable
internal fun TripSummaryCards(s: TripSummary) {
    val colors = InnovaTheme.colors
    PhoneCard(Modifier.testTag("trip_month")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingGauge(monthFraction(s), Modifier.width(150.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.phone_trips_this_month), style = PhoneTheme.typography.caption, color = colors.textSecondary)
                    Text(
                        kmWhole(s.monthMeters),
                        style = PhoneTheme.typography.numeric.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                    )
                    Text("km", style = PhoneTheme.typography.caption, color = colors.textSecondary)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SummaryMetric(stringResource(R.string.phone_trips_drive_time), durationText(s.monthMoving))
                SummaryMetric(stringResource(R.string.phone_trips_avg_speed), s.monthAverageKmh?.let { speedText(it) } ?: "—")
                if (s.lastMonthMeters > 0) {
                    Text(
                        stringResource(R.string.phone_trips_last_month, distanceText(s.lastMonthMeters)),
                        style = PhoneTheme.typography.caption,
                        color = colors.textTertiary,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    PhoneCard(Modifier.testTag("trip_week"), title = stringResource(R.string.phone_trips_this_week)) {
        val labels = DayOfWeek.entries.map { it.getDisplayName(TextStyle.SHORT, TurkishLocale) }
        WeekBars(s.weekKm, labels, highlight = s.todayIndex)
    }
}

@Composable
private fun SummaryMetric(label: String, value: String) {
    Column {
        Text(label, style = PhoneTheme.typography.caption, color = InnovaTheme.colors.textSecondary)
        Text(value, style = PhoneTheme.typography.numeric.copy(fontWeight = FontWeight.Medium), color = InnovaTheme.colors.textPrimary, maxLines = 1)
    }
}

/** All-time totals ("İstatistik"). */
@Composable
internal fun TripStatsCard(trips: List<TripStats>) {
    val km = trips.sumOf { it.distanceMeters }
    val total = trips.fold(Duration.ZERO) { a, t -> a + t.totalDuration }
    val max = trips.maxOfOrNull { it.maxSpeedKmh }
    val costs = trips.mapNotNull { it.estimatedFuelCostTry }
    val rows = buildList {
        add(stringResource(R.string.phone_trips_total_trips) to trips.size.toString())
        add(stringResource(R.string.phone_trips_total_km) to distanceText(km))
        add(stringResource(R.string.phone_trips_total_time) to durationText(total))
        if (max != null) add(stringResource(R.string.phone_trips_max_speed) to stringResource(R.string.phone_speed_kmh, oneDecimal(max)))
        if (costs.isNotEmpty()) add(stringResource(R.string.phone_trips_fuel_cost) to stringResource(R.string.phone_price_try, formatMoney(costs.fold(BigDecimal.ZERO, BigDecimal::add))))
    }
    PhoneCard(Modifier.testTag("trip_stats")) {
        rows.forEachIndexed { i, (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
                Text(value, style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 64.dp))
            }
        }
    }
}
