package com.innova.drive.core.design.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import com.innova.drive.core.design.theme.GlassTokens
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.InnovaTheme

@Immutable
data class NavRailEntry<K>(val key: K, val icon: ImageVector, val label: String)

/** How many rail entries of [itemSize] fit into [available] height (at least 1). */
fun navRailCapacity(available: Dp, itemSize: Dp, verticalPadding: Dp = 16.dp): Int =
    ((available - verticalPadding) / itemSize).toInt().coerceAtLeast(1)

/**
 * Left navigation rail (96 dp car, 72 dp compact). Outline icons in `minTouch` (76 dp car) hit boxes; gaps shrink on short
 * screens and the rail scrolls rather than clipping when even that is not enough. The rail is a focus group that
 * restores the last focused item when rotary / D-pad focus comes back to it; [selectedFocusRequester] is attached
 * to the selected item so the host can move initial focus there.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun <K> NavRail(
    entries: List<NavRailEntry<K>>,
    selected: K?,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
    selectedFocusRequester: FocusRequester? = null,
    /** Item (hit box) size; the host passes 56 dp when the sections only fit as a compact rail. */
    itemSize: Dp = InnovaTheme.sizes.minTouch,
) {
    val glass = LocalGlass.current
    BoxWithConstraints(
        if (glass) {
            // v5 car: a floating glass column with 8 dp margins, same total width as the v4 rail.
            modifier
                .width(InnovaTheme.sizes.navRailWidth)
                .fillMaxHeight()
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                .clip(GlassTokens.railShape)
                .background(GlassTokens.fill, GlassTokens.railShape)
                .border(1.dp, GlassTokens.stroke, GlassTokens.railShape)
        } else {
            modifier
                .width(InnovaTheme.sizes.navRailWidth)
                .fillMaxHeight()
                .background(InnovaTheme.colors.background)
                // v4: the rail is separated from the content by one hairline, not by a different fill.
                .hairlineEdge(LineEdge.END)
        },
    ) {
        val hit = itemSize
        val needed = hit * entries.size
        val free = maxHeight - needed - 16.dp
        val gap = (free / (entries.size + 1).coerceAtLeast(1)).coerceIn(0.dp, 12.dp)
        Column(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .focusRestorer()
                .focusGroup()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            entries.forEach { entry ->
                val isSelected = entry.key == selected
                NavRailItem(
                    icon = entry.icon,
                    label = entry.label,
                    selected = isSelected,
                    onClick = { onSelect(entry.key) },
                    size = itemSize,
                    modifier = if (isSelected && selectedFocusRequester != null) Modifier.focusRequester(selectedFocusRequester) else Modifier,
                )
            }
        }
    }
}

/**
 * One rail item, v4: an outline icon on the canvas. Selected = accent icon + a 3 dp accent bar flush with the rail's
 * leading edge (no fill, no glow); pressed = brief neutral tone; focused = focus ring + neutral tint. Colours ease
 * in 120 ms (snap with reduced motion).
 */
@Composable
fun NavRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = InnovaTheme.sizes.minTouch,
) {
    val colors = InnovaTheme.colors
    val glass = LocalGlass.current
    val shape = if (glass) GlassTokens.rowShape else RoundedCornerShape(InnovaTheme.shapes.small)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            // v5: the selected section sits in an accent-tinted tile with a soft glow behind its icon.
            glass && selected -> colors.primary.copy(alpha = 0.18f)
            else -> colors.surfacePressed.copy(alpha = 0f)
        },
        "railFill",
    )
    val glow by animatedStateColor(if (glass && selected) colors.primary.copy(alpha = 0.28f) else colors.primary.copy(alpha = 0f), "railGlow")
    val tint by animatedStateColor(if (selected) colors.primary else colors.textSecondary, "railTint")
    // The bar sits on the rail's edge, outside the (centred) item.
    val outset = ((InnovaTheme.sizes.navRailWidth - size) / 2).coerceAtLeast(0.dp)
    val itemSize = if (glass) minOf(size, InnovaTheme.sizes.navRailWidth - 12.dp) else size
    Box(
        modifier
            .size(itemSize)
            .then(if (glass) Modifier else Modifier.selectionBar(selected, LineEdge.START, width = 3.dp, length = 0.5f, outset = outset))
            .background(fill, shape)
            .then(if (glass && selected) Modifier.border(1.dp, colors.primary.copy(alpha = 0.55f), shape) else Modifier)
            .drawBehind {
                if (glow.alpha > 0f) drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), center, this.size.minDimension * 0.55f))
            }
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (size >= 70.dp) 28.dp else 24.dp))
    }
}
