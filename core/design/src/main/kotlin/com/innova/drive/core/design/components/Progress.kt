package com.innova.drive.core.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/** 3 dp track in `outlineStrong`, `primary` fill. [progress] in 0..1. */
@Composable
fun ThinProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val p = progress.coerceIn(0f, 1f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(p, 0f..1f) },
    ) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(colors.outlineStrong, cornerRadius = r)
        if (p > 0f) drawRoundRect(colors.primary, size = Size(size.width * p, size.height), cornerRadius = r)
    }
}

/**
 * [ThinProgressBar] whose value is read only while drawing: a ticking position invalidates this bar's draw pass and
 * nothing else (no recomposition of the caller). [progress] returns 0..1.
 */
@Composable
fun ThinProgressBar(progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Canvas(modifier.fillMaxWidth().height(3.dp)) {
        val p = progress().coerceIn(0f, 1f)
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(colors.outlineStrong, cornerRadius = r)
        if (p > 0f) drawRoundRect(colors.primary, size = Size(size.width * p, size.height), cornerRadius = r)
    }
}

/**
 * Seek bar: thin 3 dp track, 10 dp thumb only while dragging (or focused), elapsed/total times below.
 * Tap or drag to seek. [durationMs] <= 0 renders a disabled bar.
 */
@Composable
fun Seekbar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showTimes: Boolean = true,
) {
    val colors = InnovaTheme.colors
    val canSeek = enabled && durationMs > 0
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val latestSeek by rememberUpdatedState(onSeek)
    val latestDuration by rememberUpdatedState(durationMs)
    val fraction = dragFraction ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .focusable(canSeek, source)
                .then(if (canSeek) Modifier.focusRing(visuals.focused, RoundedCornerShape(InnovaTheme.shapes.small)) else Modifier)
                .onKeyEvent { e ->
                    // Rotary / D-pad: left/right seek ±10 s while the bar is focused.
                    if (!canSeek || e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val step = when (e.key) {
                        Key.DirectionLeft -> -SeekStepMs
                        Key.DirectionRight -> SeekStepMs
                        else -> return@onKeyEvent false
                    }
                    latestSeek((positionMs + step).coerceIn(0L, latestDuration))
                    true
                }
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    if (canSeek) {
                        setProgress { v -> latestSeek((v.coerceIn(0f, 1f) * latestDuration).toLong()); true }
                    }
                }
                .then(
                    if (canSeek) {
                        Modifier
                            .pointerInput(Unit) {
                                detectTapGestures { o -> latestSeek(((o.x / size.width).coerceIn(0f, 1f) * latestDuration).toLong()) }
                            }
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { o -> dragFraction = (o.x / size.width).coerceIn(0f, 1f) },
                                    onDragEnd = {
                                        dragFraction?.let { latestSeek((it * latestDuration).toLong()) }
                                        dragFraction = null
                                    },
                                    onDragCancel = { dragFraction = null },
                                ) { change, _ ->
                                    change.consume()
                                    dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                }
                            }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            val showThumb = dragFraction != null || visuals.focused
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val trackH = 3.dp.toPx()
                val y = size.height / 2
                val r = CornerRadius(trackH / 2, trackH / 2)
                drawRoundRect(colors.outlineStrong, topLeft = Offset(0f, y - trackH / 2), size = Size(size.width, trackH), cornerRadius = r)
                drawRoundRect(colors.primary, topLeft = Offset(0f, y - trackH / 2), size = Size(size.width * fraction, trackH), cornerRadius = r)
                if (showThumb) drawCircle(colors.primary, radius = 5.dp.toPx(), center = Offset(size.width * fraction, y))
            }
        }
        if (showTimes) {
            Row(Modifier.fillMaxWidth()) {
                val shownPos = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs
                Text(formatDuration(shownPos), style = InnovaTheme.typography.caption, color = colors.textSecondary)
                Spacer(Modifier.weight(1f))
                Text(if (durationMs > 0) formatDuration(durationMs) else "", style = InnovaTheme.typography.caption, color = colors.textSecondary)
            }
        }
    }
}

private const val SeekStepMs = 10_000L

/** 3:58 / 1:02:03 style duration. */
fun formatDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0) / 1000)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
