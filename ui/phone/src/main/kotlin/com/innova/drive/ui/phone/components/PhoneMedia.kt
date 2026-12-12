package com.innova.drive.ui.phone.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.innova.drive.core.design.components.monogramOf
import com.innova.drive.core.design.R as DesignR
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.animatedStateColor
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.rememberInteractionVisuals
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme

/*
 * Phone media primitives (v4). The play control is neutral (a `textPrimary` disc with a canvas-coloured glyph), so
 * the accent stays rare; previous / next are bare glyphs. The progress line is a 2 dp neutral rule.
 */

/**
 * The single surface a media screen may use: flat `surface` fill, radius 8, no stroke, no gradient. 16 dp padding.
 */
@Composable
fun MediaSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(PhoneTheme.radius)
    Column(
        modifier.fillMaxWidth().clip(shape).background(heroFill, shape).padding(InnovaTheme.spacing.l),
        content = content,
    )
}

/** Previous / play-pause / next. 56 dp play disc; 48 dp icon buttons. Same semantics as the shared transport. */
@Composable
fun PhoneTransport(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    canPrevious: Boolean = true,
    canNext: Boolean = true,
    loading: Boolean = false,
    enabled: Boolean = true,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xl, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InnovaIconButton(
            icon = InnovaIcons.Previous,
            contentDescription = stringResource(DesignR.string.innova_previous),
            onClick = onPrevious,
            enabled = canPrevious && enabled,
            iconSize = 28.dp,
            tint = InnovaTheme.colors.textPrimary,
        )
        PhonePlayPause(isPlaying, onPlayPause, loading = loading, enabled = enabled)
        InnovaIconButton(
            icon = InnovaIcons.Next,
            contentDescription = stringResource(DesignR.string.innova_next),
            onClick = onNext,
            enabled = canNext && enabled,
            iconSize = 28.dp,
            tint = InnovaTheme.colors.textPrimary,
        )
    }
}

/** Neutral play/pause disc: pressed dims, focus ring, inline spinner while [loading], 38 % when disabled. */
@Composable
fun PhonePlayPause(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 56.dp,
) {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val label = stringResource(if (isPlaying) DesignR.string.innova_pause else DesignR.string.innova_play)
    val fill by animatedStateColor(if (visuals.pressed && enabled) colors.textPrimary.copy(alpha = 0.78f) else colors.textPrimary, "phonePlay")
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
            CircularProgressIndicator(Modifier.size(size * 0.36f), color = colors.background, strokeWidth = 2.dp, trackColor = Color.Transparent)
        } else {
            Icon(if (isPlaying) InnovaIcons.Pause else InnovaIcons.Play, null, tint = colors.background, modifier = Modifier.size(size * 0.46f))
        }
    }
}

/** 2 dp progress rule: hairline track, `textPrimary` fill. */
@Composable
fun PhoneProgress(progress: Float, modifier: Modifier = Modifier) {
    val track = PhoneTheme.hairline
    val fill = InnovaTheme.colors.textPrimary
    val p = progress.coerceIn(0f, 1f)
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        drawRect(track)
        if (p > 0f) drawRect(fill, size = Size(size.width * p, size.height))
    }
}

/** Channel / source monogram: two letters in `textSecondary` inside a 1 dp neutral outline, radius 8. No fill. */
@Composable
fun PhoneMonogram(text: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val shape = RoundedCornerShape(PhoneTheme.radius)
    Box(modifier.size(size).border(1.dp, PhoneTheme.hairline, shape), contentAlignment = Alignment.Center) {
        Text(
            monogramOf(text),
            style = PhoneTheme.typography.caption.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp),
            color = InnovaTheme.colors.textSecondary,
            maxLines = 1,
        )
    }
}
