package com.innova.drive.core.design.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

private enum class ButtonKind { PRIMARY, SECONDARY, GHOST }

/** Filled `primary` button, `minTouch` tall (76 dp car / 48 dp phone), radius 12, optional leading icon, inline loading. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = InnovaButton(ButtonKind.PRIMARY, text, onClick, modifier, icon, enabled, loading)

/** Tonal button (`surfaceElevated` fill, no stroke), same metrics as [PrimaryButton]. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = InnovaButton(ButtonKind.SECONDARY, text, onClick, modifier, icon, enabled, loading)

/** Borderless text button for tertiary actions. */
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
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val clickable = enabled && !loading
    val loadingLabel = stringResource(R.string.innova_loading)
    val (targetFill, content) = when (kind) {
        ButtonKind.PRIMARY -> (if (visuals.pressed && clickable) colors.primary.copy(alpha = 0.82f) else colors.primary) to colors.onPrimary
        ButtonKind.SECONDARY -> when {
            visuals.pressed && clickable -> colors.surfacePressed
            visuals.focused -> colors.focusFill.compositeOverOrSelf(colors.surfaceElevated)
            else -> colors.surfaceElevated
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
            Icon(icon, contentDescription = null, tint = if (kind == ButtonKind.SECONDARY) colors.primary else content, modifier = Modifier.size(InnovaTheme.sizes.iconSmall + 2.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.s + 2.dp))
        }
        Text(text, style = InnovaTheme.typography.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Icon-only button. Hit box is at least `minTouch` (76 dp car). [selected] tints the icon `primary`
 * (used for shuffle/repeat/favourite). [filled] draws a `surfaceElevated` circle behind the icon.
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
            filled -> colors.surfaceElevated
            else -> colors.surfaceElevated.copy(alpha = 0f)
        },
        "iconButton",
    )
    Box(
        modifier
            .size(size)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(CircleShape)
            .background(bg, CircleShape)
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
 * Filter/sort chip: filled pill (no stroke), `pill` tall visual (56 dp car / 40 dp phone) inside a `minTouch` tall
 * hit area. Resting = `surface` fill + `textSecondary`; selected = `primaryMuted` fill + `primary` text.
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
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed && enabled -> colors.surfacePressed
            selected -> colors.primaryMuted
            visuals.focused -> colors.focusFill.compositeOverOrSelf(colors.surface)
            else -> colors.surface
        },
        "chip",
    )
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
                .clip(shape)
                .background(fill, shape)
                .focusRing(visuals.focused, shape)
                .padding(horizontal = if (isCarSurface() && !InnovaTheme.sizes.compact) InnovaTheme.spacing.l + 4.dp else InnovaTheme.spacing.m + 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = if (selected) colors.primary else colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
                Spacer(Modifier.width(InnovaTheme.spacing.s))
            }
            Text(
                text,
                style = InnovaTheme.typography.label,
                color = if (selected) colors.primary else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
