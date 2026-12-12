package com.innova.drive.core.design.components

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
    BoxWithConstraints(
        modifier
            .width(InnovaTheme.sizes.navRailWidth)
            .fillMaxHeight()
            .background(InnovaTheme.colors.background),
    ) {
        val hit = itemSize
        val needed = hit * entries.size
        val free = maxHeight - needed - 16.dp
        val gap = (free / (entries.size + 1).coerceAtLeast(1)).coerceIn(0.dp, 12.dp)
        Column(
            Modifier
                .fillMaxHeight()
                .width(InnovaTheme.sizes.navRailWidth)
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
 * One rail item. Selected = rounded square `primaryMuted` with a 4 dp `primary` indicator on the leading edge,
 * icon `primary`. Colours ease in 120 ms (snap with reduced motion).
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
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed -> colors.surfacePressed
            selected -> colors.primaryMuted
            visuals.focused -> colors.focusFill
            else -> colors.primaryMuted.copy(alpha = 0f)
        },
        "railFill",
    )
    val tint by animatedStateColor(if (selected) colors.primary else colors.textSecondary, "railTint")
    val indicator by animatedStateColor(if (selected) colors.primary else colors.primary.copy(alpha = 0f), "railIndicator")
    Box(
        modifier
            .size(size)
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
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .width(4.dp)
                .height(size * 0.42f)
                .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                .background(indicator),
        )
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (size >= 70.dp) 30.dp else 26.dp))
    }
}
