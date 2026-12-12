package com.innova.drive.ui.phone.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.ui.layout.layout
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
 * Phone design layer v4 (ui/phone only): open, restrained, product-like.
 *  - content sits on the canvas; grouping by spacing, alignment and 1 dp hairlines, never filled boxes;
 *  - at most one surface per screen (now playing), flat, radius 8, no stroke, no gradient;
 *  - one accent (`primary`) used rarely: selection indicators, one primary action, links;
 *  - typography carries hierarchy: 4 size steps (28 / 20 / 17 / 13–15 sp), big tabular numerals in Light with
 *    tight tracking, sentence-case section labels;
 *  - icons are bare outline glyphs, never in a tile or circle;
 *  - colours, radii (8 dp) and spacing come from InnovaTheme tokens; hairline / pressed tones are derived from
 *    `textPrimary` alpha so they stay neutral in both palettes.
 * Names mirror the :core:design components they replace, so screens only swap imports.
 */

// ------------------------------------------------------------------ type

private val Tabular = "tnum"

private val PhoneTypography: InnovaTypography = innovaTypography().let { base ->
    val regular = FontWeight.Normal
    val medium = FontWeight.Medium
    val light = FontWeight.Light
    base.copy(
        display = base.display.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = light, letterSpacing = (-1).sp, fontFeatureSettings = Tabular),
        headline = base.headline.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = medium, letterSpacing = (-0.4).sp),
        title = base.title.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = medium, letterSpacing = (-0.1).sp),
        titleSmall = base.titleSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = medium, letterSpacing = (-0.1).sp),
        body = base.body.copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = regular, letterSpacing = 0.sp),
        bodySmall = base.bodySmall.copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = regular, letterSpacing = 0.sp),
        label = base.label.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = medium, letterSpacing = 0.sp),
        caption = base.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = regular, letterSpacing = 0.1.sp),
        numericLarge = base.numericLarge.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = light, letterSpacing = (-1).sp, fontFeatureSettings = Tabular),
        numeric = base.numeric.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = medium, letterSpacing = (-0.2).sp, fontFeatureSettings = Tabular),
        numericHero = base.numericLarge.copy(fontSize = 52.sp, lineHeight = 56.sp, fontWeight = light, letterSpacing = (-1.6).sp, fontFeatureSettings = Tabular),
        overline = base.label.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = medium, letterSpacing = 0.2.sp),
    )
}

/** Phone-only accessors: `PhoneTheme.typography.body` instead of the car-tuned `InnovaTheme.typography`. */
object PhoneTheme {
    val typography: InnovaTypography
        @Composable @ReadOnlyComposable
        get() = PhoneTypography

    /** Outer horizontal margin of every phone screen; section labels, rows and numbers align to it. */
    val gutter: Dp = 20.dp

    /** How far a flat row's pressed/focus highlight bleeds past its content into the gutter. */
    val rowBleed: Dp = 12.dp

    /** Height of buttons and the minimum height of rows on the phone. */
    val control: Dp = 52.dp

    /** 1 dp separator colour: neutral `textPrimary` at 10 %. */
    val hairline: Color
        @Composable @ReadOnlyComposable
        get() = InnovaTheme.colors.textPrimary.copy(alpha = if (InnovaTheme.colors.isDark) 0.10f else 0.12f)

    /** Outline of secondary buttons and toggles: `textPrimary` at 22 %. */
    val outline: Color
        @Composable @ReadOnlyComposable
        get() = InnovaTheme.colors.textPrimary.copy(alpha = 0.22f)

    /** Pressed tone of flat controls: a subtle neutral shift, no colour. */
    val pressed: Color
        @Composable @ReadOnlyComposable
        get() = InnovaTheme.colors.textPrimary.copy(alpha = if (InnovaTheme.colors.isDark) 0.07f else 0.06f)

    /** The phone's only corner radius for controls and the one surface (8 dp token). */
    val radius: Dp
        @Composable @ReadOnlyComposable
        get() = InnovaTheme.shapes.small
}

/** Fill of the screen's single surface (now playing): `surface` in both palettes, flat. */
val heroFill: Color
    @Composable @ReadOnlyComposable
    get() = InnovaTheme.colors.surface

/** 1 dp neutral separator. */
@Composable
fun PhoneHairline(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(modifier.padding(start = inset).fillMaxWidth().height(1.dp).background(PhoneTheme.hairline))
}

/**
 * Lets content extend [horizontal] past both sides of its slot (into the screen gutter) while the slot keeps its
 * size, so a row of text tabs can start its first label exactly on the text edge.
 */
fun Modifier.bleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    val px = horizontal.roundToPx()
    val wide = if (constraints.hasBoundedWidth) {
        constraints.copy(minWidth = constraints.minWidth + 2 * px, maxWidth = constraints.maxWidth + 2 * px)
    } else {
        constraints
    }
    val placeable = measurable.measure(wide)
    val width = if (constraints.hasBoundedWidth) (placeable.width - 2 * px).coerceAtLeast(0) else placeable.width
    layout(width, placeable.height) { placeable.place(if (constraints.hasBoundedWidth) -px else 0, 0) }
}

// ------------------------------------------------------------------ interaction

/**
 * Click handling for flat rows: no visible container at rest; pressed shows a subtle neutral tone and focus the
 * focus ring, both drawn [PhoneTheme.rowBleed] outside the content so text stays aligned with section labels.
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
    val pressedTone = PhoneTheme.pressed
    val fill by animatedStateColor(
        when {
            visuals.pressed && enabled -> pressedTone
            visuals.focused -> colors.focusFill
            else -> pressedTone.copy(alpha = 0f)
        },
        "flatRow",
    )
    val focusColor = colors.focus
    val bleed = PhoneTheme.rowBleed
    val radius = PhoneTheme.radius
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

private enum class ButtonKind { PRIMARY, SECONDARY, GHOST, QUIET }

/** Filled accent button, 52 dp, radius 8, 15 sp Medium label. One per screen at most. Inline loading. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.PRIMARY, text, onClick, modifier, icon, enabled, loading)

/** Outline button: 1 dp neutral outline, transparent, `textPrimary` label. For secondary actions. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.SECONDARY, text, onClick, modifier, icon, enabled, loading)

/** Text button in the accent for tertiary actions and links. */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.GHOST, text, onClick, modifier, icon, enabled, loading)

/** Neutral text button (`textPrimary` label, `textSecondary` icon): secondary actions that should not use the accent. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
) = PhoneButton(ButtonKind.QUIET, text, onClick, modifier, icon, enabled, loading)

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
    val shape = RoundedCornerShape(PhoneTheme.radius)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val clickable = enabled && !loading
    val loadingLabel = stringResource(DesignR.string.innova_loading)
    val pressedTone = PhoneTheme.pressed
    val (target, content) = when (kind) {
        ButtonKind.PRIMARY -> (if (visuals.pressed && clickable) colors.primary.copy(alpha = 0.82f) else colors.primary) to colors.onPrimary
        ButtonKind.SECONDARY, ButtonKind.GHOST, ButtonKind.QUIET -> when {
            visuals.pressed && clickable -> pressedTone
            visuals.focused -> colors.focusFill
            else -> pressedTone.copy(alpha = 0f)
        } to (if (kind == ButtonKind.GHOST) colors.primary else colors.textPrimary)
    }
    val fill by animatedStateColor(target, "phoneButton")
    val outline = PhoneTheme.outline
    val textOnly = kind == ButtonKind.GHOST || kind == ButtonKind.QUIET
    Row(
        modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = if (textOnly) InnovaTheme.sizes.minTouch else PhoneTheme.control)
            .alpha(if (enabled) 1f else DisabledAlpha)
            .clip(shape)
            .background(fill, shape)
            .then(if (kind == ButtonKind.SECONDARY) Modifier.border(1.dp, outline, shape) else Modifier)
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, enabled = clickable, role = Role.Button, onClick = onClick)
            .semantics { if (loading) stateDescription = loadingLabel }
            .padding(horizontal = if (textOnly) InnovaTheme.spacing.s else InnovaTheme.spacing.l + InnovaTheme.spacing.xs),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = content, strokeWidth = 2.dp, trackColor = Color.Transparent)
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        } else if (icon != null) {
            Icon(icon, null, tint = if (kind == ButtonKind.QUIET) colors.textSecondary else content, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
        }
        Text(text, style = PhoneTheme.typography.label, color = content, textAlign = TextAlign.Center)
    }
}

/**
 * Row of text actions ([GhostButton] / [QuietButton]) whose first label lines up with the text above it (the
 * buttons' own 8 dp inset is pulled back). Wraps to a second line instead of squeezing at large font scales.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextActions(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.offset(x = -InnovaTheme.spacing.s),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
    ) { content() }
}

// ------------------------------------------------------------------ chips & tabs

/**
 * Toggle chip: 36 dp, radius 8, 1 dp neutral outline, no fill; selected = accent outline + accent text (and the
 * optional icon). 48 dp hit area.
 */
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
    val shape = RoundedCornerShape(PhoneTheme.radius)
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val pressedTone = PhoneTheme.pressed
    val fill by animatedStateColor(if (visuals.pressed && enabled) pressedTone else pressedTone.copy(alpha = 0f), "phoneChip")
    val stroke by animatedStateColor(if (selected) colors.primary else PhoneTheme.hairline.copy(alpha = 0.18f), "phoneChipStroke")
    val content = if (selected) colors.primary else colors.textSecondary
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
                .heightIn(min = 36.dp)
                .clip(shape)
                .background(fill, shape)
                .border(1.dp, stroke, shape)
                .focusRing(visuals.focused, shape)
                .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = content, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
            }
            Text(text, style = PhoneTheme.typography.bodySmall.copy(fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal), color = content, maxLines = 1)
        }
    }
}

@Immutable
data class SegmentedTab<K>(val key: K, val label: String, val icon: ImageVector? = null, val badge: ImageVector? = null)

/**
 * Text tabs: labels at natural width, left-aligned with the content; the selected tab gets `textPrimary`
 * Medium text and a 2 dp accent underline. Scrolls instead of wrapping when the labels do not fit (font scale 1.3).
 * No track, no filled pill. 48 dp tall; pressed = subtle tone, focused = focus ring.
 */
@Composable
fun <K> SegmentedTabs(
    tabs: List<SegmentedTab<K>>,
    selected: K,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    // No baseline rule: in settings a group divider follows; the accent underline alone marks the choice.
    // The first label lines up with the text above (the tab's own 12 dp inset is pulled back).
    Row(
        modifier
            .fillMaxWidth()
            .bleed(InnovaTheme.spacing.m)
            .horizontalScroll(rememberScrollState())
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            TextTab(
                label = tab.label,
                selected = tab.key == selected,
                onClick = { onSelect(tab.key) },
                icon = tab.icon,
                badge = tab.badge,
            )
        }
    }
}

/** One text tab: label (+ optional icon / trailing badge) with a 2 dp accent underline when selected. */
@Composable
fun TextTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    badge: ImageVector? = null,
    indicator: Color = InnovaTheme.colors.primary,
) {
    val colors = InnovaTheme.colors
    val source = remember { MutableInteractionSource() }
    val visuals = rememberInteractionVisuals(source)
    val shape = RoundedCornerShape(topStart = PhoneTheme.radius, topEnd = PhoneTheme.radius)
    val pressedTone = PhoneTheme.pressed
    val fill by animatedStateColor(if (visuals.pressed) pressedTone else pressedTone.copy(alpha = 0f), "textTab")
    val line by animatedStateColor(if (selected) indicator else indicator.copy(alpha = 0f), "textTabLine")
    val content = if (selected) colors.textPrimary else colors.textSecondary
    val labelInset = InnovaTheme.spacing.m
    Row(
        modifier
            .fillMaxHeight()
            .heightIn(min = InnovaTheme.sizes.minTouch)
            .clip(shape)
            .background(fill, shape)
            .focusRing(visuals.focused, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .drawBehind {
                // Underline spans the label only (inside the tab's 12 dp side padding).
                val h = 2.dp.toPx()
                val inset = labelInset.toPx()
                if (line.alpha > 0f) drawRect(line, Offset(inset, size.height - h), Size(size.width - 2 * inset, h))
            }
            .padding(horizontal = InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) colors.primary else content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
        }
        Text(
            label,
            style = PhoneTheme.typography.bodySmall.copy(fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal),
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        if (badge != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.xs))
            Icon(badge, null, tint = colors.textTertiary, modifier = Modifier.size(14.dp))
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
            Text(title, style = type.body.copy(fontWeight = if (highlighted) FontWeight.Medium else FontWeight.Normal), color = if (highlighted) colors.primary else colors.textPrimary)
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

/** Section label: 15 sp Medium, `textSecondary`, sentence case, with optional trailing text or content. */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp).padding(bottom = InnovaTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = PhoneTheme.typography.label,
            color = InnovaTheme.colors.textSecondary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailing != null) Text(trailing, style = PhoneTheme.typography.caption, color = InnovaTheme.colors.textTertiary, maxLines = 1)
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
            Icon(icon, null, tint = if (tone == AlertTone.INFO) InnovaTheme.colors.textSecondary else tone.color(), modifier = Modifier.size(InnovaTheme.sizes.iconLarge))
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

/** Small qualifier ("İstasyon fiyatı", "İlksel"): 13 sp caption in [color], no container. */
@Composable
fun InfoPill(text: String, modifier: Modifier = Modifier, color: Color = InnovaTheme.colors.textTertiary) {
    Text(text, style = PhoneTheme.typography.caption.copy(fontWeight = FontWeight.Medium), color = color, maxLines = 1, modifier = modifier)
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
                Text(title, style = PhoneTheme.typography.body.copy(fontWeight = FontWeight.Medium), color = InnovaTheme.colors.textPrimary)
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
    Box(modifier.fillMaxHeight().width(1.dp).background(PhoneTheme.hairline))
}

/**
 * Bare outline glyph in [tint] (v4: icons never sit in a tile or circle). [size] is the slot the old soft circle
 * used; the glyph is half of it, at least 24 dp.
 */
@Composable
fun SoftIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = InnovaTheme.colors.textSecondary, size: Dp = 48.dp, contentDescription: String? = null) {
    val glyph = maxOf(size * 0.5f, InnovaTheme.sizes.icon)
    Box(
        modifier
            .size(glyph)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(glyph))
    }
}
