package com.innova.drive.core.design.components

import com.innova.drive.core.design.theme.GlassTokens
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
 * v4 text tabs: labels on the canvas over one 1 dp hairline baseline; the selected tab gets `textPrimary` text and a
 * 3 dp accent bar under its label (fades in 120 ms), the others `textSecondary`. No pills, no fills; pressed = brief
 * neutral tone, focused = ring. Hit areas are `minTouch` tall and at least `minTouch` wide even though the visual is
 * just text. Tabs keep their natural widths, left-aligned; when they do not all fit, the row scrolls horizontally
 * (touch drag; rotary / D-pad focus brings tabs into view). Labels are never truncated.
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
    val hPad = tabHorizontalPadding()
    val iconSize = InnovaTheme.sizes.iconSmall
    val minTouch = InnovaTheme.sizes.minTouch
    val natural: List<Dp> = remember(tabs, type.label, density, hPad, minTouch) {
        tabs.map { tab ->
            val text = with(density) { measurer.measure(tab.label, type.label).size.width.toDp() }
            val icon = if (tab.icon != null) iconSize + 8.dp else 0.dp
            val badge = if (tab.badge != null) 18.dp else 0.dp
            maxOf(minTouch, text + icon + badge + hPad * 2 + 2.dp)
        }
    }
    val glass = LocalGlass.current
    BoxWithConstraints(if (glass) modifier.fillMaxWidth() else modifier.fillMaxWidth().hairlineEdge(LineEdge.BOTTOM)) {
        val total = natural.fold(0.dp) { acc, w -> acc + w }
        val row = Modifier.fillMaxWidth().height(minTouch)
        Row(
            if (total <= maxWidth) row else row.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Start,
        ) {
            tabs.forEachIndexed { i, tab -> TextTab(tab, tab.key == selected, hPad, onClick = { onSelect(tab.key) }, modifier = Modifier.width(natural[i])) }
        }
    }
}

@Composable
private fun tabHorizontalPadding(): Dp = when {
    InnovaTheme.sizes.compact -> InnovaTheme.spacing.m
    isCarSurface() -> InnovaTheme.spacing.l
    else -> InnovaTheme.spacing.m
}

@Composable
private fun <K> TextTab(tab: SegmentedTab<K>, selected: Boolean, hPad: Dp, onClick: () -> Unit, modifier: Modifier) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surfacePressed.copy(alpha = 0f)
        },
        "tabFill",
    )
    val glass = LocalGlass.current
    val text by animatedStateColor(if (selected) colors.textPrimary else colors.textSecondary, "tabText")
    val icon by animatedStateColor(if (selected) colors.primary else colors.textSecondary, "tabIcon")
    // v5 car: the selected tab is a soft pill with a short accent underline; v4: accent bar on the hairline.
    val bar by animatedStateColor(if (selected) colors.primary else colors.primary.copy(alpha = 0f), "tabBar")
    val pill by animatedStateColor(if (glass && selected) GlassTokens.pill else GlassTokens.pill.copy(alpha = 0f), "tabPill")
    Box(
        modifier
            .height(InnovaTheme.sizes.minTouch)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            // Accent bar under the label, sitting on the row's hairline.
            .drawBehind {
                if (bar.alpha > 0f) {
                    val h = 3.dp.toPx()
                    val inset = if (glass) size.width * 0.3f else hPad.toPx()
                    drawRect(bar, topLeft = Offset(inset, size.height - h), size = Size((size.width - inset * 2).coerceAtLeast(0f), h))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(InnovaTheme.sizes.pill)
                .background(pill, if (glass) GlassTokens.rowShape else shape)
                .background(fill, if (glass) GlassTokens.rowShape else shape)
                .focusRing(visuals.focused, shape)
                .padding(horizontal = hPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (tab.icon != null) {
                Icon(tab.icon, null, tint = icon, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                tab.label,
                style = InnovaTheme.typography.label,
                color = text,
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
