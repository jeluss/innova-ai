package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

@Immutable
data class NavRailEntry<K>(val key: K, val icon: ImageVector, val label: String)

/**
 * Left navigation rail (72 dp car). Outline icons 26 dp in 56 dp hit boxes; gaps shrink on short
 * screens and the rail scrolls rather than clipping when even that is not enough.
 */
@Composable
fun <K> NavRail(
    entries: List<NavRailEntry<K>>,
    selected: K?,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier
            .width(InnovaTheme.sizes.navRailWidth)
            .fillMaxHeight()
            .background(InnovaTheme.colors.background),
    ) {
        val hit = InnovaTheme.sizes.minTouch
        val needed = hit * entries.size
        val free = maxHeight - needed - 16.dp
        val gap = (free / (entries.size + 1).coerceAtLeast(1)).coerceIn(2.dp, 12.dp)
        Column(
            Modifier
                .fillMaxHeight()
                .width(InnovaTheme.sizes.navRailWidth)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            entries.forEach { entry ->
                NavRailItem(
                    icon = entry.icon,
                    label = entry.label,
                    selected = entry.key == selected,
                    onClick = { onSelect(entry.key) },
                )
            }
        }
    }
}

/** One rail item. Selected = 12 dp rounded square `primaryMuted`, icon `primary`. */
@Composable
fun NavRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill = when {
        selected -> colors.primaryMuted
        visuals.pressed -> colors.surfacePressed
        else -> Color.Transparent
    }
    Box(
        modifier
            .size(InnovaTheme.sizes.minTouch)
            .clip(shape)
            .background(fill, shape)
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (selected) colors.primary else colors.textSecondary, modifier = Modifier.size(26.dp))
    }
}
