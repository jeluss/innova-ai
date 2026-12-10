package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme

enum class RepeatState { OFF, ALL, ONE }

/**
 * Transport row: [shuffle] / previous / play-pause / next / [repeat].
 * Previous/next icons in `minTouch` boxes, play/pause `primaryControl` filled disc (compact: ≤ 64 dp inside the
 * row's `minTouch` height). Shuffle/repeat, active = `primary`.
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
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shuffle != null) {
            InnovaIconButton(
                icon = InnovaIcons.Shuffle,
                contentDescription = stringResource(R.string.innova_shuffle),
                onClick = onShuffle,
                selected = shuffle,
                tint = if (shuffle) InnovaTheme.colors.primary else InnovaTheme.colors.textSecondary,
            )
        }
        InnovaIconButton(
            icon = InnovaIcons.Previous,
            contentDescription = stringResource(R.string.innova_previous),
            onClick = onPrevious,
            enabled = canPrevious,
            iconSize = if (compact) 28.dp else InnovaTheme.sizes.iconLarge,
        )
        PlayPauseButton(isPlaying, onPlayPause, loading = loading, size = if (compact) InnovaTheme.sizes.minTouch.coerceAtMost(64.dp) else InnovaTheme.sizes.primaryControl)
        InnovaIconButton(
            icon = InnovaIcons.Next,
            contentDescription = stringResource(R.string.innova_next),
            onClick = onNext,
            enabled = canNext,
            iconSize = if (compact) 28.dp else InnovaTheme.sizes.iconLarge,
        )
        if (repeat != null) {
            InnovaIconButton(
                icon = if (repeat == RepeatState.ONE) InnovaIcons.RepeatOne else InnovaIcons.Repeat,
                contentDescription = stringResource(R.string.innova_repeat),
                onClick = onRepeat,
                selected = repeat != RepeatState.OFF,
                tint = if (repeat != RepeatState.OFF) InnovaTheme.colors.primary else InnovaTheme.colors.textSecondary,
            )
        }
    }
}

/**
 * Circular play/pause: filled `primary` disc with `onPrimary` glyph (board 02); darkens while pressed, focus ring
 * while focused (rotary / D-pad). Shows an inline spinner while [loading].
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
    val fill by animatedStateColor(if (visuals.pressed && enabled) colors.primary.copy(alpha = 0.8f) else colors.primary, "playFill")
    Box(
        modifier
            .size(size)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .focusRing(visuals.focused, CircleShape)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(size * 0.36f),
                color = colors.onPrimary,
                strokeWidth = 2.5.dp,
                trackColor = colors.onPrimary.copy(alpha = 0f),
            )
        } else {
            Icon(
                if (isPlaying) InnovaIcons.Pause else InnovaIcons.Play,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}
