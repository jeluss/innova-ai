package com.innova.drive.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * INNOVA design tokens. The ONLY place colors, radii, spacing and touch sizes are defined.
 * Every module must read these through [InnovaTheme]; hard-coded colors are not allowed.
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
)

val DarkInnovaColors = InnovaColors(
    background = Color(0xFF0B1017),
    surface = Color(0xFF141C27),
    surfaceElevated = Color(0xFF202B39),
    surfacePressed = Color(0xFF2A3748),
    outline = Color(0x1FFFFFFF),
    outlineStrong = Color(0x33FFFFFF),
    primary = Color(0xFF84ADFF),
    primaryMuted = Color(0x2984ADFF),
    onPrimary = Color(0xFF0B1017),
    textPrimary = Color(0xFFF3F5F8),
    textSecondary = Color(0xFFA3B1C3),
    textTertiary = Color(0xFF6E7C8F),
    success = Color(0xFF55CB9A),
    warning = Color(0xFFE8B464),
    danger = Color(0xFFE66B72),
    scrim = Color(0xB3000000),
    isDark = true,
)

val LightInnovaColors = InnovaColors(
    background = Color(0xFFF2F4F7),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE8ECF2),
    surfacePressed = Color(0xFFDCE2EA),
    outline = Color(0x1A0B1017),
    outlineStrong = Color(0x330B1017),
    primary = Color(0xFF2F64D6),
    primaryMuted = Color(0x1F2F64D6),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF0E141C),
    textSecondary = Color(0xFF4A586B),
    textTertiary = Color(0xFF7A8798),
    success = Color(0xFF1E9E6A),
    warning = Color(0xFFB7791F),
    danger = Color(0xFFC9424B),
    scrim = Color(0x66000000),
    isDark = false,
)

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
)

/** Touch target sizes. Car screen minimum 56dp, primary controls 64dp. */
@Immutable
data class InnovaSizes(
    val minTouch: Dp,
    val primaryControl: Dp,
    val navRailWidth: Dp,
    val iconSmall: Dp = 20.dp,
    val icon: Dp = 24.dp,
    val iconLarge: Dp = 32.dp,
)

val CarSizes = InnovaSizes(minTouch = 56.dp, primaryControl = 64.dp, navRailWidth = 72.dp)
val PhoneSizes = InnovaSizes(minTouch = 48.dp, primaryControl = 56.dp, navRailWidth = 64.dp)

/** Motion durations (ms). Reduced profile for low-power head units. */
@Immutable
data class InnovaMotion(val short: Int = 120, val medium: Int = 220, val enabled: Boolean = true)

internal val LocalInnovaColors = staticCompositionLocalOf { DarkInnovaColors }
internal val LocalInnovaShapes = staticCompositionLocalOf { InnovaShapes() }
internal val LocalInnovaSpacing = staticCompositionLocalOf { InnovaSpacing() }
internal val LocalInnovaSizes = staticCompositionLocalOf { PhoneSizes }
internal val LocalInnovaMotion = staticCompositionLocalOf { InnovaMotion() }
