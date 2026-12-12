package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

@Immutable
data class SegmentedTab<K>(val key: K, val label: String, val icon: ImageVector? = null, val badge: ImageVector? = null)

/**
 * Tabs as flat pills (no track, no stroke), `minTouch` tall hit areas (76 dp car / 48 dp phone) with a `pill` tall
 * visual. Selected = `primaryMuted` fill + `primary` text; others `textSecondary` on the background.
 * Labels are never truncated: tabs share the width equally when every label fits, otherwise the row keeps each
 * tab at its natural width and scrolls horizontally (touch drag; rotary / D-pad focus brings tabs into view).
 */
@Composable
fun <K> SegmentedTabs(
    tabs: List<SegmentedTab<K>>,
    selected: K,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = InnovaTheme.typography
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val gap = InnovaTheme.spacing.xs
    val hPad = tabHorizontalPadding()
    val iconSize = InnovaTheme.sizes.iconSmall
    val natural: List<Dp> = remember(tabs, type.label, density) {
        tabs.map { tab ->
            val text = with(density) { measurer.measure(tab.label, type.label).size.width.toDp() }
            val icon = if (tab.icon != null) iconSize + 8.dp else 0.dp
            val badge = if (tab.badge != null) 18.dp else 0.dp
            text + icon + badge + hPad * 2 + 2.dp
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widest = natural.maxOrNull() ?: 0.dp
        val equalFits = widest * tabs.size + gap * (tabs.size - 1).coerceAtLeast(0) <= maxWidth
        if (equalFits) {
            Row(Modifier.fillMaxWidth().height(InnovaTheme.sizes.minTouch), horizontalArrangement = Arrangement.spacedBy(gap)) {
                tabs.forEach { tab -> SegmentPill(tab, tab.key == selected, onClick = { onSelect(tab.key) }, modifier = Modifier.weight(1f)) }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().height(InnovaTheme.sizes.minTouch).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                tabs.forEachIndexed { i, tab -> SegmentPill(tab, tab.key == selected, onClick = { onSelect(tab.key) }, modifier = Modifier.width(natural[i])) }
            }
        }
    }
}

@Composable
private fun tabHorizontalPadding(): Dp = when {
    InnovaTheme.sizes.compact -> InnovaTheme.spacing.m
    isCarSurface() -> InnovaTheme.spacing.l
    else -> InnovaTheme.spacing.s
}

@Composable
private fun <K> SegmentPill(tab: SegmentedTab<K>, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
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
            .height(InnovaTheme.sizes.minTouch)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(InnovaTheme.sizes.pill)
                .clip(shape)
                .background(fill, shape)
                .focusRing(visuals.focused, shape)
                .padding(horizontal = tabHorizontalPadding()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (tab.icon != null) {
                Icon(tab.icon, null, tint = if (selected) colors.primary else colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                tab.label,
                style = InnovaTheme.typography.label,
                color = if (selected) colors.primary else colors.textSecondary,
                maxLines = 1,
                softWrap = false,
            )
            if (tab.badge != null) {
                Spacer(Modifier.width(4.dp))
                Icon(tab.badge, null, tint = colors.textTertiary, modifier = Modifier.size(14.dp))
            }
        }
    }
}
