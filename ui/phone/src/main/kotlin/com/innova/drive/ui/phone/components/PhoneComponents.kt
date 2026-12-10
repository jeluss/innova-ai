package com.innova.drive.ui.phone.components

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
import com.innova.drive.core.design.components.Hairline
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SectionHeader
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
            .background(colors.background)
            .statusBarsPadding()
            .heightIn(min = 64.dp)
            .padding(start = if (onBack != null) InnovaTheme.spacing.xs else InnovaTheme.spacing.l, end = InnovaTheme.spacing.xs),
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
                style = if (onBack == null) InnovaTheme.typography.headline.copy(fontWeight = FontWeight.SemiBold) else InnovaTheme.typography.title,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = InnovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Column(modifier.fillMaxSize().background(InnovaTheme.colors.background)) {
            if (header != null) header() else PhoneTopBar(title, onBack = onBack, subtitle = subtitle, actions = actions)
            Box(Modifier.fillMaxWidth().weight(1f).imePadding(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.widthIn(max = PhoneContentMaxWidth).fillMaxSize().testTag("phone_list"),
                    contentPadding = PaddingValues(start = InnovaTheme.spacing.l, end = InnovaTheme.spacing.l, top = InnovaTheme.spacing.xs, bottom = InnovaTheme.spacing.xxl),
                    verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
                    content = content,
                )
            }
        }
    }
}

/** Bottom navigation destination. */
data class BottomItem<K>(val key: K, val label: String, val icon: ImageVector)

/**
 * Bottom navigation bar: `surface` with a hairline on top; selected item gets a `primaryMuted` pill behind
 * the icon and `primary` label. Each item is a ≥ 56 dp touch target with pressed/focused states.
 */
@Composable
fun <K> PhoneBottomBar(items: List<BottomItem<K>>, selected: K?, onSelect: (K) -> Unit, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Column(modifier.fillMaxWidth().background(colors.surface)) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp).padding(horizontal = InnovaTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val isSelected = item.key == selected
                val source = remember { MutableInteractionSource() }
                val visuals = rememberInteractionVisuals(source)
                val pillShape = RoundedCornerShape(InnovaTheme.shapes.large)
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
                        .focusRing(visuals.focused, RoundedCornerShape(InnovaTheme.shapes.medium))
                        .clickable(interactionSource = source, indication = null, role = Role.Tab) { onSelect(item.key) }
                        .semantics { this.selected = isSelected },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 60.dp, height = 32.dp)
                            .clip(pillShape)
                            .background(
                                when {
                                    isSelected -> colors.primaryMuted
                                    visuals.pressed -> colors.surfacePressed
                                    else -> Color.Transparent
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(item.icon, null, tint = if (isSelected) colors.primary else colors.textSecondary, modifier = Modifier.size(InnovaTheme.sizes.icon))
                    }
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    Text(
                        item.label,
                        style = InnovaTheme.typography.caption.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (isSelected) colors.primary else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Section label + panel holding rows. Rows are separated by hairlines by the caller via [GroupDivider]. */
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
                style = InnovaTheme.typography.label.copy(fontWeight = FontWeight.SemiBold),
                color = InnovaTheme.colors.textSecondary,
                modifier = Modifier
                    .padding(start = InnovaTheme.spacing.xs, top = InnovaTheme.spacing.m, bottom = InnovaTheme.spacing.s)
                    .semantics { heading() },
            )
        }
        Panel(Modifier.fillMaxWidth(), contentPadding = PaddingValues(InnovaTheme.spacing.xs), content = content)
        if (footer != null) {
            Text(
                footer,
                style = InnovaTheme.typography.caption,
                color = InnovaTheme.colors.textTertiary,
                modifier = Modifier.padding(start = InnovaTheme.spacing.xs, end = InnovaTheme.spacing.xs, top = InnovaTheme.spacing.s),
            )
        }
    }
}

@Composable
fun GroupDivider() = Hairline(Modifier.padding(horizontal = InnovaTheme.spacing.m))

/**
 * INNOVA text field: `surfaceElevated` fill, 1 dp `outline` border (2 dp `primary` when focused,
 * `danger` on error), radius 12, ≥ 56 dp. [masked] hides input (API keys). Label above, error/helper below.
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
    val type = InnovaTheme.typography
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val borderColor = when {
        error != null -> colors.danger
        focused -> colors.primary
        else -> colors.outlineStrong
    }
    Column(modifier.fillMaxWidth().alpha(if (enabled) 1f else DisabledAlpha)) {
        Text(label, style = type.label, color = colors.textSecondary, modifier = Modifier.padding(bottom = InnovaTheme.spacing.xs))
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
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(shape)
                        .background(colors.surfaceElevated, shape)
                        .border(if (focused || error != null) 2.dp else 1.dp, borderColor, shape)
                        .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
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
                modifier = Modifier.padding(top = InnovaTheme.spacing.xs, start = InnovaTheme.spacing.xs),
            )
        }
    }
}

/** Filled `danger` button for destructive confirmations. Same metrics/states as PrimaryButton. */
@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, loading: Boolean = false) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    Row(
        modifier
            .defaultMinSize(minHeight = InnovaTheme.sizes.minTouch)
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
        Text(text, style = InnovaTheme.typography.label, color = colors.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier
                .padding(InnovaTheme.spacing.xl)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface, shape)
                .border(1.dp, colors.outline, shape)
                .padding(InnovaTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
        ) {
            if (icon != null) {
                com.innova.drive.core.design.components.TintedIconCircle(icon, tone, size = 44.dp)
            }
            Text(title, style = InnovaTheme.typography.title, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
            if (body != null) Text(body, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary)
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
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
            .background(colors.surfaceElevated)
            .padding(horizontal = InnovaTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InnovaIconButton(PhoneIcons.Remove, decrementLabel, onDecrement, enabled = canDecrement, iconSize = InnovaTheme.sizes.iconSmall)
        Text(
            value,
            style = InnovaTheme.typography.numeric,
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
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            i < current -> colors.primary.copy(alpha = 0.55f)
                            i == current -> colors.primary
                            else -> colors.outlineStrong
                        },
                    ),
            )
        }
    }
}

/** Small tone-coloured status pill ("Hazır", "Eksik"). */
@Composable
fun StatusPill(text: String, tone: AlertTone, modifier: Modifier = Modifier) {
    val c = tone.color()
    Row(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(c.copy(alpha = 0.14f))
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xxs + 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
        Text(text, style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Medium), color = c, maxLines = 1)
    }
}

/** Numbered instruction list (AA developer settings, API setup). */
@Composable
fun NumberedSteps(steps: List<String>, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        steps.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(colors.primaryMuted),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${i + 1}", style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.primary)
                }
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Text(s, style = InnovaTheme.typography.bodySmall, color = colors.textPrimary, modifier = Modifier.weight(1f).padding(top = 2.dp))
            }
        }
    }
}

/** Inline dismissible message (result of an action). */
@Composable
fun MessageBanner(text: String, tone: AlertTone, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val c = tone.color()
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.copy(alpha = 0.12f), shape)
            .border(1.dp, c.copy(alpha = 0.4f), shape)
            .padding(start = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        Text(text, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textPrimary, modifier = Modifier.weight(1f).padding(vertical = InnovaTheme.spacing.s))
        InnovaIconButton(InnovaIcons.Close, stringResource(R.string.phone_dismiss), onDismiss, iconSize = InnovaTheme.sizes.iconSmall)
    }
}

/** Key/value line for diagnostics and summaries. */
@Composable
fun InfoLine(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Text(
            value,
            style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = valueColor ?: InnovaTheme.colors.textPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}
