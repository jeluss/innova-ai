package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.innova.drive.core.design.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

private enum class ButtonKind { PRIMARY, SECONDARY, GHOST }

/**
 * The screen's one call to action: filled accent (`primary`), `onPrimary` text, `minTouch` tall (76 dp car / 48 dp
 * phone), radius 8, optional leading icon, inline loading. Use at most one per screen.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = InnovaButton(ButtonKind.PRIMARY, text, onClick, modifier, icon, enabled, loading)

/** v4 secondary button: no fill, 1 dp `outlineStrong` hairline, `textPrimary` text; same metrics as [PrimaryButton]. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = InnovaButton(ButtonKind.SECONDARY, text, onClick, modifier, icon, enabled, loading)

/** Borderless text button for tertiary actions (accent text). */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) = InnovaButton(ButtonKind.GHOST, text, onClick, modifier, icon, enabled, false)

@Composable
private fun InnovaButton(
    kind: ButtonKind,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector?,
    enabled: Boolean,
    loading: Boolean,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val clickable = enabled && !loading
    val loadingLabel = stringResource(R.string.innova_loading)
    val (targetFill, content) = when (kind) {
        ButtonKind.PRIMARY -> (if (visuals.pressed && clickable) colors.primary.copy(alpha = 0.82f) else colors.primary) to colors.onPrimary
        ButtonKind.SECONDARY -> when {
            visuals.pressed && clickable -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surfacePressed.copy(alpha = 0f)
        } to colors.textPrimary
        ButtonKind.GHOST -> when {
            visuals.pressed && clickable -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surface.copy(alpha = 0f)
        } to colors.primary
    }
    val fill by animatedStateColor(targetFill, "button")
    Row(
        modifier
            .defaultMinSize(minHeight = InnovaTheme.sizes.minTouch)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(shape)
            .background(fill, shape)
            .then(if (kind == ButtonKind.SECONDARY && !visuals.focused) Modifier.border(1.dp, colors.outlineStrong, shape) else Modifier)
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, enabled = clickable, role = Role.Button, onClick = onClick)
            .semantics { if (loading) stateDescription = loadingLabel }
            .padding(horizontal = if (isCarSurface()) InnovaTheme.spacing.xl else InnovaTheme.spacing.l),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(InnovaTheme.sizes.iconSmall), color = content, strokeWidth = 2.dp, trackColor = Color.Transparent)
            Spacer(Modifier.width(InnovaTheme.spacing.s + 2.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (kind == ButtonKind.SECONDARY) colors.textSecondary else content, modifier = Modifier.size(InnovaTheme.sizes.iconSmall + 2.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.s + 2.dp))
        }
        // Two lines before an ellipsis: narrow columns wrap a longer action ("Park yerini kaydet") instead of cutting it.
        Text(text, style = InnovaTheme.typography.label, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/**
 * Icon-only button: the icon stands alone. Hit box is at least `minTouch` (76 dp car). [selected] tints the icon
 * `primary` (shuffle / repeat / favourite). [filled] (v4) draws a 1 dp hairline ring instead of a filled circle, for
 * the rare icon that must read as a button over busy content. Pressed = neutral tone, focused = ring.
 */
@Composable
fun InnovaIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    filled: Boolean = false,
    size: Dp = InnovaTheme.sizes.minTouch,
    iconSize: Dp = InnovaTheme.sizes.icon,
    tint: Color? = null,
    stateDescription: String? = null,
) {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val bg by animatedStateColor(
        when {
            visuals.pressed && enabled -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surfacePressed.copy(alpha = 0f)
        },
        "iconButton",
    )
    Box(
        modifier
            .size(size)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .then(if (filled && !visuals.focused) Modifier.border(1.dp, colors.outlineStrong, CircleShape) else Modifier)
            .focusRing(visuals.focused, CircleShape)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                if (stateDescription != null) this.stateDescription = stateDescription
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint ?: if (selected) colors.primary else colors.textPrimary,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * v4 filter / sort toggle: text (+ optional icon) on the canvas, no pill. Resting = `textSecondary`; selected = accent
 * text and icon + a 2 dp accent bar under the label. `minTouch` tall hit area (the visual is lighter than the target);
 * pressed = neutral tone, focused = ring, disabled = 38 % alpha.
 */
@Composable
fun InnovaChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed && enabled -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surfacePressed.copy(alpha = 0f)
        },
        "chip",
    )
    val content by animatedStateColor(if (selected) colors.primary else colors.textSecondary, "chipText")
    val bar by animatedStateColor(if (selected) colors.primary else colors.primary.copy(alpha = 0f), "chipBar")
    val hPad = if (isCarSurface() && !InnovaTheme.sizes.compact) InnovaTheme.spacing.l else InnovaTheme.spacing.m
    Box(
        modifier
            .height(InnovaTheme.sizes.minTouch)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected; role = Role.Tab },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .height(InnovaTheme.sizes.pill)
                .background(fill, shape)
                .focusRing(visuals.focused, shape)
                .drawBehind {
                    // Accent bar under the label only (inside the padding), a few dp above the pill's bottom.
                    if (bar.alpha > 0f) {
                        val h = 2.dp.toPx()
                        val inset = hPad.toPx()
                        drawRect(bar, topLeft = Offset(inset, size.height - h - 4.dp.toPx()), size = Size((size.width - inset * 2).coerceAtLeast(0f), h))
                    }
                }
                .padding(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = content, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
                Spacer(Modifier.width(InnovaTheme.spacing.s))
            }
            Text(
                text,
                style = InnovaTheme.typography.label,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
