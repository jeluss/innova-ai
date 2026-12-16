package com.innova.drive.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.innova.drive.core.design.components.SceneKind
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
    /**
     * Canvas behind video (letter-/pillar-box bars, full-screen TV / YouTube). Pure black in day and night: a lit
     * frame around a picture reads as a grey border, never as part of the picture.
     */
    val videoCanvas: Color = Color(0xFF000000),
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
 * v5 "cam kokpit" glass surfaces (car, dark theme): translucent graphite over the weather scene with a light 1 dp
 * edge. Fills are dark enough that `textPrimary` / `textSecondary` keep ≥ 4.5:1 over the brightest scene
 * (`GlassContrastTest`).
 */
object GlassTokens {
    val pressed = Color(0x33FFFFFF)
    val shape = RoundedCornerShape(20.dp)
    /** List rows / dock pills: 16 dp corners, 6 dp apart (no hairlines). */
    val rowShape = RoundedCornerShape(16.dp)
    val railShape = RoundedCornerShape(24.dp)
}

/**
 * Colours of the v5 car glass theme for one accent (Ayarlar → Vurgu rengi): the backdrop, the glass panels and their
 * light edge all take the accent's hue, so each accent is a whole theme (Mavi = night blue, Mor = deep violet,
 * Kırmızı = bordeaux, Sarı = dark amber, Yeşil = emerald, Turuncu = dark copper). Backdrops are very dark, so text
 * contrast is the same as on the v4 background (`GlassContrastTest`).
 */
@Immutable
data class GlassStyle(
    /** Panel fill (≈ 72 % opaque). */
    val fill: Color,
    val fillStrong: Color,
    /** Edge light colour; strokes, hairlines, rows and pills are this at low alpha. */
    val edge: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
) {
    val stroke: Color get() = edge.copy(alpha = 0.20f)
    val hairline: Color get() = edge.copy(alpha = 0.12f)
    val row: Color get() = edge.copy(alpha = 0.08f)
    val pill: Color get() = edge.copy(alpha = 0.12f)
    /** Soft light from the top left of the backdrop. */
    val backdropLight: Color get() = edge.copy(alpha = 0.10f)
    /** Fallback artwork base (opaque). */
    val artworkBase: Color get() = fill.copy(alpha = 1f)
}

val GlassStyles: Map<AccentColor, GlassStyle> = mapOf(
    AccentColor.BLUE to GlassStyle(Color(0xB80B1424), Color(0xCC0F1A2E), Color(0xFF9DB8E8), Color(0xFF0C172B), Color(0xFF03060C)),
    AccentColor.PURPLE to GlassStyle(Color(0xB8130E24), Color(0xCC1A1330), Color(0xFFB9A8EC), Color(0xFF1A1232), Color(0xFF06040E)),
    AccentColor.RED to GlassStyle(Color(0xB81E0B12), Color(0xCC28101A), Color(0xFFECA8B4), Color(0xFF2A0F19), Color(0xFF0C0306)),
    AccentColor.YELLOW to GlassStyle(Color(0xB81B160A), Color(0xCC241D0D), Color(0xFFE8D9A6), Color(0xFF241D0B), Color(0xFF0A0803)),
    AccentColor.GREEN to GlassStyle(Color(0xB80A1C14), Color(0xCC0F261B), Color(0xFFA6E8C6), Color(0xFF0B2419), Color(0xFF030A07)),
    AccentColor.AMBER to GlassStyle(Color(0xB81D1208), Color(0xCC27190B), Color(0xFFE8C6A6), Color(0xFF27170A), Color(0xFF0B0603)),
)

fun glassStyleFor(accent: AccentColor): GlassStyle = GlassStyles.getValue(accent)

/** Sky colours of one [SceneKind]. */
@Immutable
data class ScenePalette(
    val top: Color,
    val middle: Color,
    val bottom: Color,
    val cloud: Color = Color.Transparent,
    val cloudCount: Int = 0,
    /** Fraction of the height the clouds are spread over (from the top). */
    val cloudBand: Float = 0.35f,
    val sun: Boolean = false,
    val moon: Boolean = false,
    /** Strength of stars / snowflakes. */
    val dotAlpha: Float = 1f,
)

/**
 * Weather scenes behind the car UI. Deliberately deep, desaturated skies: they set the mood without competing with
 * the content, and white text stays legible on them even before the glass panels and the scrim.
 */
object SceneTokens {
    val scrim = Color(0xB3000000)
    val sideScrim = Color(0x66000000)
    val sunCore = Color(0xFFFFF1C9)
    val sunGlow = Color(0x80FFB547)
    val moon = Color(0xFFEDE8DA)
    val rain = Color(0x66CFE3FF)
    val sunsetCore = Color(0xFFFFC07A)
    val sunsetGlow = Color(0x80E8702A)

    // Weather glyph illustration (home header): sun, cloud with a soft underside, drops, flakes, moon.
    val glyphSun = Color(0xFFFFC23D)
    val glyphSunGlow = Color(0x66FFB020)
    val glyphCloud = Color(0xFFF4F7FB)
    val glyphCloudShade = Color(0xFFB9C4D3)
    val glyphRain = Color(0xFF7FB8FF)
    val glyphBolt = Color(0xFFFFD34D)

    fun palette(kind: SceneKind): ScenePalette = when (kind) {
        SceneKind.NEUTRAL -> ScenePalette(Color(0xFF1E232B), Color(0xFF14171C), Color(0xFF0B0B0C))
        SceneKind.SUNSET -> ScenePalette(Color(0xFF141B33), Color(0xFF4A2F45), Color(0xFFB8592A), Color(0x80322436), 7, 0.45f)
        SceneKind.CLEAR_DAY -> ScenePalette(Color(0xFF1B4E86), Color(0xFF2B6299), Color(0xFF1A2230), Color(0x40FFFFFF), 3, 0.3f, sun = true)
        SceneKind.PARTLY_CLOUDY_DAY -> ScenePalette(Color(0xFF24507E), Color(0xFF2E4D6E), Color(0xFF161B23), Color(0x66DCE6F2), 6, 0.35f, sun = true)
        SceneKind.CLOUDY -> ScenePalette(Color(0xFF3A4555), Color(0xFF29303B), Color(0xFF14171C), Color(0x6BD2DCEB), 9, 0.4f)
        SceneKind.FOG -> ScenePalette(Color(0xFF4A515B), Color(0xFF353A42), Color(0xFF181A1E), Color(0x33E6E9EE))
        SceneKind.RAIN -> ScenePalette(Color(0xFF26303D), Color(0xFF1B222B), Color(0xFF0F1318), Color(0x807A8799), 9, 0.35f)
        SceneKind.SNOW -> ScenePalette(Color(0xFF4F5D70), Color(0xFF36404E), Color(0xFF1C2129), Color(0x66E6ECF5), 7, 0.35f, dotAlpha = 0.85f)
        SceneKind.STORM -> ScenePalette(Color(0xFF1E2230), Color(0xFF151824), Color(0xFF0A0B10), Color(0x80525A70), 10, 0.4f)
        SceneKind.CLEAR_NIGHT -> ScenePalette(Color(0xFF070B1D), Color(0xFF111938), Color(0xFF0C0E18), moon = true, dotAlpha = 0.9f)
        SceneKind.CLOUDY_NIGHT -> ScenePalette(Color(0xFF0D1224), Color(0xFF151B30), Color(0xFF0B0C12), Color(0x4D5A6584), 6, 0.35f, moon = true, dotAlpha = 0.5f)
    }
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
