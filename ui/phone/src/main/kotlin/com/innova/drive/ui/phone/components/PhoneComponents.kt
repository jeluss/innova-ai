package com.innova.drive.ui.phone.components

import com.innova.drive.core.design.components.glassStyle
import com.innova.drive.core.design.components.LocalGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.rememberInteractionVisuals
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.phone.R

/** Max content width so phone screens stay readable in landscape and on tablets. */
val PhoneContentMaxWidth: Dp = 640.dp

/** 64 dp top bar below the status bar: optional back chevron, title, trailing actions. */
@Composable
fun PhoneTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = InnovaTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .background(if (LocalGlass.current) Color.Transparent else colors.background)
            .statusBarsPadding()
            .heightIn(min = 64.dp)
            .padding(
                start = if (onBack != null) InnovaTheme.spacing.xs else PhoneTheme.gutter,
                end = InnovaTheme.spacing.xs,
                top = if (onBack == null) InnovaTheme.spacing.s else 0.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            InnovaIconButton(InnovaIcons.Back, stringResource(com.innova.drive.core.design.R.string.innova_back), onBack)
            Spacer(Modifier.width(InnovaTheme.spacing.xs))
        }
        Column(Modifier.weight(1f).semantics { heading() }) {
            // Top-level tabs get a large title; nested screens (with back) a compact one.
            Text(
                title,
                style = if (onBack == null) PhoneTheme.typography.headline else PhoneTheme.typography.title,
                color = colors.textPrimary,
                maxLines = 2,
            )
            if (subtitle != null) {
                Text(subtitle, style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        actions()
    }
}

/**
 * Standard phone screen: [PhoneTopBar] + a lazy list constrained to [PhoneContentMaxWidth] and centred.
 * Uses `imePadding` so focused text fields stay visible.
 */
@Composable
fun PhoneScreen(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    EntranceScope {
        Column(modifier.fillMaxSize().background(if (LocalGlass.current) Color.Transparent else InnovaTheme.colors.background)) {
            if (header != null) header() else PhoneTopBar(title, onBack = onBack, subtitle = subtitle, actions = actions)
            Box(Modifier.fillMaxWidth().weight(1f).imePadding(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxSize().testTag("phone_list"),
                    contentPadding = PaddingValues(start = PhoneTheme.gutter, end = PhoneTheme.gutter, top = InnovaTheme.spacing.s, bottom = InnovaTheme.spacing.xxxl),
                    verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l),
                    content = content,
                )
            }
        }
    }
}

/** Bottom navigation destination. */
data class BottomItem<K>(val key: K, val label: String, val icon: ImageVector)

/**
 * Bottom navigation: canvas colour with a hairline on top. Selected = `textPrimary` icon + label and a 2 dp accent
 * line at the item's top edge; others `textTertiary`/`textSecondary`. No pill. ≥ 56 dp targets with pressed tone and
 * focus ring.
 */
@Composable
fun <K> PhoneBottomBar(items: List<BottomItem<K>>, selected: K?, onSelect: (K) -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val glass = LocalGlass.current
    // v5 (glass): a translucent bar with a light top edge; selected = accent icon + label.
    Column(modifier.fillMaxWidth().background(if (glass) glassStyle.fillStrong else colors.background)) {
        if (glass) Box(Modifier.fillMaxWidth().height(1.dp).background(glassStyle.stroke)) else PhoneHairline()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp).padding(horizontal = InnovaTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val isSelected = item.key == selected
                val source = remember { MutableInteractionSource() }
                val visuals = rememberInteractionVisuals(source)
                val shape = RoundedCornerShape(PhoneTheme.radius)
                val accent = colors.primary
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(shape)
                        .background(if (visuals.pressed) PhoneTheme.pressed else Color.Transparent)
                        .focusRing(visuals.focused, shape)
                        .clickable(interactionSource = source, indication = null, role = Role.Tab) { onSelect(item.key) }
                        .semantics { this.selected = isSelected }
                        .drawBehind {
                            if (isSelected) {
                                val w = 24.dp.toPx()
                                drawRect(accent, Offset((size.width - w) / 2f, 0f), Size(w, 2.dp.toPx()))
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val on = if (glass) colors.primary else colors.textPrimary
                    Icon(item.icon, null, tint = if (isSelected) on else colors.textTertiary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    Text(
                        item.label,
                        style = PhoneTheme.typography.caption.copy(fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal),
                        color = if (isSelected) on else colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * A group of rows under a section title. Flat: no panel, no stroke — the title, spacing and inset hairlines
 * ([GroupDivider]) do the grouping. Rows align with the title on the screen gutter.
 */
@Composable
fun SettingsGroup(
    title: String?,
    modifier: Modifier = Modifier,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                title,
                style = PhoneTheme.typography.label,
                color = InnovaTheme.colors.textSecondary,
                modifier = Modifier
                    .padding(top = InnovaTheme.spacing.xl, bottom = InnovaTheme.spacing.xxs)
                    .semantics { heading() },
            )
        }
        // v5 (glass): the group's rows sit in one glass card.
        Column(if (LocalGlass.current) Modifier.fillMaxWidth().phoneCard().padding(horizontal = 16.dp) else Modifier.fillMaxWidth(), content = content)
        if (footer != null) {
            Text(
                footer,
                style = PhoneTheme.typography.caption,
                color = InnovaTheme.colors.textTertiary,
                modifier = Modifier.padding(top = InnovaTheme.spacing.s),
            )
        }
    }
}

/** Hairline between rows, inset to the text column of rows with a leading icon. */
@Composable
fun GroupDivider() = PhoneHairline(inset = RowTextInset)

/** Start of a row's text when it has a 28 dp leading icon + 16 dp gap. */
val RowTextInset: Dp = 44.dp

/**
 * INNOVA text field, underline style: label above, value on the canvas over a 1 dp hairline that becomes a 2 dp
 * accent line when focused (`danger` on error). ≥ 56 dp. [masked] hides input (API keys). Error/helper below.
 */
@Composable
fun InnovaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    masked: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Done,
    leadingIcon: ImageVector? = null,
    testTag: String? = null,
) {
    val colors = InnovaTheme.colors
    val type = PhoneTheme.typography
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val lineColor = when {
        error != null -> colors.danger
        focused -> colors.primary
        else -> PhoneTheme.outline
    }
    val lineWidth = if (focused || error != null) 2.dp else 1.dp
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else DisabledAlpha)) {
        Text(label, style = type.caption, color = colors.textSecondary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = type.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.primary),
            visualTransformation = if (masked) PasswordVisualTransformation('•') else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (masked) KeyboardType.Password else keyboardType,
                imeAction = imeAction,
                autoCorrectEnabled = !masked && keyboardType == KeyboardType.Text,
            ),
            interactionSource = source,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .semantics { if (error != null) error(error) },
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = PhoneTheme.control)
                        .drawBehind {
                            val h = lineWidth.toPx()
                            drawRect(lineColor, Offset(0f, size.height - h), Size(size.width, h))
                        }
                        .padding(vertical = InnovaTheme.spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingIcon != null) {
                        Icon(leadingIcon, null, tint = colors.textTertiary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
                        Spacer(Modifier.width(InnovaTheme.spacing.s))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = type.body, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                }
            },
        )
        val below = error ?: helper
        if (below != null) {
            Text(
                below,
                style = type.caption,
                color = if (error != null) colors.danger else colors.textTertiary,
                modifier = Modifier.padding(top = InnovaTheme.spacing.xs),
            )
        }
    }
}

/** Filled `danger` button for destructive confirmations. Same metrics/states as PrimaryButton. */
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, loading: Boolean = false) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(PhoneTheme.radius)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    Row(
        modifier
            .defaultMinSize(minHeight = PhoneTheme.control)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(shape)
            .background(if (visuals.pressed) colors.danger.copy(alpha = 0.82f) else colors.danger, shape)
            .then(if (visuals.focused) Modifier.border(2.dp, colors.textPrimary, shape) else Modifier)
            .clickable(interactionSource = source, indication = null, enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = InnovaTheme.spacing.l),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = colors.onPrimary, strokeWidth = 2.dp, trackColor = Color.Transparent)
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        } else if (icon != null) {
            Icon(icon, null, tint = colors.onPrimary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall + 2.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        }
        Text(text, style = PhoneTheme.typography.label, color = colors.onPrimary)
    }
}

/** INNOVA-styled modal: `surface` panel, radius 16, title + body + custom content + buttons. */
@Composable
fun InnovaDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: ImageVector? = null,
    tone: AlertTone = AlertTone.INFO,
    buttons: @Composable RowScope.() -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(PhoneTheme.radius)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier
                .padding(InnovaTheme.spacing.xl)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(heroFill, shape)
                .padding(InnovaTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
        ) {
            if (icon != null) {
                Icon(icon, null, tint = tone.color(), modifier = Modifier.size(InnovaTheme.sizes.icon))
            }
            Text(title, style = PhoneTheme.typography.title, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
            if (body != null) Text(body, style = PhoneTheme.typography.body, color = colors.textSecondary)
            content?.invoke(this)
            Row(
                Modifier.fillMaxWidth().padding(top = InnovaTheme.spacing.s),
                horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = buttons,
            )
        }
    }
}

/** Destructive confirmation: "Vazgeç" + red confirm. */
@Composable
fun ConfirmDeleteDialog(title: String, body: String, confirmText: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    InnovaDialog(
        title = title,
        body = body,
        icon = InnovaIcons.Warning,
        tone = AlertTone.DANGER,
        onDismiss = onDismiss,
        buttons = {
            SecondaryButton(stringResource(R.string.phone_cancel), onDismiss)
            DangerButton(confirmText, onConfirm, modifier = Modifier.testTag("confirm_delete"))
        },
    )
}

/** − value + stepper for numeric preferences; no keyboard needed. */
@Composable
fun Stepper(
    value: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
    decrementLabel: String,
    incrementLabel: String,
) {
    val colors = InnovaTheme.colors
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InnovaIconButton(PhoneIcons.Remove, decrementLabel, onDecrement, enabled = canDecrement, iconSize = InnovaTheme.sizes.iconSmall)
        Text(
            value,
            style = PhoneTheme.typography.numeric,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 64.dp),
        )
        InnovaIconButton(PhoneIcons.Add, incrementLabel, onIncrement, enabled = canIncrement, iconSize = InnovaTheme.sizes.iconSmall)
    }
}

/** Segmented progress for the onboarding wizard ("Adım 3 / 9"). */
@Composable
fun StepProgress(current: Int, total: Int, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val description = stringResource(R.string.phone_onboarding_step_of, current + 1, total)
    Row(
        modifier.fillMaxWidth().semantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo((current + 1).toFloat(), 0f..total.toFloat(), total)
        },
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs),
    ) {
        repeat(total) { i ->
            Box(
                Modifier
                    .weight(1f)
                    .height(2.dp)
                    .background(
                        when {
                            i < current -> colors.textPrimary
                            i == current -> colors.primary
                            else -> PhoneTheme.hairline
                        },
                    ),
            )
        }
    }
}

/**
 * Status label ("Hazır", "Verilmedi"): 6 dp tone dot + 15 sp text. Text stays neutral for good states and takes the
 * tone colour only for warnings and dangers. No pill box.
 */
@Composable
fun StatusPill(text: String, tone: AlertTone, modifier: Modifier = Modifier) {
    val c = tone.color()
    val textColor = when (tone) {
        AlertTone.WARNING, AlertTone.DANGER -> c
        else -> InnovaTheme.colors.textSecondary
    }
    Row(modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(text, style = PhoneTheme.typography.bodySmall, color = textColor, maxLines = 1)
    }
}

/** Numbered instruction list (AA developer settings, API setup): tabular accent numerals, no discs. */
@Composable
fun NumberedSteps(steps: List<String>, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
        steps.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    "%02d".format(i + 1),
                    style = PhoneTheme.typography.body.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium),
                    color = colors.textTertiary,
                    modifier = Modifier.width(32.dp),
                )
                Spacer(Modifier.width(InnovaTheme.spacing.s))
                Text(s, style = PhoneTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Inline dismissible message (result of an action): tone glyph, text, close. Flat, hairline below. */
@Composable
fun MessageBanner(text: String, tone: AlertTone, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val c = tone.color()
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (tone) {
                    AlertTone.SUCCESS -> InnovaIcons.Success
                    AlertTone.WARNING, AlertTone.DANGER -> InnovaIcons.Warning
                    AlertTone.INFO -> InnovaIcons.Info
                },
                null,
                tint = c,
                modifier = Modifier.size(InnovaTheme.sizes.iconSmall),
            )
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(text, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textPrimary, modifier = Modifier.weight(1f).padding(vertical = InnovaTheme.spacing.m))
            InnovaIconButton(InnovaIcons.Close, stringResource(R.string.phone_dismiss), onDismiss, iconSize = InnovaTheme.sizes.iconSmall, tint = InnovaTheme.colors.textSecondary)
        }
        PhoneHairline()
    }
}

/** Key/value line for diagnostics and summaries. */
@Composable
fun InfoLine(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Text(
            value,
            style = PhoneTheme.typography.body.copy(fontFeatureSettings = "tnum"),
            color = valueColor ?: InnovaTheme.colors.textPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}
