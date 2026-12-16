package com.innova.drive.ui.car.ui

import com.innova.drive.core.design.components.LineEdge
import com.innova.drive.core.design.components.hairlineEdge
import com.innova.drive.core.design.components.selectionBar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.components.rememberInteractionVisuals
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

internal val LetterRows = listOf(
    "qwertyuıopğü",
    "asdfghjklşi",
    "zxcvbnmöç",
)
internal val SymbolRows = listOf(
    "1234567890",
    "-/:;()&@\"'",
    ".,?!+#",
)

/** Rows of the keyboard: three character rows and the action row. */
internal const val KeyboardRows = 4

/** Visual gap between key faces. It is drawn inside each key: the hit areas of neighbouring keys touch. */
private val KeyGap = 4.dp

/**
 * Key height for a keyboard that gets [available] height: as tall as fits, between [min] (very short frames) and
 * [max] (no giant keys on tall screens). 56 dp (car minimum) wherever 4 × 56 dp fit. Pure.
 */
internal fun carKeyboardKeyHeight(available: Dp, min: Dp = 44.dp, max: Dp = 64.dp): Dp =
    (available / KeyboardRows).coerceIn(min, max)

/**
 * Turkish Q on-screen keyboard for the car screen. Only shown while parked.
 *
 * Built for synthetic touch on the Android Auto surface: the layout depends on nothing but [keyHeight] and the
 * letters / symbols toggle (never on the text typed, focus or results), every key's hit area is its whole grid cell
 * (the gap between faces is drawn inside the key, so a tap between two faces still lands on a key, never on what lies
 * under the keyboard), and keys fire on a plain tap only (no long press, no repeat).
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
    Column(modifier.fillMaxWidth().testTag("car_keyboard")) {
        rows.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth().height(keyHeight)) {
                row.forEach { ch -> Key(ch.toString(), Modifier.weight(1f)) { onText(ch.toString()) } }
                if (index == rows.lastIndex) {
                    IconKey(InnovaIcons.Backspace, stringResource(R.string.car_kb_delete), Modifier.weight(1.6f), onBackspace)
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(keyHeight)) {
            Key(stringResource(if (symbols) R.string.car_kb_letters else R.string.car_kb_symbols), Modifier.weight(1.4f).testTag("car_kb_mode")) { symbols = !symbols }
            Key(stringResource(R.string.car_kb_space), Modifier.weight(5f).testTag("car_kb_space")) { onText(" ") }
            IconKey(InnovaIcons.Close, stringResource(R.string.car_kb_hide), Modifier.weight(1.2f), onHide)
            Key(submitLabel, Modifier.weight(2f).testTag("car_kb_submit"), primary = true, onClick = onSubmit)
        }
    }
}

/**
 * Full-screen typing layer: the field on top, the keyboard below, sized to the frame (56 dp keys wherever they fit,
 * 44 dp at the least). It takes every touch inside its bounds (nothing reaches the list or map under it) and the car's
 * back button closes it before anything else.
 */
@Composable
internal fun CarKeyboardOverlay(
    value: String,
    hint: String,
    onText: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    onHide: () -> Unit,
    submitLabel: String,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
) {
    BackHandler(onBack = onHide)
    val colors = InnovaTheme.colors
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(colors.background)
            // Swallow every pointer event that no key / field takes: taps between and around keys never fall through.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    do {
                        val e = awaitPointerEvent()
                        e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.pressed })
                }
            }
            .padding(ScreenPadding)
            .testTag("car_keyboard_overlay"),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val fieldBlock = InnovaTheme.sizes.minTouch + InnovaTheme.spacing.s
        val keyHeight = carKeyboardKeyHeight(maxHeight - fieldBlock)
        // Ultra-wide panels: a keyboard of readable width, centred (keys wider than ~90 dp only slow typing down).
        val width = if (maxWidth > MaxKeyboardWidth) MaxKeyboardWidth else maxWidth
        Column(Modifier.width(width)) {
            CarSearchField(value = value, hint = hint, onClick = {}, active = true, onClear = onClear)
            Spacer(Modifier.height(InnovaTheme.spacing.s))
            CarKeyboard(onText, onBackspace, onSubmit, onHide, submitLabel, keyHeight = keyHeight)
        }
    }
}

private val MaxKeyboardWidth = 1040.dp

@Composable
private fun KeyCell(modifier: Modifier, onClick: () -> Unit, label: String?, face: @Composable (pressed: Boolean, focused: Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    Box(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .padding(KeyGap / 2),
        contentAlignment = Alignment.Center,
    ) {
        face(visuals.pressed, visuals.focused)
    }
}

@Composable
private fun Key(label: String, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    KeyCell(modifier, onClick, label = null) { pressed, focused ->
        val base = if (primary) colors.primary else colors.surface
        Box(
            Modifier
                .fillMaxSize()
                .focusRing(focused, shape)
                .background(if (pressed) colors.surfacePressed else base, shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = InnovaTheme.typography.titleSmall,
                color = if (primary && !pressed) colors.onPrimary else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun IconKey(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    KeyCell(modifier, onClick, label = label) { pressed, focused ->
        Box(
            Modifier
                .fillMaxSize()
                .focusRing(focused, shape)
                .background(if (pressed) colors.surfacePressed else colors.surface, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = colors.textPrimary, modifier = Modifier.size(22.dp))
        }
    }
}
