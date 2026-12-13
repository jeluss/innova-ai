package com.innova.drive.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.innova.drive.core.design.theme.DarkInnovaColors
import com.innova.drive.core.design.theme.GlassStyles
import com.innova.drive.core.design.theme.accentColorFor
import com.innova.drive.core.model.AccentColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every accent's car glass theme keeps text and the accent readable on its backdrop and panels (WCAG AA). */
class GlassContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun everyAccentHasAGlassTheme() = assertEquals(AccentColor.entries.toSet(), GlassStyles.keys)

    @Test
    fun textAndAccentReadableOnEveryGlassTheme() {
        val c = DarkInnovaColors
        GlassStyles.forEach { (accent, g) ->
            // Worst cases: the lighter backdrop end, a panel over it, a list row over a panel.
            val panel = g.fill.compositeOver(g.backdropTop)
            val row = g.row.compositeOver(panel)
            listOf("backdrop" to g.backdropTop, "panel" to panel, "row" to row).forEach { (name, bg) ->
                listOf("textPrimary" to c.textPrimary, "textSecondary" to c.textSecondary, "accent" to accentColorFor(accent, dark = true)).forEach { (fg, color) ->
                    val r = contrast(color, bg)
                    assertTrue("$accent $fg on $name = $r", r >= 4.5)
                }
            }
        }
    }
}
