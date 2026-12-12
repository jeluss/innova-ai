package com.innova.drive.ui.phone.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.innova.drive.core.design.theme.InnovaTheme

/*
 * Numbers are the hero (v4): big Light tabular figures with tight tracking, the unit smaller and dimmer, and a small
 * sentence-case caption. Figures step down to fit their column instead of clipping or wrapping (font scale 1.3).
 */

/**
 * A big figure such as "43,48 ₺" or "3°": [value] in [style] (default `numericLarge`, Light, tnum), optional [unit]
 * at 45 % size in `textSecondary`. Steps down (to 60 % at most) when it would not fit the available width.
 */
@Composable
fun HeroFigure(
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    style: TextStyle = PhoneTheme.typography.numericLarge,
    color: Color = InnovaTheme.colors.textPrimary,
) {
    val unitColor = InnovaTheme.colors.textSecondary
    val text = buildAnnotatedString {
        append(value)
        if (!unit.isNullOrBlank()) {
            withStyle(SpanStyle(fontSize = 0.45.em, color = unitColor, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)) {
                append("\u2009")
                append(unit)
            }
        }
    }
    BasicText(
        text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.6f, maxFontSize = style.fontSize, stepSize = 1.sp),
    )
}
