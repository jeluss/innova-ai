package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/** Opacity applied to disabled controls (DESIGN.md: 38 %). */
const val DisabledAlpha = 0.38f

/** Visual interaction state shared by every INNOVA control. */
@Immutable
data class InteractionVisuals(val pressed: Boolean, val focused: Boolean)

@Composable
fun rememberInteractionVisuals(source: InteractionSource): InteractionVisuals {
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    return InteractionVisuals(pressed, focused)
}

/** 2 dp `primary` ring drawn when the element has rotary/keyboard focus. */
@Composable
fun Modifier.focusRing(focused: Boolean, shape: Shape, width: Dp = 2.dp): Modifier =
    if (focused) this.border(width, InnovaTheme.colors.primary, shape) else this

/**
 * Standard INNOVA clickable: no ripple, `surfacePressed` fill while pressed, focus ring while focused,
 * 38 % alpha when disabled. [baseColor] is the resting background (transparent for text-only rows).
 */
@Composable
fun Modifier.innovaClickable(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(InnovaTheme.shapes.medium),
    baseColor: Color = Color.Transparent,
    pressedColor: Color = InnovaTheme.colors.surfacePressed,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val bg = if (visuals.pressed && enabled) pressedColor else baseColor
    return this
        .alpha(if (enabled) 1f else DisabledAlpha)
        .focusRing(visuals.focused, shape)
        .background(bg, shape)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}
