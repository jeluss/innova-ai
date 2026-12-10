package com.innova.drive.ui.phone.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.innova.drive.core.design.R as DesignR
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.core.design.components.animatedStateColor
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.components.focusRing
import com.innova.drive.core.design.components.rememberInteractionVisuals
import com.innova.drive.core.design.components.serviceName
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.design.theme.InnovaTypography
import com.innova.drive.core.design.theme.innovaTypography
import com.innova.drive.core.model.AppError
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * Phone design layer (ui/phone only). The shared tokens in :core:design are tuned for the head unit; the phone
 * reads from arm's length, so it gets its own type ramp and flat, content-first components:
 *  - no stroked card around every item: groups are a section title + rows, separated by spacing and hairlines;
 *  - at most one filled "hero" surface per screen ([HeroPanel]);
 *  - two weights only (Normal 400 / SemiBold 600), body 17 sp, secondary 16 sp, titles 20–28 sp;
 *  - colours, radii (8/12/16) and spacing still come from InnovaTheme tokens.
 * Names deliberately mirror the :core:design components they replace, so screens only swap imports.
 */

// ------------------------------------------------------------------ type

private val PhoneTypography: InnovaTypography = innovaTypography().let { base ->
    val regular = FontWeight.Normal
    val strong = FontWeight.SemiBold
    base.copy(
        display = base.display.copy(fontSize = 44.sp, lineHeight = 50.sp, fontWeight = regular),
        headline = base.headline.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = strong),
        title = base.title.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = strong),
        titleSmall = base.titleSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = strong),
        body = base.body.copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = regular),
        bodySmall = base.bodySmall.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = regular),
        label = base.label.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = strong, letterSpacing = 0.sp),
        caption = base.caption.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = regular, letterSpacing = 0.sp),
        numericLarge = base.numericLarge.copy(fontSize = 44.sp, lineHeight = 50.sp, fontWeight = strong),
        numeric = base.numeric.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = strong),
        numericHero = base.numericLarge.copy(fontSize = 56.sp, lineHeight = 60.sp, fontWeight = strong),
        overline = base.label.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = strong, letterSpacing = 0.sp),
    )
}

/** Phone-only accessors: `PhoneTheme.typography.body` instead of the car-tuned `InnovaTheme.typography`. */
object PhoneTheme {
    val typography: InnovaTypography
        @Composable @ReadOnlyComposable
        get() = PhoneTypography

    /** Outer horizontal margin of every phone screen; section titles, rows and heroes align to it. */
    val gutter: Dp = 20.dp

    /** How far a flat row's pressed/focus highlight bleeds past its content into the gutter. */
    val rowBleed: Dp = 12.dp

    /** Height of buttons and the minimum height of rows on the phone. */
    val control: Dp = 52.dp
}

/** Fill for the single hero surface of a screen: lifted from the background in both palettes. */
val heroFill: Color
    @Composable @ReadOnlyComposable
    get() = if (InnovaTheme.colors.isDark) InnovaTheme.colors.surfaceElevated else InnovaTheme.colors.surface

// ------------------------------------------------------------------ interaction

/**
 * Click handling for flat rows: no visible container at rest; pressed shows `surfacePressed` and focus shows the
 * focus ring, both drawn [PhoneTheme.rowBleed] outside the content so text stays aligned with section titles.
 */
@Composable
fun Modifier.flatClickable(
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            visuals.pressed && enabled -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surfacePressed.copy(alpha = 0f)
        },
        "flatRow",
    )
    val focusColor = colors.focus
    val bleed = PhoneTheme.rowBleed
    val radius = InnovaTheme.shapes.medium
    val ring = InnovaTheme.sizes.focusRing
    return this
        .drawBehind {
            val b = bleed.toPx()
            val r = CornerRadius(radius.toPx())
            if (fill.alpha > 0f) drawRoundRect(fill, Offset(-b, 0f), Size(size.width + 2 * b, size.height), r)
            if (visuals.focused) {
                drawRoundRect(focusColor, Offset(-b, 0f), Size(size.width + 2 * b, size.height), r, style = Stroke(ring.toPx()))
            }
        }
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClickLabel = onClickLabel, onClick = onClick)
}

// ------------------------------------------------------------------ buttons

private enum class ButtonKind { PRIMARY, SECONDARY, GHOST }

/** Filled `primary` button, 52 dp, radius 12, 16 sp SemiBold label, optional icon, inline loading. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.PRIMARY, text, onClick, modifier, icon, enabled, loading)

/** Tonal button (`surfaceElevated` fill, no stroke) for secondary actions. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.SECONDARY, text, onClick, modifier, icon, enabled, loading)

/** Text-only button in `primary` for tertiary actions. */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.GHOST, text, onClick, modifier, icon, enabled, loading)

@Composable
private fun PhoneButton(
    kind: ButtonKind,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector?,
    enabled: Boolean,
    loading: Boolean,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.medium)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val clickable = enabled && !loading
    val loadingLabel = stringResource(DesignR.string.innova_loading)
    val (target, content) = when (kind) {
        ButtonKind.PRIMARY -> (if (visuals.pressed && clickable) colors.primary.copy(alpha = 0.82f) else colors.primary) to colors.onPrimary
        ButtonKind.SECONDARY -> (if (visuals.pressed && clickable) colors.surfacePressed else colors.surfaceElevated) to colors.textPrimary
        ButtonKind.GHOST -> when {
            visuals.pressed && clickable -> colors.surfacePressed
            visuals.focused -> colors.focusFill
            else -> colors.surfacePressed.copy(alpha = 0f)
        } to colors.primary
    }
    val fill by animatedStateColor(target, "phoneButton")
    Row(
        modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = PhoneTheme.control)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(shape)
            .background(fill, shape)
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, enabled = clickable, role = Role.Button, onClick = onClick)
            .semantics { if (loading) stateDescription = loadingLabel }
            .padding(horizontal = if (kind == ButtonKind.GHOST) InnovaTheme.spacing.m else InnovaTheme.spacing.l + InnovaTheme.spacing.xs),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = content, strokeWidth = 2.dp, trackColor = Color.Transparent)
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        } else if (icon != null) {
            Icon(icon, null, tint = if (kind == ButtonKind.SECONDARY) colors.primary else content, modifier = Modifier.size(InnovaTheme.sizes.icon - 2.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        }
        Text(text, style = PhoneTheme.typography.label, color = content, textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------ chips & segmented control

/** Choice chip: 40 dp pill in a 48 dp hit area; selected = `primary` fill. No stroke. */
@Composable
fun InnovaChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.large)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val fill by animatedStateColor(
        when {
            selected -> if (visuals.pressed) colors.primary.copy(alpha = 0.82f) else colors.primary
            visuals.pressed && enabled -> colors.surfacePressed
            else -> colors.surfaceElevated
        },
        "phoneChip",
    )
    val content = if (selected) colors.onPrimary else colors.textPrimary
    Box(
        modifier
            .heightIn(min = InnovaTheme.sizes.minTouch)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected; role = Role.Tab },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(fill, shape)
                .focusRing(visuals.focused, shape)
                .padding(horizontal = InnovaTheme.spacing.l, vertical = InnovaTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = content, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
            }
            Text(text, style = PhoneTheme.typography.bodySmall, color = content, maxLines = 1)
        }
    }
}

@Immutable
data class SegmentedTab<K>(val key: K, val label: String, val icon: ImageVector? = null, val badge: ImageVector? = null)

/** Segmented control: `surfaceElevated` track (no stroke), selected segment = `primary` fill. */
@Composable
fun <K> SegmentedTabs(
    tabs: List<SegmentedTab<K>>,
    selected: K,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val track = RoundedCornerShape(InnovaTheme.shapes.medium)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = PhoneTheme.control)
            .clip(track)
            .background(colors.surfaceElevated, track)
            .padding(InnovaTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val isSelected = tab.key == selected
            val source = remember { MutableInteractionSource() }
            val visuals = rememberInteractionVisuals(source)
            val shape = RoundedCornerShape(InnovaTheme.shapes.small)
            val fill by animatedStateColor(
                when {
                    isSelected -> colors.primary
                    visuals.pressed -> colors.surfacePressed
                    else -> colors.surfacePressed.copy(alpha = 0f)
                },
                "segment",
            )
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(fill, shape)
                    .focusRing(visuals.focused, shape)
                    .clickable(interactionSource = source, indication = null, role = Role.Tab) { onSelect(tab.key) }
                    .semantics { this.selected = isSelected }
                    .padding(horizontal = InnovaTheme.spacing.xs),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val content = if (isSelected) colors.onPrimary else colors.textPrimary
                if (tab.icon != null) {
                    Icon(tab.icon, null, tint = content, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
                }
                Text(tab.label, style = PhoneTheme.typography.bodySmall, color = content, maxLines = 1, textAlign = TextAlign.Center)
                if (tab.badge != null) {
                    Spacer(Modifier.width(InnovaTheme.spacing.xs))
                    Icon(tab.badge, null, tint = content, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ rows

/** Leading row glyph: a bare 24 dp outline icon in a fixed 28 dp slot (no tinted square). */
@Composable
fun RowIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = InnovaTheme.colors.textSecondary) {
    Box(modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(InnovaTheme.sizes.icon))
    }
}

/**
 * Flat list row: optional leading slot, title (17 sp, wraps — never ellipsized), optional secondary line, trailing
 * value / caption / content / chevron. Pressed and focus states bleed into the gutter (see [flatClickable]).
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingValue: String? = null,
    trailingCaption: String? = null,
    trailingCaptionColor: Color? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    selected: Boolean = false,
    playing: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val type = PhoneTheme.typography
    val highlighted = selected || playing
    val base = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 56.dp)
        .semantics { this.selected = highlighted }
    val m = if (onClick != null) base.flatClickable(enabled = enabled, onClick = onClick) else base.alpha(if (enabled) 1f else DisabledAlpha)
    Row(m.padding(vertical = InnovaTheme.spacing.s + 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(InnovaTheme.spacing.l))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = type.body.copy(fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal), color = if (highlighted) colors.primary else colors.textPrimary)
            if (subtitle != null) Text(subtitle, style = type.bodySmall, color = colors.textSecondary)
        }
        if (playing) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Icon(InnovaIcons.Equalizer, stringResource(DesignR.string.innova_now_playing), tint = colors.primary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
        }
        if (trailingValue != null || trailingCaption != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(horizontalAlignment = Alignment.End) {
                if (trailingValue != null) Text(trailingValue, style = type.numeric, color = colors.textPrimary, maxLines = 1, textAlign = TextAlign.End)
                if (trailingCaption != null) {
                    Text(trailingCaption, style = type.caption, color = trailingCaptionColor ?: colors.textSecondary, maxLines = 1, textAlign = TextAlign.End)
                }
            }
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            trailingContent()
        }
        if (showChevron) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Icon(InnovaIcons.Chevron, null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
        }
    }
}

// ------------------------------------------------------------------ surfaces

/**
 * Former bordered panel, now flat: no fill and no stroke, content aligned to the screen gutter. Clickable panels
 * get the flat pressed/focus treatment. Kept so call sites read the same; use [HeroPanel] for the one filled surface.
 */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") selected: Boolean = false,
    @Suppress("UNUSED_PARAMETER") elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(vertical = InnovaTheme.spacing.xs),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    @Suppress("UNUSED_PARAMETER") radius: Dp = InnovaTheme.shapes.medium,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = if (onClick != null) modifier.flatClickable(enabled = enabled, onClickLabel = onClickLabel, onClick = onClick) else modifier
    Column(m.padding(contentPadding), verticalArrangement = verticalArrangement, content = content)
}

/** Section label (secondary, 16 sp) with optional trailing text or content. */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(bottom = InnovaTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = PhoneTheme.typography.label,
            color = InnovaTheme.colors.textSecondary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailing != null) Text(trailing, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, maxLines = 1)
        trailingContent?.invoke()
    }
}

// ------------------------------------------------------------------ states

/** Inline 20 dp progress with a 16 sp label. */
@Composable
fun InlineLoading(modifier: Modifier = Modifier, text: String = stringResource(DesignR.string.innova_loading)) {
    Row(modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = InnovaTheme.colors.primary, strokeWidth = 2.dp, trackColor = Color.Transparent)
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        Text(text, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
    }
}

/** Centred message (empty / error / missing key): tinted glyph, 20 sp title, 16 sp body, optional action. */
@Composable
fun MessageView(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    tone: AlertTone = AlertTone.INFO,
    action: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxWidth().padding(vertical = InnovaTheme.spacing.xl), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 420.dp)) {
            Icon(icon, null, tint = tone.color(), modifier = Modifier.size(InnovaTheme.sizes.iconLarge + 8.dp))
            Spacer(Modifier.height(InnovaTheme.spacing.m))
            Text(title, style = PhoneTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, textAlign = TextAlign.Center)
            if (body != null) {
                Spacer(Modifier.height(InnovaTheme.spacing.xs))
                Text(body, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, textAlign = TextAlign.Center)
            }
            if (action != null) {
                Spacer(Modifier.height(InnovaTheme.spacing.l))
                action()
            }
        }
    }
}

@Composable
fun EmptyView(title: String, modifier: Modifier = Modifier, body: String? = null, icon: ImageVector = InnovaIcons.Info, action: (@Composable () -> Unit)? = null) =
    MessageView(icon, title, modifier, body, AlertTone.INFO, action)

/** Error in one short line plus "Tekrar dene"; missing/invalid keys get the key hint. */
@Composable
fun ErrorView(error: AppError, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    when (error) {
        is AppError.MissingApiKey, is AppError.InvalidApiKey -> {
            val service = if (error is AppError.MissingApiKey) error.service else (error as AppError.InvalidApiKey).service
            MessageView(
                icon = InnovaIcons.Key,
                title = stringResource(
                    if (error is AppError.InvalidApiKey) DesignR.string.innova_invalid_key_title else DesignR.string.innova_missing_key_title,
                    serviceName(service),
                ),
                body = stringResource(DesignR.string.innova_missing_key_hint),
                modifier = modifier,
                tone = AlertTone.WARNING,
            )
        }
        else -> MessageView(
            icon = if (error is AppError.NoNetwork) InnovaIcons.Offline else InnovaIcons.Error,
            title = appErrorMessage(error),
            modifier = modifier,
            tone = if (error is AppError.NoData) AlertTone.INFO else AlertTone.WARNING,
            action = onRetry?.let { retry -> { SecondaryButton(stringResource(DesignR.string.innova_retry), retry, icon = InnovaIcons.Refresh) } },
        )
    }
}

private val StaleTime: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** "Son güncelleme 14:26" in `warning`, 14 sp. */
@Composable
fun StaleDataCaption(
    fetchedAt: Instant,
    modifier: Modifier = Modifier,
    offline: Boolean = true,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(InnovaIcons.Offline, null, tint = InnovaTheme.colors.warning, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
        Text(
            stringResource(if (offline) DesignR.string.innova_stale_caption_offline else DesignR.string.innova_stale_caption, StaleTime.withZone(zone).format(fetchedAt)),
            style = PhoneTheme.typography.caption,
            color = InnovaTheme.colors.warning,
        )
    }
}

/** Small tinted label ("Bölge ortalaması"): 14 sp on a 12 % tint, radius 8. */
@Composable
fun InfoPill(text: String, modifier: Modifier = Modifier, color: Color = InnovaTheme.colors.textSecondary) {
    Box(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xxs),
    ) {
        Text(text, style = PhoneTheme.typography.caption, color = color, maxLines = 1)
    }
}

/** Flat alert: tinted glyph, title in the tone colour, secondary body. No container. */
@Composable
fun AlertCard(
    icon: ImageVector,
    title: String,
    tone: AlertTone,
    modifier: Modifier = Modifier,
    body: String? = null,
    label: String? = null,
    onClick: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    Panel(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            RowIcon(icon, tint = tone.color())
            Spacer(Modifier.width(InnovaTheme.spacing.l))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xxs)) {
                Text(title, style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.SemiBold), color = InnovaTheme.colors.textPrimary)
                if (label != null) InfoPill(label)
                if (body != null) Text(body, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
                content?.invoke()
            }
        }
    }
}

/** Vertical hairline for side-by-side metrics. */
@Composable
fun VerticalHairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxHeight().width(1.dp).background(InnovaTheme.colors.outline))
}

/** Icon in a soft circle (feature grid, hero header). Fill at 14 % of [tint]. */
@Composable
fun SoftIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = InnovaTheme.colors.primary, size: Dp = 48.dp, contentDescription: String? = null) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f))
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}
