package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Content panel: `surface` fill, 1 dp `outline` border, radius `medium` (or [radius]), 1 dp `surfaceHighlight` top
 * edge (tonal elevation). Clickable when [onClick] is set (pressed/focused/disabled states included).
 */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(InnovaTheme.spacing.l),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    radius: Dp = InnovaTheme.shapes.medium,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(radius)
    val fill = if (selected || elevated) colors.surfaceElevated else colors.surface
    val borderColor = if (selected) colors.primary.copy(alpha = 0.4f) else colors.outline
    val highlight = colors.surfaceHighlight
    val base = modifier
        .clip(shape)
        .border(1.dp, borderColor, shape)
        .then(
            if (highlight.alpha > 0f) {
                Modifier.drawWithContent {
                    drawContent()
                    val r = radius.toPx()
                    drawLine(highlight, Offset(r, 1.dp.toPx()), Offset(size.width - r, 1.dp.toPx()), strokeWidth = 1.dp.toPx())
                }
            } else {
                Modifier
            },
        )
    val interactive = if (onClick != null) {
        base.innovaClickable(
            enabled = enabled,
            shape = shape,
            baseColor = fill,
            onClickLabel = onClickLabel,
            interactionSource = remember { MutableInteractionSource() },
            onClick = onClick,
        )
    } else {
        base.background(fill, shape)
    }
    Column(interactive.padding(contentPadding), verticalArrangement = verticalArrangement, content = content)
}

/** Small uppercase-free section label used above lists inside panels. */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(bottom = InnovaTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = InnovaTheme.typography.label,
            color = InnovaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textTertiary, maxLines = 1)
        }
        trailingContent?.invoke()
    }
}

/** Hairline divider in `outline`. */
@Composable
fun Hairline(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    androidx.compose.foundation.layout.Box(
        modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(1.dp)
            .background(InnovaTheme.colors.outline),
    )
}
