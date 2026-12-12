package com.innova.drive.core.design.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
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

/** Tween of the theme's short duration, or a snap when motion is reduced. */
@Composable
fun <T> innovaTween(durationMs: Int = InnovaTheme.motion.short): AnimationSpec<T> =
    if (InnovaTheme.motion.enabled) tween(durationMs, easing = FastOutSlowInEasing) else snap()

/** Colour that eases between states (pressed/focused/selected) in 120 ms; snaps with reduced motion. */
@Composable
fun animatedStateColor(target: Color, label: String = "stateColor"): State<Color> =
    animateColorAsState(target, innovaTween(), label = label)

/**
 * Rotary / D-pad / keyboard focus ring: a [width] ring in `focus` colour with a 1.5 dp `background` gap inside it,
 * so the ring stays visible on filled controls (primary buttons, selected pills) as well as on transparent ones.
 * [width] defaults to the surface's token (3 dp car, 2 dp phone).
 */
@Composable
fun Modifier.focusRing(focused: Boolean, shape: Shape, width: Dp = InnovaTheme.sizes.focusRing): Modifier =
    if (focused) {
        val colors = InnovaTheme.colors
        // Outer modifier draws last → the focus colour sits on top of the gap line.
        this.border(width, colors.focus, shape).border(width * 1.5f, colors.background, shape)
    } else {
        this
    }

/**
 * Standard INNOVA clickable: no ripple, a brief neutral `surfacePressed` tone while pressed, `focusFill` tint + focus ring while
 * focused, 38 % alpha when disabled; state colours ease in 120 ms. [baseColor] is the resting background.
 * Clickables are focusable, so every control built on this is reachable with rotary / D-pad and activates with
 * Enter / D-pad centre.
 */
@Composable
fun Modifier.innovaClickable(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(InnovaTheme.shapes.small),
    baseColor: Color = Color.Transparent,
    pressedColor: Color = InnovaTheme.colors.surfacePressed,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val target = when {
        visuals.pressed && enabled -> pressedColor
        visuals.focused -> InnovaTheme.colors.focusFill.compositeOverOrSelf(baseColor)
        else -> baseColor
    }
    val bg by animatedStateColor(target, "innovaClickable")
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

/** [this] (translucent tint) composited over [base]; a transparent base keeps the tint as is. */
internal fun Color.compositeOverOrSelf(base: Color): Color =
    if (base.alpha == 0f) this else androidx.compose.ui.graphics.lerp(base, this.copy(alpha = 1f), this.alpha)

/** Which edge a [selectionBar] / [hairlineEdge] is drawn on. */
enum class LineEdge { START, END, TOP, BOTTOM }

/**
 * v4 selection mark: a short [width] bar in the accent on one [edge] of the element (rail item, list row, tab), drawn
 * in the draw pass (no layout, no recomposition while it fades). [length] is the fraction of the edge it covers,
 * centred; [outset] moves it outwards (e.g. to sit flush with the rail's edge). Fades in [InnovaMotion.short].
 */
@Composable
fun Modifier.selectionBar(
    selected: Boolean,
    edge: LineEdge = LineEdge.START,
    width: Dp = 3.dp,
    length: Float = 0.5f,
    outset: Dp = 0.dp,
    color: Color = InnovaTheme.colors.primary,
): Modifier {
    val c by animatedStateColor(if (selected) color else color.copy(alpha = 0f), "selectionBar")
    return this.drawBehind {
        if (c.alpha <= 0f) return@drawBehind
        val w = width.toPx()
        val o = outset.toPx()
        when (edge) {
            LineEdge.START, LineEdge.END -> {
                val h = size.height * length.coerceIn(0f, 1f)
                val x = if (edge == LineEdge.START) -o else size.width - w + o
                drawRect(c, topLeft = Offset(x, (size.height - h) / 2f), size = Size(w, h))
            }
            LineEdge.TOP, LineEdge.BOTTOM -> {
                val l = size.width * length.coerceIn(0f, 1f)
                val y = if (edge == LineEdge.TOP) -o else size.height - w + o
                drawRect(c, topLeft = Offset((size.width - l) / 2f, y), size = Size(l, w))
            }
        }
    }
}

/** A 1 dp hairline in `outline` along one [edge] of the element, drawn behind its content (no extra layout). */
@Composable
fun Modifier.hairlineEdge(edge: LineEdge = LineEdge.BOTTOM, color: Color = InnovaTheme.colors.outline, inset: Dp = 0.dp): Modifier =
    this.drawBehind {
        val t = 1.dp.toPx()
        val i = inset.toPx()
        when (edge) {
            LineEdge.TOP -> drawRect(color, topLeft = Offset(i, 0f), size = Size((size.width - i).coerceAtLeast(0f), t))
            LineEdge.BOTTOM -> drawRect(color, topLeft = Offset(i, size.height - t), size = Size((size.width - i).coerceAtLeast(0f), t))
            LineEdge.START -> drawRect(color, topLeft = Offset(0f, i), size = Size(t, (size.height - i).coerceAtLeast(0f)))
            LineEdge.END -> drawRect(color, topLeft = Offset(size.width - t, i), size = Size(t, (size.height - i).coerceAtLeast(0f)))
        }
    }
