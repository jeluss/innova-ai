package com.innova.drive.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * INNOVA design tokens. The ONLY place colors, radii, spacing and touch sizes are defined.
 * Every module must read these through [InnovaTheme]; hard-coded colors are not allowed.
 *
 * Contrast (WCAG 2.1 AA, verified by `TokensContrastTest`): every text colour (`textPrimary`, `textSecondary`,
 * `textTertiary`, `primary`, `success`, `warning`, `danger`) reaches ≥ 4.5:1 on `background`, `surface` and
 * `surfaceElevated` in both palettes; the focus ring reaches ≥ 3:1 on every resting surface.
 *
 * Elevation is tonal (shadows are invisible on dark head units): background → surface → surfaceElevated →
 * surfacePressed. Surfaces are filled, never stroked: content is grouped by spacing and alignment, and a screen
 * uses at most one or two filled surfaces (e.g. the media hero). [outline] is for hairline dividers only.
 */
@Immutable
data class InnovaColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfacePressed: Color,
    val outline: Color,
    val outlineStrong: Color,
    val primary: Color,
    val primaryMuted: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val scrim: Color,
    val isDark: Boolean,
    /** Rotary / D-pad / keyboard focus ring (≥ 3:1 against every resting surface). */
    val focus: Color = primary,
    /** Fill tint of a focused control, so focus is visible even without looking at the outline. */
    val focusFill: Color = primaryMuted,
    /** 1 dp top-edge highlight of raised panels (tonal elevation). Transparent in the light palette. */
    val surfaceHighlight: Color = Color.Transparent,
    /** Regulatory sign colours (speed-limit roundel). Identical in day and night: a sign looks like a sign. */
    val signRed: Color = Color(0xFFD7262E),
    val signFace: Color = Color(0xFFFFFFFF),
    val signInk: Color = Color(0xFF111111),
)

val DarkInnovaColors = InnovaColors(
    background = Color(0xFF080C12),
    surface = Color(0xFF111821),
    surfaceElevated = Color(0xFF19222E),
    surfacePressed = Color(0xFF243041),
    outline = Color(0x1AFFFFFF),
    outlineStrong = Color(0x33FFFFFF),
    primary = Color(0xFF8AB4FF),
    primaryMuted = Color(0x2E8AB4FF),
    onPrimary = Color(0xFF08101E),
    textPrimary = Color(0xFFF2F5F9),
    textSecondary = Color(0xFFA9B6C7),
    textTertiary = Color(0xFF8794A8),
    success = Color(0xFF5BD1A0),
    warning = Color(0xFFF0BC6A),
    danger = Color(0xFFF2787F),
    scrim = Color(0xB3000000),
    isDark = true,
    focus = Color(0xFFD6E4FF),
    focusFill = Color(0x248AB4FF),
    surfaceHighlight = Color(0x14FFFFFF),
)

val LightInnovaColors = InnovaColors(
    background = Color(0xFFEEF1F5),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE6EBF2),
    surfacePressed = Color(0xFFD8DFE9),
    outline = Color(0x1F0B1017),
    outlineStrong = Color(0x3D0B1017),
    primary = Color(0xFF2A5BC8),
    primaryMuted = Color(0x1F2A5BC8),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF0D131B),
    textSecondary = Color(0xFF3F4C5E),
    textTertiary = Color(0xFF566376),
    success = Color(0xFF13744D),
    warning = Color(0xFF8A5300),
    danger = Color(0xFFB3261E),
    scrim = Color(0x66000000),
    isDark = false,
    focus = Color(0xFF1D4FB8),
    focusFill = Color(0x1A2A5BC8),
    surfaceHighlight = Color.Transparent,
)

/** Corner radii: 8 / 12 / 16 dp only. */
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
