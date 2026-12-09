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
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme

enum class RepeatState { OFF, ALL, ONE }

/**
 * Transport row: [shuffle] / previous / play-pause / next / [repeat].
 * Previous/next 32 dp icons in 56 dp boxes, play/pause 64 dp circle with 2 dp `primary` ring
 * (filled `primary` when focused or pressed). Shuffle/repeat 24 dp, active = `primary`.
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
        PlayPauseButton(isPlaying, onPlayPause, loading = loading, size = if (compact) 56.dp else InnovaTheme.sizes.primaryControl)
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

/** Circular play/pause: 2 dp `primary` ring; filled `primary` while focused/pressed. */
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
    val filled = visuals.focused || visuals.pressed
    val label = stringResource(if (isPlaying) R.string.innova_pause else R.string.innova_play)
    Box(
        modifier
            .size(size)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(CircleShape)
            .background(if (filled) colors.primary else Color.Transparent, CircleShape)
            .border(2.dp, colors.primary, CircleShape)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = if (filled) colors.onPrimary else colors.primary,
                strokeWidth = 2.dp,
                trackColor = Color.Transparent,
            )
        } else {
            Icon(
                if (isPlaying) InnovaIcons.Pause else InnovaIcons.Play,
                contentDescription = null,
                tint = if (filled) colors.onPrimary else colors.primary,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}
