package com.innova.drive.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.CarSizes
import com.innova.drive.core.design.theme.DarkInnovaColors
import com.innova.drive.core.design.theme.InnovaColors
import com.innova.drive.core.design.theme.InnovaShapes
import com.innova.drive.core.design.theme.LightInnovaColors
import com.innova.drive.core.design.theme.PhoneSizes
import com.innova.drive.core.design.theme.innovaTypography
import com.innova.drive.core.design.theme.AccentPalettes
import com.innova.drive.core.design.theme.withAccent
import com.innova.drive.core.model.AccentColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG 2.1 AA checks of the token palettes and the car metric rules from DESIGN.md. */
class TokensContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun InnovaColors.textColors() = mapOf(
        "textPrimary" to textPrimary, "textSecondary" to textSecondary, "textTertiary" to textTertiary,
        "primary" to primary, "success" to success, "warning" to warning, "danger" to danger,
    )

    private fun InnovaColors.restingSurfaces() = mapOf("background" to background, "surface" to surface, "surfaceElevated" to surfaceElevated)

    private fun assertPalette(name: String, c: InnovaColors) {
        c.textColors().forEach { (fg, color) ->
            c.restingSurfaces().forEach { (bg, surface) ->
                val r = contrast(color, surface)
                assertTrue("$name $fg on $bg = $r < 4.5", r >= 4.5)
            }
        }
        assertTrue("$name onPrimary on primary", contrast(c.onPrimary, c.primary) >= 4.5)
        // Selected pills: primary text on primaryMuted over surface.
        assertTrue("$name primary on primaryMuted", contrast(c.primary, c.primaryMuted.compositeOver(c.surface)) >= 4.5)
        // Focus ring is a non-text indicator: ≥ 3:1 against every resting surface.
        c.restingSurfaces().forEach { (bg, surface) ->
            assertTrue("$name focus on $bg", contrast(c.focus, surface) >= 3.0)
        }
        // Speed-limit sign numerals.
        assertTrue("$name sign ink", contrast(c.signInk, c.signFace) >= 7.0)
    }

    @Test fun darkPalette_meetsWcagAA() = assertPalette("dark", DarkInnovaColors)

    @Test fun lightPalette_meetsWcagAA() = assertPalette("light", LightInnovaColors)

    @Test
    fun everyAccent_meetsWcagAA_inBothPalettes() {
        AccentColor.entries.forEach { accent ->
            assertPalette("dark/$accent", DarkInnovaColors.withAccent(accent))
            assertPalette("light/$accent", LightInnovaColors.withAccent(accent))
        }
    }

    @Test
    fun accentChangesOnlyTheAccent() {
        val purple = DarkInnovaColors.withAccent(AccentColor.PURPLE)
        assertEquals(DarkInnovaColors.copy(primary = purple.primary, primaryMuted = purple.primaryMuted), purple)
        assertEquals(DarkInnovaColors.primaryMuted.alpha, purple.primaryMuted.alpha, 0.001f)
        assertEquals(DarkInnovaColors, DarkInnovaColors.withAccent(AccentColor.AMBER))
        assertEquals(AccentColor.entries.toSet(), AccentPalettes.keys)
    }

    @Test
    fun carMetrics_followAndroidAutoTouchGuideline() {
        assertTrue(CarSizes.minTouch >= 76.dp)
        assertTrue(CarSizes.primaryControl >= 76.dp)
        assertTrue(CarSizes.listRow >= 76.dp)
        assertTrue(PhoneSizes.minTouch >= 48.dp)
        val shapes = InnovaShapes()
        assertTrue(listOf(shapes.small, shapes.medium, shapes.large) == listOf(8.dp, 12.dp, 16.dp))
    }

    @Test
    fun carTypography_hasNoTinyText() {
        val car = innovaTypography(car = true)
        listOf(car.caption, car.label, car.bodySmall, car.body).forEach { assertTrue(it.fontSize.value >= 13f) }
        assertTrue(car.body.fontSize.value >= 17f)
        // Phone scale is unchanged by the car bump.
        assertTrue(innovaTypography().caption.fontSize.value == 12f)
    }
}
