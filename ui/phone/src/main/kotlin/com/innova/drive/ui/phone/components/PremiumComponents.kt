package com.innova.drive.ui.phone.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.innova.drive.core.design.components.Panel
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.TintedIconCircle
import com.innova.drive.core.design.components.ambientWash
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.components.rememberInteractionVisuals
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.ui.phone.common.ErrorAction
import com.innova.drive.ui.phone.common.errorAction
import com.innova.drive.ui.phone.common.errorBody
import com.innova.drive.ui.phone.common.errorIcon
import com.innova.drive.ui.phone.common.errorTitle
import androidx.compose.ui.res.stringResource
import com.innova.drive.ui.phone.R
import kotlinx.coroutines.delay

// ------------------------------------------------------------------ motion

/** True once the first entrance of the current screen has played; later items appear without animation. */
internal val LocalEntranceDone = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(true) }

/** Provides an entrance window for [enterMotion]: items composed in the first ~0.6 s fade/rise in, staggered. */
@Composable
fun EntranceScope(content: @Composable () -> Unit) {
    val motion = InnovaTheme.motion
    val done = remember { mutableStateOf(!motion.enabled) }
    LaunchedEffect(Unit) {
        delay(600)
        done.value = true
    }
    CompositionLocalProvider(LocalEntranceDone provides done, content = content)
}

/**
 * Subtle entrance (opacity + 12 dp rise, DESIGN.md: 120–220 ms, opacity/translate only). Disabled by
 * `reduceAnimations`, and only during the first moments of a screen so scrolling never re-animates rows.
 */
@Composable
fun Modifier.enterMotion(index: Int = 0): Modifier {
    val motion = InnovaTheme.motion
    val done = LocalEntranceDone.current
    val animate = remember { motion.enabled && !done.value }
    if (!animate) return this
    val progress = remember { Animatable(0f) }
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    LaunchedEffect(Unit) {
        delay(index.coerceIn(0, 6) * 40L)
        progress.animateTo(1f, tween(motion.medium, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * rise
    }
}

// ------------------------------------------------------------------ text hierarchy

/** Section title above a group: `titleSmall` in `textPrimary` (stronger than the old caption label), optional action. */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(start = InnovaTheme.spacing.xs, top = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics { heading() }) {
            Text(text, style = InnovaTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
            if (supporting != null) {
                Text(supporting, style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textSecondary)
            }
        }
        trailing?.invoke()
    }
}

// ------------------------------------------------------------------ hero

/**
 * Hero card: `surface` panel, radius 16, 1 dp outline, and a ≤ 12 % top-left wash of [accent] (the design's only
 * allowed gradient). Used once per screen for the most important status.
 */
@Composable
fun HeroPanel(
    modifier: Modifier = Modifier,
    accent: Color = InnovaTheme.colors.primary,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(InnovaTheme.spacing.l + InnovaTheme.spacing.xs),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
        .border(1.dp, colors.outlineStrong, shape)
        .background(colors.surface, shape)
        .ambientWash(accent, alpha = 0.12f)
    val m = if (onClick != null) base.innovaClickable(shape = shape, onClick = onClick) else base
    Column(m.padding(contentPadding), content = content)
}

/** Big status line used inside hero cards: tinted icon, eyebrow, headline, optional trailing pill. */
@Composable
fun HeroHeader(
    icon: ImageVector,
    tone: AlertTone,
    eyebrow: String,
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TintedIconCircle(icon, tone, size = 52.dp)
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column(Modifier.weight(1f)) {
            Text(eyebrow, style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Medium), color = InnovaTheme.colors.textSecondary)
            Text(title, style = InnovaTheme.typography.title.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
        }
        if (trailing != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            trailing()
        }
    }
}

// ------------------------------------------------------------------ rows

/**
 * Phone list row that never truncates meaning: title up to 2 lines, subtitle up to 4 lines (font scale 1.3 safe),
 * ≥ 56 dp, pressed/focused/disabled states from `innovaClickable`.
 */
@Composable
fun PhoneRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = InnovaTheme.colors.primary,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val base = modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clip(shape)
    val m = if (onClick != null) {
        base.innovaClickable(enabled = enabled, shape = shape, interactionSource = remember { MutableInteractionSource() }, onClick = onClick)
    } else {
        base.alpha(if (enabled) 1f else DisabledAlpha)
    }
    Row(m.padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s + 2.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            leading != null -> {
                leading()
                Spacer(Modifier.width(InnovaTheme.spacing.m))
            }
            icon != null -> {
                RowIcon(icon, tint = iconTint)
                Spacer(Modifier.width(InnovaTheme.spacing.m))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Icon(InnovaIcons.Chevron, null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * INNOVA toggle drawn from tokens (no Material switch): 52×32 track, `primary` when on, thumb slides with
 * `motion.short` (instant when animations are reduced). Purely visual; the row owns the semantics.
 */
@Composable
fun InnovaToggle(checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = InnovaTheme.colors
    val motion = InnovaTheme.motion
    val offset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (motion.enabled) tween(motion.short) else tween(0),
        label = "toggle",
    )
    Box(
        modifier
            .size(width = 52.dp, height = 32.dp)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(CircleShape)
            .background(if (checked) colors.primary else colors.surfaceElevated)
            .border(1.dp, if (checked) colors.primary else colors.outlineStrong, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = offset)
                .size(28.dp)
                .padding(2.dp)
                .clip(CircleShape)
                .background(if (checked) colors.onPrimary else colors.textSecondary),
        )
    }
}

/** Settings row with [InnovaToggle]; the whole row toggles (Role.Switch, focus ring, pressed fill). */
@Composable
fun PhoneSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .focusRing(visuals.focused, shape)
            .background(if (visuals.pressed && enabled) colors.surfacePressed else Color.Transparent, shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, interactionSource = source, indication = null, onValueChange = onCheckedChange)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            RowIcon(icon)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = InnovaTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        InnovaToggle(checked, enabled = enabled)
    }
}

// ------------------------------------------------------------------ tiles

data class QuickTileSpec(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val tone: AlertTone = AlertTone.INFO,
    val onClick: () -> Unit,
)

/** Shortcut tile: tinted icon, title, 2-line subtitle. Min 104 dp tall, grows with font scale. */
@Composable
fun QuickTile(spec: QuickTileSpec, modifier: Modifier = Modifier) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    Column(
        modifier
            .heightIn(min = 104.dp)
            .clip(shape)
            .border(1.dp, colors.outline, shape)
            .innovaClickable(shape = shape, baseColor = colors.surface, onClick = spec.onClick)
            .padding(InnovaTheme.spacing.m + 2.dp),
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs),
    ) {
        TintedIconCircle(spec.icon, spec.tone, size = 36.dp)
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        Text(spec.title, style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(spec.subtitle, style = InnovaTheme.typography.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Adaptive tile grid: 2 columns on phones, 3 from 560 dp. Rows size to their tallest tile. */
@Composable
fun QuickTileGrid(tiles: List<QuickTileSpec>, modifier: Modifier = Modifier, tileModifier: (QuickTileSpec) -> Modifier = { Modifier }) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 560.dp) 3 else 2
        val gap = InnovaTheme.spacing.m
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { QuickTile(it, tileModifier(it).weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ notices & states

/**
 * Prominent notice (disclaimers, honest limitations): tone-tinted fill, 1 dp tone border, icon, title, body.
 * Unlike AlertCard the body is never truncated (font scale 1.3 safe).
 */
@Composable
fun NoticeCard(
    title: String,
    tone: AlertTone,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: ImageVector = when (tone) {
        AlertTone.SUCCESS -> InnovaIcons.Success
        AlertTone.WARNING, AlertTone.DANGER -> InnovaIcons.Warning
        AlertTone.INFO -> InnovaIcons.Info
    },
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = tone.color()
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.copy(alpha = 0.10f), shape)
            .border(1.dp, c.copy(alpha = 0.35f), shape)
            .padding(InnovaTheme.spacing.m + 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(InnovaTheme.sizes.icon))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
            Text(title, style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
            if (body != null) Text(body, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            content?.invoke(this)
        }
    }
}

/** Loading block inside a card: inline 20 dp progress + label (never a bare full-screen spinner). */
@Composable
fun PhoneLoadingCard(text: String, modifier: Modifier = Modifier) {
    Panel(modifier.fillMaxWidth()) { InlineLoading(text = text) }
}

/**
 * Error block with a clear Turkish title/body for every [AppError] and the matching action
 * (retry, grant location, notification settings, API keys). Cards never show raw exception text.
 */
@Composable
fun PhoneErrorCard(
    error: AppError,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onGrantLocation: (() -> Unit)? = null,
    onOpenNotificationSettings: (() -> Unit)? = null,
    onOpenKeys: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    val tone = when (error) {
        AppError.NoData, is AppError.Unsupported -> AlertTone.INFO
        else -> AlertTone.WARNING
    }
    val content: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.Top) {
            TintedIconCircle(errorIcon(error), tone, size = if (compact) 36.dp else 44.dp)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Text(errorTitle(error), style = InnovaTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
                Text(errorBody(error), style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            }
        }
        val action: Pair<String, () -> Unit>? = when (errorAction(error)) {
            ErrorAction.RETRY -> onRetry?.let { stringResource(com.innova.drive.core.design.R.string.innova_retry) to it }
            ErrorAction.GRANT_LOCATION -> onGrantLocation?.let { stringResource(R.string.phone_grant_permission) to it }
                ?: onRetry?.let { stringResource(com.innova.drive.core.design.R.string.innova_retry) to it }
            ErrorAction.LOCATION_SETTINGS -> onGrantLocation?.let { stringResource(R.string.phone_v3_open_location_settings) to it }
            ErrorAction.NOTIFICATION_SETTINGS -> onOpenNotificationSettings?.let { stringResource(R.string.phone_v3_open_notification_settings) to it }
            ErrorAction.OPEN_KEYS -> onOpenKeys?.let { stringResource(R.string.phone_open_api_keys) to it }
            ErrorAction.NONE -> null
        }
        if (action != null) {
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            SecondaryButton(
                action.first,
                action.second,
                icon = if (errorAction(error) == ErrorAction.RETRY) InnovaIcons.Refresh else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (compact) Column(modifier) { content() } else Panel(modifier.fillMaxWidth(), content = content)
}

/** Calm empty state inside a card: icon, title, body, optional primary action. */
@Composable
fun PhoneEmptyCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Panel(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TintedIconCircle(icon, AlertTone.INFO, size = 52.dp)
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Text(title, style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(InnovaTheme.spacing.xs))
                Text(body, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(InnovaTheme.spacing.l))
                PrimaryButton(actionText, onAction, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ------------------------------------------------------------------ chips & metrics

/** Horizontally scrolling single-choice chip row (never wraps awkwardly at font scale 1.3). */
@Composable
fun <K> ChoiceChips(
    options: List<Pair<K, String>>,
    selected: K,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String? = null,
    tagOf: (K) -> String = { it.toString() },
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
    ) {
        options.forEach { (key, label) ->
            InnovaChip(
                label,
                selected = key == selected,
                onClick = { onSelect(key) },
                modifier = if (testTagPrefix != null) Modifier.testTag("${testTagPrefix}_${tagOf(key)}") else Modifier,
            )
        }
    }
}

/** Label over a big tabular value, e.g. in hero cards. */
@Composable
fun MetricBlock(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = InnovaTheme.colors.textPrimary) {
    Column(modifier) {
        Text(label, style = InnovaTheme.typography.caption, color = InnovaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = InnovaTheme.typography.numeric.copy(fontWeight = FontWeight.SemiBold), color = valueColor, maxLines = 1)
    }
}

/** Fixed-size pill with a semantic colour, for magnitudes and statuses. */
@Composable
fun ValueBadge(text: String, tone: AlertTone, modifier: Modifier = Modifier, size: Dp = 52.dp) {
    val c = tone.color()
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
            .background(c.copy(alpha = 0.16f))
            .border(1.dp, c.copy(alpha = 0.4f), RoundedCornerShape(InnovaTheme.shapes.medium)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = InnovaTheme.typography.numeric.copy(fontWeight = FontWeight.SemiBold), color = c, maxLines = 1)
    }
}
