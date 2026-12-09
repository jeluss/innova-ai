package com.innova.drive.core.design.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Home shortcut tile: surface panel, 28 dp outline icon `primary` top-left, title `titleSmall`,
 * subtitle `caption` secondary. Use equal weights in a row.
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
) {
    Panel(
        modifier = modifier.defaultMinSize(minHeight = if (compact) 76.dp else 92.dp),
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.m),
        verticalArrangement = Arrangement.Top,
    ) {
        Icon(icon, null, tint = InnovaTheme.colors.primary, modifier = Modifier.size(if (compact) 24.dp else 28.dp))
        Spacer(Modifier.height(if (compact) InnovaTheme.spacing.s else InnovaTheme.spacing.m))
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
}
