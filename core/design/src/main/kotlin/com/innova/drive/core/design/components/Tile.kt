package com.innova.drive.core.design.components

import androidx.compose.foundation.border
import com.innova.drive.core.design.theme.GlassTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Launcher entry, v4: an outline icon standing alone (no well, no card) over a short one-word label. Pressed = brief
 * neutral tone, focused = focus ring; nothing is drawn at rest. [compact] puts icon and title side by side in one
 * `minTouch` tall row (category lists). Labels must be short: callers choose how many tiles fit (see
 * [launcherTileWidth]) instead of shrinking or truncating them. [accent] tints the icon (default `textPrimary`; use
 * `primary` only for an active entry).
 */
@Composable
fun Tile(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    compact: Boolean = false,
    /** Icon tint; `textPrimary` by default. */
    accent: Color? = null,
) {
    val tint = accent ?: InnovaTheme.colors.textPrimary
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val type = InnovaTheme.typography
    val colors = InnovaTheme.colors
    val car = isCarSurface()
    if (compact) {
        Row(
            modifier
                .defaultMinSize(minHeight = InnovaTheme.sizes.minTouch)
                .innovaClickable(enabled = enabled, shape = shape, onClick = onClick)
                .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TileIcon(icon, tint, if (car && !InnovaTheme.sizes.compact) 28.dp else 24.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f)) {
                Text(title, style = type.titleSmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = if (car) type.bodySmall else type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    } else {
        val sizes = InnovaTheme.sizes
        val pad = if (sizes.compact) InnovaTheme.spacing.xs else InnovaTheme.spacing.s
        val glass = LocalGlass.current
        Column(
            modifier
                .defaultMinSize(minHeight = sizes.launcherTile)
                .then(if (glass) Modifier.border(1.dp, GlassTokens.stroke, GlassTokens.shape) else Modifier)
                .innovaClickable(
                    enabled = enabled,
                    shape = if (glass) GlassTokens.shape else shape,
                    baseColor = if (glass) GlassTokens.fill else Color.Transparent,
                    onClick = onClick,
                )
                .padding(vertical = pad, horizontal = InnovaTheme.spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TileIcon(icon, tint, (sizes.launcherIcon * 0.6f).coerceAtLeast(24.dp))
            Spacer(Modifier.height(if (sizes.compact) InnovaTheme.spacing.xs else InnovaTheme.spacing.s))
            Text(title, style = type.label, color = colors.textPrimary, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
            if (subtitle != null) {
                Text(subtitle, style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * Inline shortcut (v4 dock / menu entry): outline icon + one-word label side by side, no container. `minTouch` tall
 * hit area that also covers the padding; pressed = neutral tone, focused = ring, [selected] = accent icon + label.
 * Width is the content's own unless the caller sets one. Labels are never ellipsized ([shortcutItemWidth] tells
 * callers how much room one needs).
 */
@Composable
fun ShortcutItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    /** Inside a container that is already glass (the v5.1 dock bar): no pill of its own. */
    plain: Boolean = false,
) {
    val colors = InnovaTheme.colors
    val sizes = InnovaTheme.sizes
    val glass = LocalGlass.current && !plain
    Row(
        modifier
            .defaultMinSize(minHeight = sizes.minTouch, minWidth = sizes.minTouch)
            .then(if (glass) Modifier.border(1.dp, GlassTokens.stroke, GlassTokens.rowShape) else Modifier)
            .innovaClickable(
                enabled = enabled,
                shape = if (glass) GlassTokens.rowShape else RoundedCornerShape(InnovaTheme.shapes.small),
                baseColor = if (glass) GlassTokens.fill else Color.Transparent,
                onClick = onClick,
            )
            .padding(horizontal = shortcutItemPadding()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) colors.primary else colors.textPrimary, modifier = Modifier.size(sizes.icon))
        Spacer(Modifier.width(shortcutItemGap()))
        Text(
            label,
            style = InnovaTheme.typography.label,
            color = if (selected) colors.primary else colors.textPrimary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Horizontal padding inside a [ShortcutItem]. */
@Composable
fun shortcutItemPadding(): Dp = if (InnovaTheme.sizes.compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m

/** Gap between a [ShortcutItem]'s icon and label. */
@Composable
fun shortcutItemGap(): Dp = if (InnovaTheme.sizes.compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m

/** Width a [ShortcutItem] with a label of [labelWidth] needs (icon + gap + label + padding, never below the touch size). */
@Composable
fun shortcutItemWidth(labelWidth: Dp): Dp =
    maxOf(InnovaTheme.sizes.minTouch, InnovaTheme.sizes.icon + shortcutItemGap() + labelWidth + shortcutItemPadding() * 2 + 2.dp)

/** Car launcher icon slot (regular tier; the compact tier uses `InnovaSizes.launcherIcon`). The icon itself is drawn smaller, without a well. */
val LauncherIconCar: Dp = 56.dp

/** Minimum height of a car launcher tile (well + gap + one label line + padding); see `InnovaSizes.launcherTile`. */
val LauncherTileHeightCar: Dp = 104.dp

/** Width a launcher tile needs so that a label of [labelWidth] fits on one line; never below the touch size. */
fun launcherTileWidth(labelWidth: Dp, minTouch: Dp): Dp = maxOf(minTouch + 16.dp, labelWidth + 20.dp)

/** Height of one launcher tile row in the current tier. */
val launcherTileHeight: Dp @Composable get() = InnovaTheme.sizes.launcherTile

@Composable
private fun TileIcon(icon: ImageVector, tint: Color, size: Dp) {
    Icon(icon, null, tint = tint, modifier = Modifier.size(size))
}
