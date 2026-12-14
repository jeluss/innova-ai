package com.innova.drive.core.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.innova.drive.core.design.theme.SceneTokens
import com.innova.drive.core.model.WeatherCondition
import kotlin.math.cos
import kotlin.math.sin

/**
 * Colour weather illustration (v5 home header): sun with rays and glow, a soft white cloud with a shaded underside,
 * rain drops, snowflakes, a bolt, or the moon at night. Decorative — the condition is always also written as text, so
 * it has no semantics of its own. Draw size = the modifier's size (square works best).
 */
@Composable
fun WeatherGlyph(condition: WeatherCondition, isDay: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val s = size.minDimension
        val sky = when (condition) {
            WeatherCondition.CLEAR -> Sky.BodyOnly
            WeatherCondition.PARTLY_CLOUDY -> Sky.BodyBehindCloud
            WeatherCondition.UNKNOWN -> Sky.BodyOnly
            else -> Sky.CloudOnly
        }
        val body = Offset(s * 0.62f, s * 0.36f)
        if (sky != Sky.CloudOnly) {
            if (isDay) sun(body, s * (if (sky == Sky.BodyOnly) 0.22f else 0.17f)) else moon(body, s * 0.17f)
        }
        if (sky != Sky.BodyOnly) {
            val dark = condition in setOf(WeatherCondition.RAIN, WeatherCondition.HEAVY_RAIN, WeatherCondition.THUNDERSTORM, WeatherCondition.FREEZING_RAIN)
            val alone = sky == Sky.CloudOnly
            cloud(Offset(s * (if (alone) 0.48f else 0.44f), s * (if (alone) 0.52f else 0.6f)), s * (if (alone) 0.78f else 0.62f), dark)
        }
        when (condition) {
            WeatherCondition.DRIZZLE, WeatherCondition.RAIN, WeatherCondition.HEAVY_RAIN, WeatherCondition.FREEZING_RAIN -> {
                val n = if (condition == WeatherCondition.HEAVY_RAIN) 4 else 3
                repeat(n) { i ->
                    val x = s * (0.3f + i * (0.36f / (n - 1)))
                    drawLine(SceneTokens.glyphRain, Offset(x, s * 0.8f), Offset(x - s * 0.04f, s * 0.92f), s * 0.035f, StrokeCap.Round)
                }
            }
            WeatherCondition.SNOW, WeatherCondition.HEAVY_SNOW -> repeat(3) { i ->
                drawCircle(Color.White, s * 0.03f, Offset(s * (0.32f + i * 0.16f), s * (0.85f + (i % 2) * 0.05f)))
            }
            WeatherCondition.THUNDERSTORM -> {
                val bolt = Path().apply {
                    moveTo(s * 0.5f, s * 0.74f); lineTo(s * 0.42f, s * 0.88f); lineTo(s * 0.5f, s * 0.88f); lineTo(s * 0.45f, s * 0.99f)
                    lineTo(s * 0.6f, s * 0.84f); lineTo(s * 0.52f, s * 0.84f); lineTo(s * 0.57f, s * 0.74f); close()
                }
                drawPath(bolt, SceneTokens.glyphBolt)
            }
            WeatherCondition.FOG -> repeat(2) { i ->
                val y = s * (0.86f + i * 0.08f)
                drawLine(SceneTokens.glyphCloudShade, Offset(s * 0.22f, y), Offset(s * 0.74f, y), s * 0.035f, StrokeCap.Round)
            }
            else -> Unit
        }
    }
}

private enum class Sky { BodyOnly, BodyBehindCloud, CloudOnly }

private fun DrawScope.sun(c: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(SceneTokens.glyphSunGlow, Color.Transparent), c, r * 2.2f), r * 2.2f, c)
    repeat(8) { i ->
        val a = i * Math.PI / 4
        val d1 = r * 1.35f
        val d2 = r * 1.75f
        drawLine(
            SceneTokens.glyphSun,
            Offset(c.x + (cos(a) * d1).toFloat(), c.y + (sin(a) * d1).toFloat()),
            Offset(c.x + (cos(a) * d2).toFloat(), c.y + (sin(a) * d2).toFloat()),
            r * 0.18f,
            StrokeCap.Round,
        )
    }
    drawCircle(SceneTokens.glyphSun, r, c)
}

private fun DrawScope.moon(c: Offset, r: Float) {
    val p = Path().apply {
        op(
            Path().apply { addOval(Rect(c, r)) },
            Path().apply { addOval(Rect(c + Offset(r * 0.5f, -r * 0.35f), r * 0.9f)) },
            PathOperation.Difference,
        )
    }
    drawPath(p, SceneTokens.moon)
}

private fun DrawScope.cloud(c: Offset, w: Float, dark: Boolean) {
    val h = w * 0.5f
    val top = if (dark) SceneTokens.glyphCloudShade else SceneTokens.glyphCloud
    val bottom = if (dark) SceneTokens.glyphCloudShade.copy(alpha = 1f).let { Color(it.red * 0.75f, it.green * 0.75f, it.blue * 0.8f) } else SceneTokens.glyphCloudShade
    val brush = Brush.verticalGradient(listOf(top, bottom), c.y - h * 0.9f, c.y + h * 0.5f)
    val path = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(Offset(c.x - w / 2, c.y - h * 0.1f), Size(w, h * 0.6f)), androidx.compose.ui.geometry.CornerRadius(h * 0.3f)))
        addOval(Rect(Offset(c.x - w * 0.22f, c.y - h * 0.05f), h * 0.38f))
        addOval(Rect(Offset(c.x + w * 0.08f, c.y - h * 0.25f), h * 0.55f))
        addOval(Rect(Offset(c.x + w * 0.32f, c.y + h * 0.05f), h * 0.3f))
    }
    drawPath(path, brush)
}
