package com.innova.drive.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography scale. Numbers (temperature, price, time) use tabular figures via [numeric].
 *
 * Car scale (`innovaTypography(car = true)`), read from ~70 cm on an 8" panel: primary text ≥ 24 sp (`titleSmall`,
 * `title`, `headline`), secondary ≥ 18 sp (`body`, `bodySmall`), nothing below 16 sp (`caption`), big numerals for
 * temperature / price / speed. v4: text uses two weights (Normal, Medium); large numerals are Light with tight tracking
 * and tabular figures, so a number reads as an instrument, not a headline. Phone scale is unchanged otherwise.
 */
@Immutable
data class InnovaTypography(
    val display: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val titleSmall: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val numericLarge: TextStyle,
    val numeric: TextStyle,
    /** Glanceable hero number (speed-limit roundel, big temperature on wide screens). */
    val numericHero: TextStyle = numericLarge.copy(fontSize = numericLarge.fontSize * 1.3f, lineHeight = numericLarge.lineHeight * 1.3f, fontWeight = FontWeight.Light, letterSpacing = (-1.5).sp),
    /** Small sentence-case label above content ("En uygun Benzin", "Saatlik"); never decorative uppercase. */
    val overline: TextStyle = label.copy(letterSpacing = 0.2.sp, fontWeight = FontWeight.Normal),
)

private val Base = FontFamily.SansSerif

fun innovaTypography(scale: Float = 1f, car: Boolean = false): InnovaTypography = if (car) carTypography(scale) else phoneTypography(scale)

/**
 * Compact car scale for short canvases (< 400 dp tall, e.g. 533×320 dp at 240 dpi, where 1 dp is 1.5 px): one step
 * down from [carTypography], still nothing below 16 sp, primary text ≥ 20 sp.
 */
fun compactCarTypography(scale: Float = 1f): InnovaTypography {
    fun s(v: Int) = (v * scale).sp
    val normal = FontWeight.Normal
    val medium = FontWeight.Medium
    val light = FontWeight.Light
    val numericLarge = TextStyle(fontFamily = Base, fontWeight = light, fontSize = s(44), lineHeight = s(50), letterSpacing = (-1).sp, fontFeatureSettings = "tnum")
    return InnovaTypography(
        display = TextStyle(fontFamily = Base, fontWeight = light, fontSize = s(44), lineHeight = s(50), letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
        headline = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(26), lineHeight = s(32)),
        title = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(22), lineHeight = s(28)),
        titleSmall = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(20), lineHeight = s(26)),
        body = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(18), lineHeight = s(24)),
        bodySmall = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(16), lineHeight = s(22)),
        label = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(17), lineHeight = s(22)),
        caption = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(16), lineHeight = s(20)),
        numericLarge = numericLarge,
        numeric = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(20), lineHeight = s(26), fontFeatureSettings = "tnum"),
        numericHero = numericLarge.copy(fontSize = s(60), lineHeight = s(64), letterSpacing = (-1.5).sp),
        overline = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(16), lineHeight = s(22), letterSpacing = 0.2.sp),
    )
}

private fun phoneTypography(scale: Float): InnovaTypography {
    fun s(v: Int) = (v * scale).sp
    return InnovaTypography(
        display = TextStyle(fontFamily = Base, fontWeight = FontWeight.Light, fontSize = s(44), lineHeight = s(50), letterSpacing = (-0.5).sp),
        headline = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(26), lineHeight = s(32)),
        title = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(20), lineHeight = s(26)),
        titleSmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(17), lineHeight = s(22)),
        body = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = s(16), lineHeight = s(22)),
        bodySmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = s(14), lineHeight = s(19)),
        label = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(14), lineHeight = s(18), letterSpacing = 0.2.sp),
        caption = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = s(12), lineHeight = s(16), letterSpacing = 0.2.sp),
        numericLarge = TextStyle(fontFamily = Base, fontWeight = FontWeight.Light, fontSize = s(52), lineHeight = s(56), letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
        numeric = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(18), lineHeight = s(22), fontFeatureSettings = "tnum"),
    )
}

private fun carTypography(scale: Float): InnovaTypography {
    fun s(v: Int) = (v * scale).sp
    val normal = FontWeight.Normal
    val medium = FontWeight.Medium
    val light = FontWeight.Light
    val numericLarge = TextStyle(fontFamily = Base, fontWeight = light, fontSize = s(56), lineHeight = s(62), letterSpacing = (-1.5).sp, fontFeatureSettings = "tnum")
    val label = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(20), lineHeight = s(26))
    return InnovaTypography(
        display = TextStyle(fontFamily = Base, fontWeight = light, fontSize = s(56), lineHeight = s(62), letterSpacing = (-1.5).sp, fontFeatureSettings = "tnum"),
        headline = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(32), lineHeight = s(40)),
        title = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(26), lineHeight = s(32)),
        titleSmall = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(24), lineHeight = s(30)),
        body = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(20), lineHeight = s(26)),
        bodySmall = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(18), lineHeight = s(24)),
        label = label,
        caption = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(16), lineHeight = s(20)),
        numericLarge = numericLarge,
        numeric = TextStyle(fontFamily = Base, fontWeight = medium, fontSize = s(24), lineHeight = s(30), fontFeatureSettings = "tnum"),
        numericHero = numericLarge.copy(fontSize = s(80), lineHeight = s(84), letterSpacing = (-2).sp),
        overline = TextStyle(fontFamily = Base, fontWeight = normal, fontSize = s(18), lineHeight = s(24), letterSpacing = 0.2.sp),
    )
}

internal val LocalInnovaTypography = staticCompositionLocalOf { innovaTypography() }
