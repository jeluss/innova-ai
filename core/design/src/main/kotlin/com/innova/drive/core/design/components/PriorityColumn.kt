package com.innova.drive.core.design.components

import androidx.compose.foundation.layout.LayoutScopeMarker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutIdParentData
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Scope of [PriorityColumn]. */
@LayoutScopeMarker
@Immutable
interface PriorityColumnScope {
    /** Lower = more important (default 0). When the column is too short, the least important items are dropped first. */
    @Stable
    fun Modifier.priority(value: Int): Modifier
}

private object PriorityColumnScopeImpl : PriorityColumnScope {
    override fun Modifier.priority(value: Int): Modifier = this.layoutId(Priority(value))
}

private data class Priority(val value: Int)

private fun IntrinsicMeasurable.priority(): Int = ((parentData as? LayoutIdParentData)?.layoutId as? Priority)?.value ?: 0

/**
 * A column that never clips or ellipsizes: when its children do not fit the available height, whole children are
 * left out, least important ([PriorityColumnScope.priority]) first (strictly: after the first child that does not
 * fit, no less important one is shown), and the rest keep their order. Each kept child
 * first gets its minimum intrinsic height; spare height goes to the most important ones, so a nested
 * [PriorityColumn] can itself keep more lines when there is room. Its own minimum intrinsic height is that of its most
 * important child, which is what lets nested columns share one budget. Children must support intrinsic measurement
 * (plain layouts and Text do; `BoxWithConstraints` / lazy lists do not).
 */
@Composable
fun PriorityColumn(
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable PriorityColumnScope.() -> Unit,
) {
    val policy = remember(spacing, verticalAlignment, horizontalAlignment) {
        PriorityColumnPolicy(spacing, verticalAlignment, horizontalAlignment)
    }
    Layout(content = { PriorityColumnScopeImpl.content() }, modifier = modifier, measurePolicy = policy)
}

/** Which children (by index) a column of [maxHeight] keeps, given their minimum heights and priorities. Pure. */
fun priorityFit(minHeights: List<Int>, priorities: List<Int>, maxHeight: Int, gap: Int): Set<Int> {
    val order = minHeights.indices.sortedWith(compareBy({ priorities[it] }, { it }))
    var remaining = maxHeight
    val kept = mutableSetOf<Int>()
    for (i in order) {
        val need = minHeights[i] + if (kept.isEmpty()) 0 else gap
        // Strict priority: once an item does not fit, nothing less important is shown either (no stray small lines).
        if (need > remaining) break
        kept += i
        remaining -= need
    }
    return kept
}

private class PriorityColumnPolicy(
    private val spacing: Dp,
    private val vertical: Alignment.Vertical,
    private val horizontal: Alignment.Horizontal,
) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val gap = spacing.roundToPx()
        val child = Constraints(maxWidth = constraints.maxWidth)
        val n = measurables.size
        val placeables = arrayOfNulls<Placeable>(n)
        if (!constraints.hasBoundedHeight) {
            measurables.forEachIndexed { i, m -> placeables[i] = m.measure(child) }
        } else {
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
            val mins = measurables.map { it.minIntrinsicHeight(width) }
            val priorities = measurables.map { it.priority() }
            val kept = priorityFit(mins, priorities, constraints.maxHeight, gap)
            val used = kept.sumOf { mins[it] } + gap * (kept.size - 1).coerceAtLeast(0)
            var extra = (constraints.maxHeight - used).coerceAtLeast(0)
            val order = kept.sortedWith(compareBy({ priorities[it] }, { it }))
            for (i in order) {
                val p = measurables[i].measure(child.copy(maxHeight = mins[i] + extra))
                extra -= (p.height - mins[i]).coerceAtLeast(0)
                placeables[i] = p
            }
        }
        val shown = placeables.filterNotNull()
        val contentHeight = shown.sumOf { it.height } + gap * (shown.size - 1).coerceAtLeast(0)
        val width = (shown.maxOfOrNull { it.width } ?: 0).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
        return layout(width, height) {
            var y = vertical.align(contentHeight, height)
            shown.forEach { p ->
                p.place(horizontal.align(p.width, width, layoutDirection), y)
                y += p.height + gap
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.withIndex().minWithOrNull(compareBy({ it.value.priority() }, { it.index }))?.value?.minIntrinsicHeight(width) ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.sumOf { it.maxIntrinsicHeight(width) } + spacing.roundToPx() * (measurables.size - 1).coerceAtLeast(0)

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.minIntrinsicWidth(height) } ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.maxIntrinsicWidth(height) } ?: 0
}
