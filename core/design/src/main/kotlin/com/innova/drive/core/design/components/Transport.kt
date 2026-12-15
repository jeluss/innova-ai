package com.innova.drive.core.design.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme

enum class RepeatState { OFF, ALL, ONE }

/**
 * Transport row: [shuffle] / previous / play-pause / next / [repeat].
 * Previous/next plain icons in `minTouch` hit boxes, play/pause `primaryControl` neutral disc (compact: `minTouch`). Shuffle/repeat, active = accent.
 * Pass `null` for [shuffle]/[repeat] to hide those buttons (e.g. live radio).
 */
@Composable
fun TransportControls(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    canPrevious: Boolean = true,
    canNext: Boolean = true,
    loading: Boolean = false,
    shuffle: Boolean? = null,
    onShuffle: () -> Unit = {},
    repeat: RepeatState? = null,
    onRepeat: () -> Unit = {},
    compact: Boolean = false,
    spacing: Dp = if (compact) 4.dp else InnovaTheme.spacing.l,
) {
    // Fits any width: buttons and gaps shrink (down to 44 dp hit boxes) before a control would be cut off.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val minTouch = InnovaTheme.sizes.minTouch
        val play = if (compact) minTouch else InnovaTheme.sizes.primaryControl
        val count = 2 + (if (shuffle != null) 1 else 0) + (if (repeat != null) 1 else 0)
        val needed = play + minTouch * count + spacing * (count)
        val f = if (maxWidth == Dp.Infinity || maxWidth >= needed) 1f else (maxWidth / needed).coerceIn(0.58f, 1f)
        val btn = minTouch * f
        val gap = spacing * f
        val icon = (if (compact) 28.dp else InnovaTheme.sizes.iconLarge) * f.coerceAtLeast(0.8f)
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shuffle != null) {
                InnovaIconButton(
                    icon = InnovaIcons.Shuffle,
                    contentDescription = stringResource(R.string.innova_shuffle),
                    onClick = onShuffle,
                    selected = shuffle,
                    tint = if (shuffle) InnovaTheme.colors.primary else InnovaTheme.colors.textSecondary,
                    size = btn,
                )
            }
            InnovaIconButton(
                icon = InnovaIcons.Previous,
                contentDescription = stringResource(R.string.innova_previous),
                onClick = onPrevious,
                enabled = canPrevious,
                iconSize = icon,
                size = btn,
            )
            PlayPauseButton(isPlaying, onPlayPause, loading = loading, size = play * f)
            InnovaIconButton(
                icon = InnovaIcons.Next,
                contentDescription = stringResource(R.string.innova_next),
                onClick = onNext,
                enabled = canNext,
                iconSize = icon,
                size = btn,
            )
            if (repeat != null) {
                InnovaIconButton(
                    icon = if (repeat == RepeatState.ONE) InnovaIcons.RepeatOne else InnovaIcons.Repeat,
                    contentDescription = stringResource(R.string.innova_repeat),
                    onClick = onRepeat,
                    selected = repeat != RepeatState.OFF,
                    tint = if (repeat != RepeatState.OFF) InnovaTheme.colors.primary else InnovaTheme.colors.textSecondary,
                    size = btn,
                )
            }
        }
    }
}

/**
 * Circular play/pause, v4: a neutral `textPrimary` disc with a `background` glyph (the accent stays for state, not
 * for the biggest control); dims while pressed, focus ring while focused (rotary / D-pad). Inline spinner while [loading].
 */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true,
    size: Dp = InnovaTheme.sizes.primaryControl,
) {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val label = stringResource(if (isPlaying) R.string.innova_pause else R.string.innova_play)
    val glass = LocalGlass.current
    // v5.1 car: a glowing accent ring on dark glass with an accent glyph; v4: a neutral disc.
    val fill by animatedStateColor(
        when {
            glass -> if (visuals.pressed && enabled) colors.primary.copy(alpha = 0.28f) else colors.primary.copy(alpha = 0.10f)
            visuals.pressed && enabled -> colors.textPrimary.copy(alpha = 0.78f)
            else -> colors.textPrimary
        },
        "playFill",
    )
    val glyph = if (glass) colors.primary else colors.background
    Box(
        modifier
            .size(size)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .then(
                if (glass) {
                    Modifier.drawBehind {
                        drawCircle(Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.35f), Color.Transparent), center, this.size.minDimension * 0.72f), this.size.minDimension * 0.72f)
                    }
                } else {
                    Modifier
                },
            )
            .focusRing(visuals.focused, CircleShape)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .then(if (glass) Modifier.border(2.5.dp, colors.primary, CircleShape) else Modifier)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(size * 0.36f),
                color = glyph,
                strokeWidth = 2.5.dp,
                trackColor = glyph.copy(alpha = 0f),
            )
        } else {
            Icon(
                if (isPlaying) InnovaIcons.Pause else InnovaIcons.Play,
                contentDescription = null,
                tint = glyph,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}
