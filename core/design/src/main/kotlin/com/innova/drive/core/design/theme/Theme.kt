package com.innova.drive.core.design.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import com.innova.drive.core.model.AccentColor
import com.innova.drive.core.model.ThemeMode

/** Which surface the UI is rendered on. Car = larger touch targets, landscape, reduced motion option. */
enum class InnovaSurface { PHONE, CAR }

@Composable
fun InnovaTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    /** User accent (Ayarlar → Vurgu rengi); amber by default. */
    accent: AccentColor = AccentColor.AMBER,
    surface: InnovaSurface = InnovaSurface.PHONE,
    /** For CAR: pass the head unit's night mode (CarContext.isDarkMode). */
    carNightMode: Boolean? = null,
    reduceMotion: Boolean = false,
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> carNightMode ?: isSystemInDarkTheme()
    }
    val colors = remember(dark, accent) { (if (dark) DarkInnovaColors else LightInnovaColors).withAccent(accent) }
    val sizes = if (surface == InnovaSurface.CAR) CarSizes else PhoneSizes
    val material = if (dark) {
        darkColorScheme(
            primary = colors.primary, onPrimary = colors.onPrimary, background = colors.background, onBackground = colors.textPrimary,
            surface = colors.surface, onSurface = colors.textPrimary, surfaceVariant = colors.surfaceElevated, onSurfaceVariant = colors.textSecondary,
            outline = colors.outlineStrong, outlineVariant = colors.outline, error = colors.danger, surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surfaceElevated, surfaceContainerHighest = colors.surfacePressed, surfaceContainerLow = colors.surface,
        )
    } else {
        lightColorScheme(
            primary = colors.primary, onPrimary = colors.onPrimary, background = colors.background, onBackground = colors.textPrimary,
            surface = colors.surface, onSurface = colors.textPrimary, surfaceVariant = colors.surfaceElevated, onSurfaceVariant = colors.textSecondary,
            outline = colors.outlineStrong, outlineVariant = colors.outline, error = colors.danger, surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surfaceElevated, surfaceContainerHighest = colors.surfacePressed, surfaceContainerLow = colors.surface,
        )
    }
    CompositionLocalProvider(
        LocalInnovaColors provides colors,
        LocalInnovaSizes provides sizes,
        LocalInnovaTypography provides innovaTypography(textScale, car = surface == InnovaSurface.CAR),
        LocalInnovaMotion provides InnovaMotion(enabled = !reduceMotion),
        LocalInnovaAccent provides accent,
    ) {
        MaterialTheme(colorScheme = material, content = content)
    }
}

/**
 * Switches the car UI below this point to the compact tier ([CompactCarSizes] + [compactCarTypography]) when
 * [compact] is true; otherwise leaves the current theme alone. Only meaningful inside a CAR [InnovaTheme].
 */
@Composable
fun InnovaCompactTier(compact: Boolean, textScale: Float = 1f, content: @Composable () -> Unit) {
    if (!compact || !LocalInnovaSizes.current.car) {
        content()
        return
    }
    val typography = remember(textScale) { compactCarTypography(textScale) }
    CompositionLocalProvider(
        LocalInnovaSizes provides CompactCarSizes,
        LocalInnovaTypography provides typography,
        content = content,
    )
}

/** The user's accent (also picks the car glass theme). */
val LocalInnovaAccent = androidx.compose.runtime.staticCompositionLocalOf { AccentColor.AMBER }

/** Replaces the colour tokens below this point (used by glass mode); everything else in the theme stays. */
@Composable
fun ProvideInnovaColors(colors: InnovaColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInnovaColors provides colors, content = content)
}

/** Accessors: `InnovaTheme.colors.primary` etc. */
object InnovaTheme {
    val colors: InnovaColors @Composable @ReadOnlyComposable get() = LocalInnovaColors.current
    val typography: InnovaTypography @Composable @ReadOnlyComposable get() = LocalInnovaTypography.current
    val shapes: InnovaShapes @Composable @ReadOnlyComposable get() = LocalInnovaShapes.current
    val spacing: InnovaSpacing @Composable @ReadOnlyComposable get() = LocalInnovaSpacing.current
    val sizes: InnovaSizes @Composable @ReadOnlyComposable get() = LocalInnovaSizes.current
    val motion: InnovaMotion @Composable @ReadOnlyComposable get() = LocalInnovaMotion.current
}
