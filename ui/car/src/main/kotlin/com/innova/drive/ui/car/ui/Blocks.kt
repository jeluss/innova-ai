package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Flat information block (no card, no stroke): an outline icon (neutral unless it carries a status), a `titleSmall` title and [content] aligned
 * under the title. Blocks are grouped by spacing ([GroupGap]) instead of outlines.
 */
@Composable
internal fun InfoBlock(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    tint: Color = InnovaTheme.colors.textSecondary,
    titleColor: Color = InnovaTheme.colors.textPrimary,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(InnovaTheme.sizes.icon))
        Spacer(Modifier.width(InnovaTheme.spacing.l))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
            Text(title, style = InnovaTheme.typography.titleSmall, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            content()
        }
    }
}

/** Secondary line inside a block (`bodySmall`, wraps to two lines before it would truncate). */
@Composable
internal fun BlockLine(text: String, color: Color = InnovaTheme.colors.textSecondary, maxLines: Int = 2) {
    Text(text, style = InnovaTheme.typography.bodySmall, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Small section label above a group ("Saatlik", "Tema"). */
@Composable
internal fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = InnovaTheme.typography.overline, color = InnovaTheme.colors.textSecondary, maxLines = 1, modifier = modifier.padding(bottom = InnovaTheme.spacing.s))
}

/** Label over a value, for stats (trip, weather details). */
@Composable
internal fun Stat(label: String, value: String, modifier: Modifier = Modifier, large: Boolean = false, unit: String? = null) {
    val type = InnovaTheme.typography
    val colors = InnovaTheme.colors
    Column(modifier) {
        Text(label, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = if (large) type.numericLarge else type.numeric.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textPrimary, maxLines = 1, softWrap = false)
            if (unit != null) {
                Spacer(Modifier.width(InnovaTheme.spacing.xs))
                Text(unit, style = type.body, color = colors.textSecondary, maxLines = 1, modifier = Modifier.padding(bottom = if (large) 8.dp else 2.dp))
            }
        }
    }
}

/**
 * Largest [ratio] box that fits the incoming constraints both ways (full height on wide areas, full width on narrow
 * ones such as Android Auto split screen). `fillMaxHeight().aspectRatio(r, true)` overflowed narrow areas.
 */
internal fun Modifier.fitAspect(ratio: Float): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val (w, h) = when {
            maxW == androidx.compose.ui.unit.Constraints.Infinity && maxH == androidx.compose.ui.unit.Constraints.Infinity -> 0 to 0
            maxH == androidx.compose.ui.unit.Constraints.Infinity -> maxW to (maxW / ratio).toInt()
            maxW == androidx.compose.ui.unit.Constraints.Infinity -> (maxH * ratio).toInt() to maxH
            maxW / ratio <= maxH -> maxW to (maxW / ratio).toInt()
            else -> (maxH * ratio).toInt() to maxH
        }
        val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
        layout(w, h) { p.place(0, 0) }
    },
)
