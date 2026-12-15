package com.innova.drive.core.design.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * A label that never breaks a word in the middle ("Hastan/e"): the font shrinks (down to [minScale]) until every line
 * break falls between words and the text fits [maxLines]. Only if even the smallest size cannot do that is the text
 * ellipsized. Works in the layout pass (text auto-size), so it costs no extra composition in lists.
 */
@Composable
fun WordFitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
    textAlign: TextAlign? = null,
    minScale: Float = 0.72f,
) {
    val s = if (textAlign != null) style.copy(color = color, textAlign = textAlign) else style.copy(color = color)
    if (!style.fontSize.isSpecified) {
        BasicText(text, modifier, style = s, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        return
    }
    val auto = remember(style.fontSize, minScale) { WordFitAutoSize(style.fontSize, minScale) }
    BasicText(text, modifier, style = s, maxLines = maxLines, overflow = TextOverflow.Ellipsis, autoSize = auto)
}

/** True when some line ends inside a word (letter/digit on both sides of the break). */
fun TextLayoutResult.breaksWord(): Boolean {
    val t = layoutInput.text.text
    for (i in 0 until lineCount - 1) {
        val end = getLineEnd(i)
        if (end in 1 until t.length && t[end - 1].isLetterOrDigit() && t[end].isLetterOrDigit()) return true
    }
    return false
}

private class WordFitAutoSize(private val max: TextUnit, private val minScale: Float) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        val maxSp = max.value
        val minSp = maxSp * minScale
        var size = maxSp
        while (size > minSp) {
            val r = performLayout(constraints, text, size.sp)
            if (!r.breaksWord() && !r.hasVisualOverflow) return size.sp
            size -= 1f
        }
        return minSp.sp
    }

    override fun equals(other: Any?) = other is WordFitAutoSize && other.max == max && other.minScale == minScale
    override fun hashCode() = max.hashCode() * 31 + minScale.hashCode()
}

/** One line that shrinks (to [minScale]) instead of wrapping or clipping: values like "32,6", "KD 48°", "112 m". */
@Composable
fun FitLine(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, minScale: Float = 0.6f, textAlign: TextAlign? = null) {
    val s = if (textAlign != null) style.copy(color = color, textAlign = textAlign) else style.copy(color = color)
    if (!style.fontSize.isSpecified) {
        androidx.compose.foundation.text.BasicText(text, modifier, style = s, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        return
    }
    androidx.compose.foundation.text.BasicText(
        text,
        modifier,
        style = s,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
            minFontSize = style.fontSize * minScale,
            maxFontSize = style.fontSize,
            stepSize = androidx.compose.ui.unit.TextUnit(1f, androidx.compose.ui.unit.TextUnitType.Sp),
        ),
    )
}
