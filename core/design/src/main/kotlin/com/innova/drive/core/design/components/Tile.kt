package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Home shortcut tile: surface panel, outline icon in a tinted 12 dp rounded square, title `titleSmall`, subtitle
 * `caption` secondary. [compact] lays icon and text side by side in a single `minTouch` tall row (800×480 class);
 * otherwise the icon sits top-left above the text. Use equal weights in a row.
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
    /** Icon tint; `primary` by default. Semantic colours (warning, danger) for alert tiles. */
    accent: Color? = null,
) {
    val tint = accent ?: InnovaTheme.colors.primary
    if (compact) {
        Panel(
            modifier = modifier.defaultMinSize(minHeight = InnovaTheme.sizes.minTouch),
            onClick = onClick,
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TileIcon(icon, tint, 40.dp)
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Column(Modifier.weight(1f)) { TileText(title, subtitle) }
            }
        }
    } else {
        Panel(
            modifier = modifier.defaultMinSize(minHeight = 112.dp),
            onClick = onClick,
            enabled = enabled,
            contentPadding = PaddingValues(InnovaTheme.spacing.m),
            verticalArrangement = Arrangement.Top,
        ) {
            TileIcon(icon, tint, 44.dp)
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            TileText(title, subtitle)
        }
    }
}

@Composable
private fun TileIcon(icon: ImageVector, tint: Color, size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
private fun TileText(title: String, subtitle: String?) {
    Text(
        title,
        style = InnovaTheme.typography.titleSmall,
        color = InnovaTheme.colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (subtitle != null) {
        Text(
            subtitle,
            style = InnovaTheme.typography.caption,
            color = InnovaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
