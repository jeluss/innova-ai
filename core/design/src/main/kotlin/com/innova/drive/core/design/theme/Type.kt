package com.innova.drive.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography scale tuned for an 8" head unit viewed from ~70 cm.
 * Numbers (temperature, price, time) use tabular figures via [numeric].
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
)

private val Base = FontFamily.SansSerif

fun innovaTypography(scale: Float = 1f): InnovaTypography = InnovaTypography(
    display = TextStyle(fontFamily = Base, fontWeight = FontWeight.Light, fontSize = (44 * scale).sp, lineHeight = (50 * scale).sp, letterSpacing = (-0.5).sp),
    headline = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = (26 * scale).sp, lineHeight = (32 * scale).sp),
    title = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = (20 * scale).sp, lineHeight = (26 * scale).sp),
    titleSmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = (17 * scale).sp, lineHeight = (22 * scale).sp),
    body = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = (16 * scale).sp, lineHeight = (22 * scale).sp),
    bodySmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = (14 * scale).sp, lineHeight = (19 * scale).sp),
    label = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = (14 * scale).sp, lineHeight = (18 * scale).sp, letterSpacing = 0.2.sp),
    caption = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = (12 * scale).sp, lineHeight = (16 * scale).sp, letterSpacing = 0.2.sp),
    numericLarge = TextStyle(fontFamily = Base, fontWeight = FontWeight.Light, fontSize = (52 * scale).sp, lineHeight = (56 * scale).sp, fontFeatureSettings = "tnum"),
    numeric = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = (18 * scale).sp, lineHeight = (22 * scale).sp, fontFeatureSettings = "tnum"),
)

internal val LocalInnovaTypography = staticCompositionLocalOf { innovaTypography() }
