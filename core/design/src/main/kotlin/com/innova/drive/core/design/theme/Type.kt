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
 *
 * Car scale (`innovaTypography(car = true)`): nothing below 13 sp, body 17 sp, so captions stay legible at arm's
 * length on 120–160 dpi panels. Phone scale is unchanged.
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
    val numericHero: TextStyle = numericLarge.copy(fontSize = numericLarge.fontSize * 1.3f, lineHeight = numericLarge.lineHeight * 1.3f, fontWeight = FontWeight.SemiBold),
    /** Small section label above card content ("En uygun Benzin", "Saatlik tahmin"). */
    val overline: TextStyle = label.copy(letterSpacing = 0.6.sp, fontWeight = FontWeight.Medium),
)

private val Base = FontFamily.SansSerif

fun innovaTypography(scale: Float = 1f, car: Boolean = false): InnovaTypography {
    // Car bumps the small sizes only; titles/numerics already read well from the driver's seat.
    fun s(phone: Int, carSize: Int = phone) = ((if (car) carSize else phone) * scale).sp
    return InnovaTypography(
        display = TextStyle(fontFamily = Base, fontWeight = FontWeight.Light, fontSize = s(44, 46), lineHeight = s(50, 52), letterSpacing = (-0.5).sp),
        headline = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(26, 28), lineHeight = s(32, 34)),
        title = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(20, 21), lineHeight = s(26, 27)),
        titleSmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(17, 18), lineHeight = s(22, 23)),
        body = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = s(16, 17), lineHeight = s(22, 23)),
        bodySmall = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = s(14, 15), lineHeight = s(19, 20)),
        label = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(14, 15), lineHeight = s(18, 19), letterSpacing = 0.2.sp),
        caption = TextStyle(fontFamily = Base, fontWeight = FontWeight.Normal, fontSize = s(12, 13), lineHeight = s(16, 17), letterSpacing = 0.2.sp),
        numericLarge = TextStyle(fontFamily = Base, fontWeight = FontWeight.Light, fontSize = s(52), lineHeight = s(56), fontFeatureSettings = "tnum"),
        numeric = TextStyle(fontFamily = Base, fontWeight = FontWeight.Medium, fontSize = s(18, 19), lineHeight = s(22, 23), fontFeatureSettings = "tnum"),
    )
}

internal val LocalInnovaTypography = staticCompositionLocalOf { innovaTypography() }
