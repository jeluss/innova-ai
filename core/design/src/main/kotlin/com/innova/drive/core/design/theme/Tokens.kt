package com.innova.drive.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.model.AccentColor

/**
 * INNOVA design tokens. The ONLY place colors, radii, spacing and touch sizes are defined.
 * Every module must read these through [InnovaTheme]; hard-coded colors are not allowed.
 *
 * v4 palette (DESIGN.md "v4 — open, engineered"): neutral graphite greys with no blue cast, white text in three
 * steps, ONE accent — signal amber by default, user-selectable via [withAccent] — used sparingly (selection bars, active icons, progress, the single call to
 * action), and red for warnings only. Amber is the colour of instrument-cluster illumination, stays legible in
 * sunlight on a dark panel and never collides with the blue of Google Maps running next to us in Android Auto.
 *
 * Contrast (WCAG 2.1 AA, verified by `TokensContrastTest`): every text colour (`textPrimary`, `textSecondary`,
 * `textTertiary`, `primary`, `success`, `warning`, `danger`) reaches ≥ 4.5:1 on `background`, `surface` and
 * `surfaceElevated` in both palettes; the focus ring reaches ≥ 3:1 on every resting surface.
 *
 * Surfaces are flat. Content sits on `background` and is grouped by spacing, alignment and 1 dp [outline]
 * hairlines; at most one elevated surface per screen (`surface` + hairline, never a gradient). `surfacePressed`
 * is the brief neutral tone of a pressed control.
 */
@Immutable
data class InnovaColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfacePressed: Color,
    /** 1 dp hairlines (dividers, baselines, outlined controls). */
    val outline: Color,
    val outlineStrong: Color,
    /** The accent (signal amber). Use as light, not as fill: indicator bars, active icons, progress lines. */
    val primary: Color,
    val primaryMuted: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val success: Color,
    /** Warnings (red family); the only status colour besides [danger]. */
    val warning: Color,
    val danger: Color,
    val scrim: Color,
    val isDark: Boolean,
    /** Rotary / D-pad / keyboard focus ring (≥ 3:1 against every resting surface). Neutral, not the accent. */
    val focus: Color = primary,
    /** Neutral tint of a focused control, so focus is visible even without looking at the outline. */
    val focusFill: Color = primaryMuted,
    /** Unused since v4 (no highlight lines); kept for source compatibility. */
    val surfaceHighlight: Color = Color.Transparent,
    /** Regulatory sign colours (speed-limit roundel). Identical in day and night: a sign looks like a sign. */
    val signRed: Color = Color(0xFFD7262E),
    val signFace: Color = Color(0xFFFFFFFF),
    val signInk: Color = Color(0xFF111111),
)

val DarkInnovaColors = InnovaColors(
    background = Color(0xFF0B0B0C),
    surface = Color(0xFF151516),
    surfaceElevated = Color(0xFF1D1D1F),
    surfacePressed = Color(0xFF2A2A2D),
    outline = Color(0x1CFFFFFF),
    outlineStrong = Color(0x38FFFFFF),
    primary = Color(0xFFFF9E2C),
    primaryMuted = Color(0x24FF9E2C),
    onPrimary = Color(0xFF0B0B0C),
    textPrimary = Color(0xFFF2F2F2),
    textSecondary = Color(0xFFA3A3A3),
    textTertiary = Color(0xFF888888),
    success = Color(0xFF4CC38A),
    warning = Color(0xFFFF6B5E),
    danger = Color(0xFFFF4A4A),
    scrim = Color(0xB3000000),
    isDark = true,
    focus = Color(0xFFFFFFFF),
    focusFill = Color(0x14FFFFFF),
    surfaceHighlight = Color.Transparent,
)

val LightInnovaColors = InnovaColors(
    background = Color(0xFFF2F2F1),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE9E9E8),
    surfacePressed = Color(0xFFDCDCDB),
    outline = Color(0x1F000000),
    outlineStrong = Color(0x3D000000),
    primary = Color(0xFF9A5200),
    primaryMuted = Color(0x1F9A5200),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF111111),
    textSecondary = Color(0xFF474747),
    textTertiary = Color(0xFF5E5E5E),
    success = Color(0xFF11704A),
    warning = Color(0xFFB03A2E),
    danger = Color(0xFFB3261E),
    scrim = Color(0x66000000),
    isDark = false,
    focus = Color(0xFF111111),
    focusFill = Color(0x12000000),
    surfaceHighlight = Color.Transparent,
)

/**
 * User-selectable accent ([AccentColor], Ayarlar → Görünüm → Vurgu rengi). Amber is the default; each alternative
 * replaces only `primary` / `primaryMuted` / `onPrimary`, so greys, status colours (warning/danger stay red) and the
 * neutral focus ring are identical across accents. Every value passes the same WCAG AA checks as amber
 * (`TokensContrastTest`): ≥ 4.5:1 on every resting surface, `onPrimary` on `primary`, and `primary` on `primaryMuted`.
 * Light-palette accents are deepened (e.g. yellow → dark ochre) to stay readable on the light background.
 */
@Immutable
data class AccentTokens(val dark: Color, val light: Color)

val AccentPalettes: Map<AccentColor, AccentTokens> = mapOf(
    AccentColor.AMBER to AccentTokens(dark = Color(0xFFFF9E2C), light = Color(0xFF9A5200)),
    AccentColor.PURPLE to AccentTokens(dark = Color(0xFFB794FF), light = Color(0xFF6A3FC0)),
    AccentColor.BLUE to AccentTokens(dark = Color(0xFF5AAEFF), light = Color(0xFF0B5CB0)),
    AccentColor.RED to AccentTokens(dark = Color(0xFFFF6B7D), light = Color(0xFFB4243A)),
    AccentColor.YELLOW to AccentTokens(dark = Color(0xFFFFD23F), light = Color(0xFF735A00)),
    AccentColor.GREEN to AccentTokens(dark = Color(0xFF4FD27F), light = Color(0xFF1B7339)),
)

/** The accent colour for [accent] in the dark or light palette (also used to draw the swatches in the picker). */
fun accentColorFor(accent: AccentColor, dark: Boolean): Color =
    AccentPalettes.getValue(accent).let { if (dark) it.dark else it.light }

/** This palette with [accent] as its accent. `primaryMuted` keeps the palette's tint alpha (14 % dark / 12 % light). */
fun InnovaColors.withAccent(accent: AccentColor): InnovaColors {
    if (accent == AccentColor.AMBER) return this
    val c = accentColorFor(accent, isDark)
    return copy(primary = c, primaryMuted = c.copy(alpha = primaryMuted.alpha))
}

/**
 * Corner radii: 8 / 12 / 16 dp only. v4 uses [small] (8 dp) for controls, rows, artwork and the one elevated
 * surface, and square edges for lines and bars; [medium] / [large] remain for source compatibility.
 */
@Immutable
data class InnovaShapes(
    val small: Dp = 8.dp,
    val medium: Dp = 12.dp,
    val large: Dp = 16.dp,
)

@Immutable
data class InnovaSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val s: Dp = 8.dp,
    val m: Dp = 12.dp,
    val l: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 48.dp,
)

/**
 * Touch target and control sizes. Car: 76 dp minimum (Android Auto design guideline), phone 48 dp; the compact car
 * tier ([CompactCarSizes], short car canvases < 400 dp tall) uses 56 dp.
 * Visual shapes may be smaller than the hit box (e.g. a 48 dp chip pill inside a 76 dp tall target).
 */
@Immutable
data class InnovaSizes(
    val minTouch: Dp,
    val primaryControl: Dp,
    val navRailWidth: Dp,
    val iconSmall: Dp = 20.dp,
    val icon: Dp = 24.dp,
    val iconLarge: Dp = 32.dp,
    /** Minimum list row height. */
    val listRow: Dp = minTouch + 8.dp,
    /** Width of the rotary/D-pad focus ring. */
    val focusRing: Dp = 3.dp,
    /** Top status bar height. */
    val statusBar: Dp = 48.dp,
    /** Visual height of chips and segmented pills (hit box stays [minTouch]). */
    val pill: Dp = 40.dp,
    /** Car metrics (head unit), as opposed to the phone. */
    val car: Boolean = false,
    /** Compact car tier: short canvases (≈ 520×300 … 900×400 dp) get 56 dp targets and a smaller type scale. */
    val compact: Boolean = false,
    /** Launcher tile: icon well and minimum tile height (icon over a one-word label). */
    val launcherIcon: Dp = 48.dp,
    val launcherTile: Dp = 96.dp,
)

val CarSizes = InnovaSizes(
    minTouch = 76.dp,
    primaryControl = 88.dp,
    navRailWidth = 96.dp,
    iconSmall = 24.dp,
    icon = 28.dp,
    iconLarge = 36.dp,
    listRow = 84.dp,
    focusRing = 3.dp,
    statusBar = 60.dp,
    pill = 56.dp,
    car = true,
    launcherIcon = 56.dp,
    launcherTile = 104.dp,
)

/**
 * Compact car tier: Android Auto surfaces that end up short after the host's own chrome (CN7 8" at 240 dpi ≈
 * 533×320 dp, minus the Coolwalk dock). 56 dp targets (the Car App Library minimum), 48 dp status bar, 72 dp rail.
 */
val CompactCarSizes = InnovaSizes(
    minTouch = 56.dp,
    primaryControl = 64.dp,
    navRailWidth = 72.dp,
    iconSmall = 20.dp,
    icon = 24.dp,
    iconLarge = 28.dp,
    listRow = 64.dp,
    focusRing = 3.dp,
    statusBar = 48.dp,
    pill = 44.dp,
    car = true,
    compact = true,
    launcherIcon = 36.dp,
    launcherTile = 68.dp,
)
val PhoneSizes = InnovaSizes(minTouch = 48.dp, primaryControl = 56.dp, navRailWidth = 64.dp, listRow = 56.dp, focusRing = 2.dp, pill = 40.dp)

/**
 * Motion durations (ms). 120–220 ms, standard easing, opacity/translate/colour only.
 * [enabled] is false for `AppSettings.reduceAnimations` / low-power head units → every transition snaps.
 */
@Immutable
data class InnovaMotion(val short: Int = 120, val medium: Int = 220, val enabled: Boolean = true)

internal val LocalInnovaColors = staticCompositionLocalOf { DarkInnovaColors }
internal val LocalInnovaShapes = staticCompositionLocalOf { InnovaShapes() }
internal val LocalInnovaSpacing = staticCompositionLocalOf { InnovaSpacing() }
internal val LocalInnovaSizes = staticCompositionLocalOf { PhoneSizes }
internal val LocalInnovaMotion = staticCompositionLocalOf { InnovaMotion() }
