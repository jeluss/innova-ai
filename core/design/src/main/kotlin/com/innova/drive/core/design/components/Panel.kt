package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.GlassTokens
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Content group. v4: flat by default — no fill, no border, content sits on the canvas and only the padding groups it.
 * [elevated] / [selected] make it the screen's one raised surface: `surface` tone + 1 dp `outline` hairline, radius
 * [radius] (8 dp), never a gradient. Clickable when [onClick] is set (neutral pressed tone, focus ring, disabled alpha).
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
    radius: Dp = InnovaTheme.shapes.small,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = InnovaTheme.colors
    // v4: 8 dp at most; callers that still pass the old 12 / 16 dp get the small radius.
    val glass = LocalGlass.current
    val shape = if (glass) GlassTokens.shape else RoundedCornerShape(minOf(radius, InnovaTheme.shapes.small))
    val raised = selected || elevated
    val fill = if (raised) colors.surface else Color.Transparent
    val base = modifier.then(if (raised) Modifier.border(1.dp, if (glass) colors.outlineStrong else colors.outline, shape) else Modifier).clip(shape)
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

/** Small sentence-case section label above a group (never decorative uppercase). */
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
            style = InnovaTheme.typography.overline,
            color = InnovaTheme.colors.textSecondary,
            maxLines = 2,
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

/** Vertical 1 dp hairline in `outline` (column separators, e.g. Home hero | glance, list | detail). */
@Composable
fun VerticalHairline(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(InnovaTheme.colors.outline),
    )
}
