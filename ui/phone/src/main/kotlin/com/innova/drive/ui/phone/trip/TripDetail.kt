package com.innova.drive.ui.phone.trip

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.TrackPoint
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.navigation.InnovaMap
import com.innova.drive.core.navigation.MapInsets
import com.innova.drive.core.navigation.MapModel
import com.innova.drive.core.navigation.MapPalette
import com.innova.drive.core.navigation.RouteSketch
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.common.distanceText
import com.innova.drive.ui.phone.common.durationText
import com.innova.drive.ui.phone.common.formatDateTime
import com.innova.drive.ui.phone.common.oneDecimal
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.PhoneTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class TripDetailState(val trip: TripStats? = null, val track: List<TrackPoint>? = null, val missing: Boolean = false)

/** One recorded trip: its path on the map, the figures and the speed over time (all from the trip recorder). */
@HiltViewModel
class TripDetailViewModel @Inject constructor(
    private val trips: TripRepository,
    saved: SavedStateHandle,
) : ViewModel() {
    private val id: Long = saved.get<Long>("id") ?: -1L
    private val _state = MutableStateFlow(TripDetailState())
    val state: StateFlow<TripDetailState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val t = runCatching { trips.history.first().firstOrNull { it.id == id } }.getOrNull()
            if (t == null) {
                _state.value = TripDetailState(missing = true, track = emptyList())
                return@launch
            }
            _state.value = TripDetailState(trip = t)
            val track = runCatching { trips.track(id) }.getOrDefault(emptyList())
            _state.value = TripDetailState(trip = t, track = track)
        }
    }
}

@Composable
fun TripDetailRoute(onBack: () -> Unit, viewModel: TripDetailViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    TripDetailScreen(s, onBack)
}

@Composable
fun TripDetailScreen(s: TripDetailState, onBack: () -> Unit) {
    val zone = LocalPhoneZone.current
    val t = s.trip
    PhoneScreen(title = t?.let { formatDateTime(it.startedAt, zone) } ?: stringResource(R.string.phone_trip_detail_title), onBack = onBack) {
        if (s.missing) {
            item(key = "missing") { Text(stringResource(R.string.phone_trip_detail_missing), style = PhoneTheme.typography.body, color = InnovaTheme.colors.textSecondary) }
            return@PhoneScreen
        }
        item(key = "map") {
            Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(PhoneTheme.radius)).testTag("trip_map")) {
                val track = s.track
                when {
                    track == null -> LoadingSkeleton(rows = 3)
                    track.size < 2 -> Box(Modifier.fillMaxSize()) {
                        Text(stringResource(R.string.phone_trip_detail_no_track), style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
                    }
                    else -> {
                        val model = MapModel(null, null, track = track.map { it.point }, insets = MapInsets(0.1f, 0.1f, 0.1f, 0.1f))
                        if (Build.FINGERPRINT == "robolectric") RouteSketch(model) else InnovaMap(model, onLongPress = {}, modifier = Modifier.fillMaxSize(), textureMode = true)
                    }
                }
            }
        }
        if (t != null) {
            item(key = "figures") {
                Column(verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m), modifier = Modifier.testTag("trip_figures")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                        Figure(stringResource(R.string.phone_trip_detail_distance), distanceText(t.distanceMeters), Modifier.weight(1f))
                        Figure(stringResource(R.string.phone_trip_detail_duration), durationText(t.movingDuration), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                        Figure(stringResource(R.string.phone_trip_detail_avg), stringResource(R.string.phone_trip_detail_kmh, oneDecimal(t.averageSpeedKmh)), Modifier.weight(1f))
                        Figure(stringResource(R.string.phone_trip_detail_max), stringResource(R.string.phone_trip_detail_kmh, oneDecimal(t.maxSpeedKmh)), Modifier.weight(1f))
                    }
                }
            }
        }
        val speeds = s.track?.mapNotNull { p -> p.speedKmh?.let { p.timeMillis to it } }.orEmpty()
        if (speeds.size >= 3) {
            item(key = "speed") {
                Column(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.phone_trip_detail_speed_chart), style = PhoneTheme.typography.label, color = InnovaTheme.colors.textSecondary)
                    SpeedChart(speeds, Modifier.fillMaxWidth().height(140.dp).testTag("trip_speed_chart"))
                    Text(
                        stringResource(R.string.phone_trip_detail_speed_axis, speeds.maxOf { it.second }.roundToInt()),
                        style = PhoneTheme.typography.caption,
                        color = InnovaTheme.colors.textTertiary,
                    )
                }
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = PhoneTheme.typography.caption, color = InnovaTheme.colors.textSecondary, maxLines = 1)
        Text(value, style = PhoneTheme.typography.title, color = InnovaTheme.colors.textPrimary, maxLines = 1)
    }
}

/** Speed over time from the recorded points (km/h, 0 at the bottom); drawn in the draw phase only. */
@Composable
private fun SpeedChart(points: List<Pair<Long, Float>>, modifier: Modifier) {
    val line = MapPalette.route
    val grid = InnovaTheme.colors.outline
    Canvas(modifier) {
        val t0 = points.first().first
        val t1 = points.last().first.coerceAtLeast(t0 + 1)
        val vMax = points.maxOf { it.second }.coerceAtLeast(10f)
        fun x(t: Long) = (t - t0).toFloat() / (t1 - t0) * size.width
        fun y(v: Float) = size.height - v / vMax * size.height * 0.92f
        for (i in 1..3) drawLine(grid, Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), strokeWidth = 1f)
        val path = Path().apply { points.forEachIndexed { i, (t, v) -> if (i == 0) moveTo(x(t), y(v)) else lineTo(x(t), y(v)) } }
        drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
