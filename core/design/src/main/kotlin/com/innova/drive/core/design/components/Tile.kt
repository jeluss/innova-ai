package com.innova.drive.core.design.components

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
 * Launcher tile, flat (no card, no stroke): an outline icon in a filled rounded well with a short one-word label
 * underneath (`label`, `textPrimary`). Pressed / focused fill the whole tile. [compact] puts icon and title side by
 * side in one `minTouch` tall row instead (category grids). Labels must be short: callers choose how many tiles fit
 * (see [launcherTileWidth]) instead of shrinking or truncating them. [accent] tints the icon (default `primary`).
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
    /** Icon tint; `primary` by default. */
    accent: Color? = null,
) {
    val tint = accent ?: InnovaTheme.colors.primary
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    val type = InnovaTheme.typography
    val colors = InnovaTheme.colors
    val car = isCarSurface()
    if (compact) {
        Row(
            modifier
                .defaultMinSize(minHeight = InnovaTheme.sizes.minTouch)
                .innovaClickable(enabled = enabled, shape = shape, onClick = onClick)
                .padding(InnovaTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TileIcon(icon, tint, if (car && !InnovaTheme.sizes.compact) LauncherIconCar else 40.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(title, style = type.titleSmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = if (car) type.bodySmall else type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    } else {
        val sizes = InnovaTheme.sizes
        // Compact car tier (short canvases): 36 dp well, tighter padding, 68 dp tile (still ≥ 56 dp hit box).
        val pad = if (sizes.compact) InnovaTheme.spacing.xs else InnovaTheme.spacing.s
        Column(
            modifier
                .defaultMinSize(minHeight = sizes.launcherTile)
                .innovaClickable(enabled = enabled, shape = shape, onClick = onClick)
                .padding(vertical = pad, horizontal = InnovaTheme.spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TileIcon(icon, tint, sizes.launcherIcon)
            Spacer(Modifier.height(if (sizes.compact) InnovaTheme.spacing.xxs else InnovaTheme.spacing.s))
            Text(title, style = type.label, color = colors.textPrimary, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
            if (subtitle != null) {
                Text(subtitle, style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Car launcher icon well (regular tier; the compact tier uses `InnovaSizes.launcherIcon`). */
val LauncherIconCar: Dp = 56.dp

/** Minimum height of a car launcher tile (well + gap + one label line + padding); see `InnovaSizes.launcherTile`. */
val LauncherTileHeightCar: Dp = 104.dp

/** Width a launcher tile needs so that a label of [labelWidth] fits on one line; never below the touch size. */
fun launcherTileWidth(labelWidth: Dp, minTouch: Dp): Dp = maxOf(minTouch + 16.dp, labelWidth + 20.dp)

/** Height of one launcher tile row in the current tier. */
val launcherTileHeight: Dp @Composable get() = InnovaTheme.sizes.launcherTile

@Composable
private fun TileIcon(icon: ImageVector, tint: Color, size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(InnovaTheme.shapes.large))
            .background(InnovaTheme.colors.surfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(maxOf(size * 0.5f, 20.dp)))
    }
}
