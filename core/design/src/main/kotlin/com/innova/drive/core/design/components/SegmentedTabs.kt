package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

@Immutable
data class SegmentedTab<K>(val key: K, val label: String, val icon: ImageVector? = null, val badge: ImageVector? = null)

/**
 * Segmented tabs: pills inside a `surface` track that is `minTouch` tall (76 dp car / 48 dp phone).
 * Selected = `primaryMuted` fill + `primary` text. Tabs share the width equally.
 */
@Composable
fun <K> SegmentedTabs(
    tabs: List<SegmentedTab<K>>,
    selected: K,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val trackShape = RoundedCornerShape(InnovaTheme.shapes.medium)
    Row(
        modifier
            .fillMaxWidth()
            .height(InnovaTheme.sizes.minTouch)
            .clip(trackShape)
            .background(colors.surface, trackShape)
            .border(1.dp, colors.outline, trackShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { tab ->
            SegmentPill(tab, tab.key == selected, onClick = { onSelect(tab.key) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun <K> SegmentPill(tab: SegmentedTab<K>, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed -> colors.surfacePressed
            selected -> colors.primaryMuted
            visuals.focused -> colors.focusFill
            else -> colors.primaryMuted.copy(alpha = 0f)
        },
        "segment",
    )
    Box(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(fill, shape)
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = InnovaTheme.spacing.s)) {
            if (tab.icon != null) {
                Icon(tab.icon, null, tint = if (selected) colors.primary else colors.textSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
            }
            Text(
                tab.label,
                style = InnovaTheme.typography.label,
                color = if (selected) colors.primary else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (tab.badge != null) {
                Spacer(Modifier.width(InnovaTheme.spacing.xs))
                Icon(tab.badge, null, tint = colors.textTertiary, modifier = Modifier.size(14.dp))
            }
        }
    }
}
