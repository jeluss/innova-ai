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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.DisabledAlpha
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

/** Section title (20 sp SemiBold, `textPrimary`) with an optional secondary line and trailing action. */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics { heading() }) {
            Text(text, style = PhoneTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary)
            if (supporting != null) {
                Text(supporting, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            }
        }
        trailing?.invoke()
    }
}

// ------------------------------------------------------------------ hero

/**
 * The one filled surface a screen may use for its most important status: [heroFill], radius 16, no stroke,
 * 20 dp padding. [accent] is kept for call-site compatibility; the surface itself stays neutral.
 */
@Composable
fun HeroPanel(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") accent: Color = InnovaTheme.colors.primary,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(PhoneTheme.gutter),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    val base = modifier.fillMaxWidth().clip(shape)
    val m = if (onClick != null) base.innovaClickable(shape = shape, baseColor = heroFill, onClick = onClick) else base.background(heroFill, shape)
    Column(m.padding(contentPadding), content = content)
}

/** Status line: soft tinted icon, secondary eyebrow, 22 sp title, optional trailing status. */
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
        SoftIcon(icon, tint = tone.color(), size = 48.dp)
        Spacer(Modifier.width(InnovaTheme.spacing.l))
        Column(Modifier.weight(1f)) {
            Text(eyebrow, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            Text(title, style = PhoneTheme.typography.title, color = InnovaTheme.colors.textPrimary)
        }
        if (trailing != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            trailing()
        }
    }
}

// ------------------------------------------------------------------ rows

/**
 * Flat phone row: leading icon (bare, 24 dp), 17 sp title that wraps instead of truncating, optional 16 sp secondary
 * line, trailing content and/or chevron. ≥ 56 dp; pressed/focus states bleed into the gutter ([flatClickable]).
 */
@Composable
fun PhoneRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = InnovaTheme.colors.textSecondary,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val base = modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
    val m = if (onClick != null) base.flatClickable(enabled = enabled, onClick = onClick) else base
    Row(
        m.alpha(if (enabled) 1f else DisabledAlpha).padding(vertical = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            leading != null -> {
                leading()
                Spacer(Modifier.width(InnovaTheme.spacing.l))
            }
            icon != null -> {
                RowIcon(icon, tint = iconTint)
                Spacer(Modifier.width(InnovaTheme.spacing.l))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = PhoneTheme.typography.body, color = colors.textPrimary)
            if (subtitle != null) {
                Text(subtitle, style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.m))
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
            .background(if (checked) colors.primary else colors.surfacePressed),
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
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .flatToggleable(checked, enabled, onCheckedChange)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .padding(vertical = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            RowIcon(icon)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = PhoneTheme.typography.body, color = colors.textPrimary)
            if (subtitle != null) Text(subtitle, style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        InnovaToggle(checked, enabled = enabled)
    }
}

@Composable
private fun Modifier.flatToggleable(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit): Modifier {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val bleed = PhoneTheme.rowBleed
    val radius = InnovaTheme.shapes.medium
    val ring = InnovaTheme.sizes.focusRing
    val fill = when {
        visuals.pressed && enabled -> colors.surfacePressed
        visuals.focused -> colors.focusFill
        else -> Color.Transparent
    }
    val focus = colors.focus
    return this
        .drawBehind {
            val b = bleed.toPx()
            val r = CornerRadius(radius.toPx())
            if (fill.alpha > 0f) drawRoundRect(fill, Offset(-b, 0f), Size(size.width + 2 * b, size.height), r)
            if (visuals.focused) drawRoundRect(focus, Offset(-b, 0f), Size(size.width + 2 * b, size.height), r, style = Stroke(ring.toPx()))
        }
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, interactionSource = source, indication = null, onValueChange = onCheckedChange)
}

// ------------------------------------------------------------------ feature grid

data class QuickTileSpec(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val tone: AlertTone = AlertTone.INFO,
    /** Shows a small lock and disables the tile (video while the connected car is moving). */
    val locked: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Feature launcher: a soft 56 dp icon over a one-word label, no tile boxes. 4 columns when every label fits on one
 * line at the current font scale; otherwise 2 columns of icon + label rows, so labels are never truncated. Pass a
 * multiple of 4 tiles so every row is full.
 */
@Composable
fun QuickTileGrid(tiles: List<QuickTileSpec>, modifier: Modifier = Modifier, tileModifier: (QuickTileSpec) -> Modifier = { Modifier }) {
    val measurer = rememberTextMeasurer()
    val style = PhoneTheme.typography.bodySmall
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = InnovaTheme.spacing.xs
        val perRow = 4
        val cell = (maxWidth - gap * (perRow - 1)) / perRow
        val widest = tiles.maxOfOrNull { measurer.measure(it.title, style).size.width } ?: 0
        val fits = with(density) { widest.toDp() } <= cell - InnovaTheme.spacing.s
        if (fits) {
            Column(verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                tiles.chunked(perRow).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { FeatureCell(it, tileModifier(it).weight(1f)) }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else {
            Column {
                tiles.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xl)) {
                        row.forEach { FeatureRowCell(it, tileModifier(it).weight(1f)) }
                        repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureCell(spec: QuickTileSpec, modifier: Modifier) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    Column(
        modifier
            .clip(shape)
            .innovaClickable(enabled = !spec.locked, shape = shape, baseColor = Color.Transparent, onClick = spec.onClick)
            .padding(vertical = InnovaTheme.spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FeatureIcon(spec, 56.dp)
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        Text(spec.title, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textPrimary, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FeatureRowCell(spec: QuickTileSpec, modifier: Modifier) {
    Row(
        modifier
            .defaultMinSize(minHeight = 64.dp)
            .flatClickable(enabled = !spec.locked, onClick = spec.onClick)
            .padding(vertical = InnovaTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FeatureIcon(spec, 48.dp)
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Text(spec.title, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun FeatureIcon(spec: QuickTileSpec, size: Dp) {
    val tint = if (spec.locked) InnovaTheme.colors.textSecondary else spec.tone.color()
    Box {
        SoftIcon(spec.icon, tint = tint, size = size)
        if (spec.locked) {
            val lockLabel = stringResource(R.string.phone_video_locked)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(InnovaTheme.colors.background)
                    .semantics { contentDescription = lockLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(InnovaIcons.Lock, null, tint = InnovaTheme.colors.warning, modifier = Modifier.size(14.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ notices & states

/**
 * Notice for an honest limitation or a required step: tone glyph, 17 sp SemiBold title, body. Flat — the tone
 * colour of the glyph carries the emphasis, not a box.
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
    Row(modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.xs), verticalAlignment = Alignment.Top) {
        RowIcon(icon, tint = c)
        Spacer(Modifier.width(InnovaTheme.spacing.l))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
            Text(title, style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
            if (body != null) Text(body, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            content?.invoke(this)
        }
    }
}

/** Loading line (inline 20 dp progress + label); never a bare full-screen spinner. */
@Composable
fun PhoneLoadingCard(text: String, modifier: Modifier = Modifier) {
    InlineLoading(modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.s), text = text)
}

/**
 * Error block with a clear Turkish title/body for every [AppError] and the matching action
 * (retry, grant location, notification settings, API keys). Never shows raw exception text.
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
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            if (!compact) {
                RowIcon(errorIcon(error), tint = tone.color())
                Spacer(Modifier.width(InnovaTheme.spacing.l))
            }
            Column(Modifier.weight(1f)) {
                Text(errorTitle(error), style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
                Text(errorBody(error), style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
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
                modifier = if (compact) Modifier else Modifier.padding(start = RowTextInset),
            )
        }
    }
}

/** Calm empty state: soft glyph, title, body, optional primary action. Flat and centred. */
@Composable
fun PhoneEmptyCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.l), horizontalAlignment = Alignment.CenterHorizontally) {
        SoftIcon(icon, size = 56.dp)
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Text(title, style = PhoneTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(InnovaTheme.spacing.xs))
            Text(body, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, textAlign = TextAlign.Center)
        }
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(InnovaTheme.spacing.l))
            PrimaryButton(actionText, onAction, modifier = Modifier.fillMaxWidth())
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

/** Secondary label over a 20 sp value. */
@Composable
fun MetricBlock(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = InnovaTheme.colors.textPrimary) {
    Column(modifier) {
        Text(label, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
        Text(value, style = PhoneTheme.typography.numeric, color = valueColor)
    }
}

/** Tone-tinted badge for magnitudes and statuses: 14 % fill, radius 12, 20 sp SemiBold. No stroke. */
@Composable
fun ValueBadge(text: String, tone: AlertTone, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val c = tone.color()
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
            .background(c.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = PhoneTheme.typography.numeric, color = c, maxLines = 1)
    }
}
