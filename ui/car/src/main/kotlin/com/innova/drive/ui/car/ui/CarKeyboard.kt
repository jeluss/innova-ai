package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.LineEdge
import com.innova.drive.core.design.components.hairlineEdge
import com.innova.drive.core.design.components.selectionBar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.R

/**
 * Read-only search field. Typing happens on [CarKeyboard] because an IME cannot be relied on inside the
 * Android Auto `VirtualDisplay`. When [enabled] is false (not parked) it shows [disabledHint] instead.
 */
@Composable
internal fun CarSearchField(
    value: String,
    hint: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    disabledHint: String? = null,
    onClear: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    Row(
        modifier
            .fillMaxWidth()
            .height(InnovaTheme.sizes.minTouch)
            // v4: an underlined field, not a box; the line turns accent while typing.
            .hairlineEdge(LineEdge.BOTTOM, color = colors.outlineStrong)
            .selectionBar(active, LineEdge.BOTTOM, width = 2.dp, length = 1f)
            .innovaClickable(enabled = enabled, shape = shape, onClick = onClick)
            .padding(start = InnovaTheme.spacing.l, end = InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (enabled) InnovaIcons.Search else InnovaIcons.Lock, null, tint = if (active) colors.primary else colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        val shown = when {
            !enabled && disabledHint != null -> disabledHint
            value.isEmpty() -> hint
            else -> value
        }
        Text(
            shown,
            style = InnovaTheme.typography.body,
            color = if (value.isEmpty() || !enabled) colors.textTertiary else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onClear != null && value.isNotEmpty() && enabled) {
            InnovaIconButton(InnovaIcons.Close, stringResource(R.string.car_kb_delete), onClick = onClear, size = 48.dp, iconSize = 20.dp)
        }
    }
}

private val LetterRows = listOf(
    "qwertyuıopğü",
    "asdfghjklşi",
    "zxcvbnmöç",
)
private val SymbolRows = listOf(
    "1234567890",
    "-/:;()&@\"'",
    ".,?!+#",
)

/**
 * Turkish Q on-screen keyboard for the car screen (keys ≥ 56 dp tall). Only shown while parked.
 */
@Composable
internal fun CarKeyboard(
    onText: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    onHide: () -> Unit,
    submitLabel: String,
    modifier: Modifier = Modifier,
    keyHeight: Dp = InnovaTheme.sizes.minTouch,
) {
    var symbols by remember { mutableStateOf(false) }
    val rows = if (symbols) SymbolRows else LetterRows
    val gap = 4.dp
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth().height(keyHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { ch -> Key(ch.toString(), Modifier.weight(1f)) { onText(ch.toString()) } }
                if (index == rows.lastIndex) {
                    IconKey(InnovaIcons.Backspace, stringResource(R.string.car_kb_delete), Modifier.weight(1.6f), onBackspace)
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(keyHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Key(stringResource(if (symbols) R.string.car_kb_letters else R.string.car_kb_symbols), Modifier.weight(1.4f)) { symbols = !symbols }
            Key(stringResource(R.string.car_kb_space), Modifier.weight(5f)) { onText(" ") }
            IconKey(InnovaIcons.Close, stringResource(R.string.car_kb_hide), Modifier.weight(1.2f), onHide)
            Key(submitLabel, Modifier.weight(2f), primary = true, onClick = onSubmit)
        }
    }
}

@Composable
private fun Key(label: String, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    Box(
        modifier
            .fillMaxWidth()
            .height(InnovaTheme.sizes.minTouch)
            .innovaClickable(shape = shape, baseColor = if (primary) colors.primary else colors.surface, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = InnovaTheme.typography.titleSmall,
            color = if (primary) colors.onPrimary else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun IconKey(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    Box(
        modifier
            .fillMaxWidth()
            .height(InnovaTheme.sizes.minTouch)
            .innovaClickable(shape = shape, baseColor = InnovaTheme.colors.surface, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = InnovaTheme.colors.textPrimary, modifier = Modifier.size(22.dp))
    }
}
