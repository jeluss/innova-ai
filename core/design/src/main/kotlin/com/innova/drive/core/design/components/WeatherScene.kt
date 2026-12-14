package com.innova.drive.core.design.components

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import com.innova.drive.core.design.theme.LocalInnovaAccent
import com.innova.drive.core.design.theme.glassStyleFor
import com.innova.drive.core.design.theme.GlassStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.GlassTokens
import com.innova.drive.core.design.theme.InnovaColors
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.design.theme.SceneTokens
import com.innova.drive.core.design.theme.ProvideInnovaColors
import com.innova.drive.core.model.WeatherCondition

/** What the car backdrop shows (v5 "cam kokpit"): the sky of the current weather, day or night. */
enum class SceneKind { NEUTRAL, SUNSET, CLEAR_DAY, PARTLY_CLOUDY_DAY, CLOUDY, FOG, RAIN, SNOW, STORM, CLEAR_NIGHT, CLOUDY_NIGHT }

/** Backdrop scene for the current weather; [NEUTRAL] while nothing is known. Pure, unit tested. */
fun sceneFor(condition: WeatherCondition?, isDay: Boolean, goldenHour: Boolean = false): SceneKind = when (condition) {
    null, WeatherCondition.UNKNOWN -> SceneKind.NEUTRAL
    WeatherCondition.CLEAR -> if (goldenHour) SceneKind.SUNSET else if (isDay) SceneKind.CLEAR_DAY else SceneKind.CLEAR_NIGHT
    WeatherCondition.PARTLY_CLOUDY -> if (goldenHour) SceneKind.SUNSET else if (isDay) SceneKind.PARTLY_CLOUDY_DAY else SceneKind.CLOUDY_NIGHT
    WeatherCondition.CLOUDY -> if (isDay) SceneKind.CLOUDY else SceneKind.CLOUDY_NIGHT
    WeatherCondition.FOG -> SceneKind.FOG
    WeatherCondition.DRIZZLE, WeatherCondition.RAIN, WeatherCondition.HEAVY_RAIN, WeatherCondition.FREEZING_RAIN -> SceneKind.RAIN
    WeatherCondition.SNOW, WeatherCondition.HEAVY_SNOW -> SceneKind.SNOW
    WeatherCondition.THUNDERSTORM -> SceneKind.STORM
}

/** Golden hour: from 60 min before sunset to 20 min after it, and from 20 min before sunrise to 60 min after. Pure. */
fun isGoldenHour(now: java.time.LocalTime, sunrise: java.time.LocalTime?, sunset: java.time.LocalTime?): Boolean {
    fun near(t: java.time.LocalTime?, before: Long, after: Long): Boolean {
        if (t == null) return false
        val d = java.time.Duration.between(t, now).toMinutes()
        return d in -before..after
    }
    return near(sunset, 60, 20) || near(sunrise, 20, 60)
}

/**
 * Home header sky (v5.3): the current weather's [WeatherScene] with mountain ridges, over the upper [fraction] of the
 * screen, fading into the theme [CarBackdrop] below it.
 */
@Composable
fun HomeSkyBackdrop(kind: SceneKind, modifier: Modifier = Modifier, fraction: Float = 0.62f) {
    Box(modifier) {
        CarBackdrop(Modifier.matchParentSize())
        // The scene (with its mountains at the bottom) occupies the top [fraction] and fades out over its last part.
        WeatherScene(
            kind,
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(fraction)
                .androidxFade(1f),
            landscape = true,
        )
    }
}

/** Draws the content only in the top [fraction], fading out over its last third. */
private fun Modifier.androidxFade(fraction: Float): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Black, fraction * 0.78f to Color.Black, fraction to Color.Transparent),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }

/**
 * Glass mode: content sits on a [WeatherScene] and raised surfaces are translucent "glass" panels. Provided by the car
 * frame; false everywhere else (phone, light theme, setting off) so v4 screens look exactly as before.
 */
val LocalGlass = staticCompositionLocalOf { false }

/** Glass theme colours of the current accent (backdrop, panels, edge light). */
val glassStyle: GlassStyle
    @Composable @androidx.compose.runtime.ReadOnlyComposable
    get() = glassStyleFor(LocalInnovaAccent.current)

/**
 * Turns on glass mode below this point when [enabled]: `surface` / `surfaceElevated` / `surfacePressed` / outlines
 * become translucent so existing panels (mini player, pills, cards) read as glass over the scene. Text colours and
 * the accent are unchanged.
 */
@Composable
fun InnovaGlass(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        CompositionLocalProvider(LocalGlass provides false, content = content)
        return
    }
    val base = InnovaTheme.colors
    val style = glassStyle
    val glass = remember(base, style) { base.asGlass(style) }
    ProvideInnovaColors(glass) { CompositionLocalProvider(LocalGlass provides true, content = content) }
}

private fun InnovaColors.asGlass(glassStyle: GlassStyle): InnovaColors = copy(
    surface = glassStyle.fill,
    surfaceElevated = glassStyle.fillStrong,
    surfacePressed = GlassTokens.pressed,
    outline = glassStyle.hairline,
    outlineStrong = glassStyle.stroke,
)

/**
 * A glass panel (v5): translucent graphite fill, 1 dp light edge, 20 dp corners. No-op outside glass mode, so
 * screens can use it unconditionally and keep their v4 look on the phone / light theme.
 */
@Composable
fun Modifier.glassPanel(shape: Shape = GlassTokens.shape): Modifier =
    if (LocalGlass.current) this.clip(shape).background(glassStyle.fill, shape).border(1.dp, glassStyle.stroke, shape) else this

/**
 * The car backdrop: sky gradient of [kind] with sun glow, soft clouds, rain, snow, fog bands or moon and stars, and a
 * scrim that darkens the lower half for legibility. Static (drawn once per size and kind, no animation), so it costs
 * nothing while driving. Positions are deterministic.
 */
@Composable
fun WeatherScene(kind: SceneKind, modifier: Modifier = Modifier, landscape: Boolean = false) {
    val p = SceneTokens.palette(kind)
    val ridgeNear = glassStyle.backdropBottom
    val ridgeFar = glassStyle.backdropTop
    Box(
        modifier
            .testTag("weather_scene_${kind.name.lowercase()}")
            .drawWithCache {
                val w = size.width
                val h = size.height
                val sky = Brush.verticalGradient(listOf(p.top, p.middle, p.bottom))
                val scrim = Brush.verticalGradient(0.35f to Color.Transparent, 1f to SceneTokens.scrim)
                val side = Brush.horizontalGradient(0f to SceneTokens.sideScrim, 0.55f to Color.Transparent)
                val rnd = Seeded(kind.ordinal + 7)
                val clouds = if (p.cloudCount > 0) {
                    List(p.cloudCount) { i ->
                        val cx = w * (0.08f + 0.9f * rnd.next()) + (if (i % 2 == 0) 0f else w * 0.05f)
                        val cy = h * (0.06f + p.cloudBand * rnd.next())
                        val r = minOf(w, h) * (0.16f + 0.16f * rnd.next())
                        Triple(Offset(cx, cy), r, 0.65f + 0.35f * rnd.next())
                    }
                } else {
                    emptyList()
                }
                val dots = List(if (kind == SceneKind.SNOW || kind == SceneKind.CLEAR_NIGHT || kind == SceneKind.CLOUDY_NIGHT) 110 else 0) {
                    Triple(Offset(w * rnd.next(), h * rnd.next() * (if (kind == SceneKind.SNOW) 1f else 0.55f)), 0.6f + 1.8f * rnd.next(), 0.25f + 0.7f * rnd.next())
                }
                val drops = List(if (kind == SceneKind.RAIN || kind == SceneKind.STORM) 120 else 0) { Offset(w * 1.05f * rnd.next(), h * rnd.next()) }
                val moon = if (p.moon) {
                    val c = Offset(w * 0.8f, h * 0.2f)
                    val r = minOf(w, h) * 0.065f
                    Path().apply {
                        op(
                            Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) },
                            Path().apply { addOval(androidx.compose.ui.geometry.Rect(c + Offset(r * 0.45f, -r * 0.3f), r * 0.92f)) },
                            PathOperation.Difference,
                        )
                    }
                } else {
                    null
                }
                val ridges = if (landscape) {
                    listOf(0.70f to 0.10f, 0.82f to 0.07f).mapIndexed { layer, (base, amp) ->
                        Path().apply {
                            moveTo(0f, h)
                            lineTo(0f, h * base)
                            val steps = 9
                            for (i in 1..steps) {
                                val x = w * i / steps
                                val peak = h * (base - amp * (0.35f + 0.65f * rnd.next())) - if (layer == 0 && i == 6) h * 0.08f else 0f
                                quadraticTo(x - w / steps / 2f, peak, x, h * (base - amp * 0.2f * rnd.next()))
                            }
                            lineTo(w, h)
                            close()
                        }
                    }
                } else {
                    emptyList()
                }
                onDrawBehind {
                    drawRect(sky)
                    if (kind == SceneKind.SUNSET) {
                        // Low sun on the horizon behind the far ridge, warm haze around it.
                        val c = Offset(w * 0.6f, h * 0.7f)
                        val r = maxOf(w, h) * 0.45f
                        drawCircle(Brush.radialGradient(listOf(SceneTokens.sunsetCore, SceneTokens.sunsetGlow, Color.Transparent), c, r), r, c)
                    }
                    // On the home header the sun / moon is in the weather glyph, not in the sky behind the text.
                    if (p.sun && !landscape) {
                        val c = Offset(w * 0.8f, h * 0.18f)
                        val r = minOf(w, h) * 0.55f
                        drawCircle(Brush.radialGradient(listOf(SceneTokens.sunCore, SceneTokens.sunGlow, Color.Transparent), c, r), r, c)
                        drawCircle(SceneTokens.sunCore, minOf(w, h) * 0.07f, c)
                    }
                    if (!landscape) moon?.let { drawPath(it, SceneTokens.moon) }
                    dots.forEach { (o, r, a) -> drawCircle(Color.White.copy(alpha = a * p.dotAlpha), r * density, o) }
                    val cloudScale = if (landscape) 0.55f else 1f
                    clouds.forEach { (o, r, a) ->
                        drawCircle(Brush.radialGradient(listOf(p.cloud.copy(alpha = p.cloud.alpha * a * cloudScale), Color.Transparent), o, r), r, o)
                        val o2 = o + Offset(r * 0.7f, r * 0.12f)
                        drawCircle(Brush.radialGradient(listOf(p.cloud.copy(alpha = p.cloud.alpha * a * 0.8f * cloudScale), Color.Transparent), o2, r * 0.8f), r * 0.8f, o2)
                    }
                    if (kind == SceneKind.FOG) {
                        for (i in 0 until 6) {
                            val y = h * (0.25f + i * 0.12f)
                            drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.cloud, Color.Transparent), y - 40f * density, y + 40f * density), Offset(0f, y - 40f * density), androidx.compose.ui.geometry.Size(w, 80f * density))
                        }
                    }
                    drops.forEach { o -> drawLine(SceneTokens.rain, o, o + Offset(-6f * density, 22f * density), 1.2f * density, StrokeCap.Round) }
                    if (landscape) {
                        // Two mountain ridges along the bottom: a hazy far range and a dark near one in the theme colour.
                        drawPath(ridges[0], ridgeFar.copy(alpha = 0.92f))
                        drawPath(ridges[1], ridgeNear)
                        drawRect(side)
                        drawRect(Brush.verticalGradient(0f to SceneTokens.sideScrim, 0.45f to Color.Transparent))
                    } else {
                        drawRect(side)
                        drawRect(scrim)
                    }
                }
            },
    )
}

/**
 * v5 backdrop of every car screen except Weather: deep graphite gradient, a soft light from the top left and a faint
 * bloom of the accent in the opposite corner. Static.
 */
@Composable
fun CarBackdrop(modifier: Modifier = Modifier, wave: Boolean = true) {
    val accent = InnovaTheme.colors.primary
    val g = glassStyle
    val showWave = wave
    Box(
        modifier.testTag("car_backdrop").drawWithCache {
            val base = Brush.verticalGradient(listOf(g.backdropTop, g.backdropBottom))
            val light = Brush.radialGradient(listOf(g.backdropLight, Color.Transparent), Offset(size.width * 0.15f, 0f), size.maxDimension * 0.6f)
            val bloom = Brush.radialGradient(listOf(accent.copy(alpha = 0.08f), Color.Transparent), Offset(size.width, size.height), size.maxDimension * 0.55f)
            // Signature light wave along the bottom: a bright accent line over two wide, faint glows.
            val w = size.width
            val h = size.height
            val wave = Path().apply {
                moveTo(-w * 0.05f, h * 0.93f)
                cubicTo(w * 0.25f, h * 0.80f, w * 0.55f, h * 1.02f, w * 1.05f, h * 0.84f)
            }
            val wave2 = Path().apply {
                moveTo(-w * 0.05f, h * 0.98f)
                cubicTo(w * 0.35f, h * 0.88f, w * 0.7f, h * 1.04f, w * 1.05f, h * 0.92f)
            }
            val line = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.75f), accent.copy(alpha = 0.35f), Color.Transparent))
            val glow = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.14f), accent.copy(alpha = 0.06f), Color.Transparent))
            onDrawBehind {
                drawRect(base)
                drawRect(light)
                drawRect(bloom)
                if (showWave) {
                    drawPath(wave, glow, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 36.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(wave, glow, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(wave, line, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(wave2, line, alpha = 0.35f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        },
    )
}

/** Tiny deterministic generator: the same scene draws identically on every frame and device. */
private class Seeded(seed: Int) {
    private var s = seed.toLong() * 7919L + 104729L
    fun next(): Float {
        s = (s * 1103515245L + 12345L) and 0x7fffffffL
        return (s % 10_000L) / 10_000f
    }
}
