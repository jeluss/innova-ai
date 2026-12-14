package com.innova.drive.ui.phone.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.innova.drive.core.design.components.LocalGlass
import com.innova.drive.core.design.components.SceneKind
import com.innova.drive.core.design.components.WeatherGlyph
import com.innova.drive.core.design.components.WeatherScene
import com.innova.drive.core.design.components.glassStyle
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.GlassTokens
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.WeatherCondition

/** Phone v5 card shape (glass panels and tiles). */
val PhoneCardShape = RoundedCornerShape(18.dp)

/**
 * A phone card: translucent glass with a light edge in glass mode (dark theme), the v4 `surface` fill otherwise.
 * [selected] = accent edge + light accent tint (active vehicle).
 */
@Composable
fun Modifier.phoneCard(selected: Boolean = false): Modifier {
    val colors = InnovaTheme.colors
    val glass = LocalGlass.current
    val fill = if (glass) glassStyle.fill else colors.surface
    val edge = when {
        selected -> colors.primary
        glass -> glassStyle.stroke
        else -> colors.outline
    }
    return this
        .clip(PhoneCardShape)
        .background(if (selected) colors.primary.copy(alpha = 0.10f).compositeOverSafe(fill) else fill, PhoneCardShape)
        .border(if (selected) 1.5.dp else 1.dp, edge, PhoneCardShape)
}

private fun Color.compositeOverSafe(bg: Color): Color = this.compositeOver(bg)

/** A titled card (glass in v5): padding 16 dp, optional title row. */
@Composable
fun PhoneCard(modifier: Modifier = Modifier, title: String? = null, selected: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().phoneCard(selected).padding(16.dp)) {
        if (title != null) {
            Text(title, style = PhoneTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary)
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

/** INNOVA mark: an upward arrow-triangle in the accent colour (the brand "A"). Decorative. */
@Composable
fun BrandMark(modifier: Modifier = Modifier, color: Color = InnovaTheme.colors.primary) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.16f
        val outer = Path().apply {
            moveTo(w * 0.5f, stroke * 0.6f)
            lineTo(w - stroke * 0.6f, h - stroke * 0.6f)
            lineTo(w * 0.5f, h * 0.72f)
            lineTo(stroke * 0.6f, h - stroke * 0.6f)
            close()
        }
        drawPath(outer, color, style = Stroke(width = stroke, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

/** "INNOVA Drive" wordmark: bold INNOVA, accent "Drive". */
@Composable
fun BrandWordmark(modifier: Modifier = Modifier, large: Boolean = false) {
    val colors = InnovaTheme.colors
    Row(modifier.semantics { contentDescription = "INNOVA Drive" }, verticalAlignment = Alignment.CenterVertically) {
        Text("INNOVA", style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.Bold, fontSize = if (large) 30.sp else 20.sp), color = colors.textPrimary)
        Spacer(Modifier.width(6.dp))
        Text("Drive", style = PhoneTheme.typography.title.copy(fontWeight = FontWeight.Normal, fontSize = if (large) 30.sp else 20.sp), color = colors.primary)
    }
}

/**
 * Splash / welcome brand block (v5): mark, wordmark, tagline and the accent light wave. Shown while settings load
 * and at the top of the onboarding welcome step.
 */
@Composable
fun BrandSplash(tagline: String, modifier: Modifier = Modifier) {
    val accent = InnovaTheme.colors.primary
    Box(modifier.fillMaxWidth().testTag("brand_splash"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val wave = Path().apply {
                moveTo(-w * 0.05f, h * 0.86f)
                cubicTo(w * 0.3f, h * 0.70f, w * 0.6f, h * 1.0f, w * 1.05f, h * 0.76f)
            }
            drawPath(wave, Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.18f), Color.Transparent)), style = Stroke(width = 28.dp.toPx(), cap = StrokeCap.Round))
            drawPath(wave, Brush.horizontalGradient(listOf(Color.Transparent, accent, accent.copy(alpha = 0.4f), Color.Transparent)), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
        Column(Modifier.padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark(Modifier.size(64.dp))
            Spacer(Modifier.height(20.dp))
            BrandWordmark(large = true)
            Spacer(Modifier.height(8.dp))
            Text(tagline, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textSecondary)
            Spacer(Modifier.height(48.dp))
        }
    }
}

/** One cell of [GlassTileGrid]. */
data class GlassTile(val key: String, val icon: ImageVector, val label: String, val accent: Boolean = false, val locked: Boolean = false, val onClick: () -> Unit)

/**
 * Grid of square-ish glass tiles, icon over label (v5 phone home / "Tümü"). [columns] per row (3 on phones);
 * locked tiles are dimmed and disabled (video while the connected car moves).
 */
@Composable
fun GlassTileGrid(tiles: List<GlassTile>, modifier: Modifier = Modifier, columns: Int = 3) {
    val colors = InnovaTheme.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 84.dp)
                            .phoneCard()
                            .innovaClickable(enabled = !t.locked, shape = PhoneCardShape, onClick = t.onClick)
                            .padding(vertical = 12.dp, horizontal = 4.dp)
                            .testTag("tile_${t.key}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            if (t.locked) InnovaIcons.Lock else t.icon,
                            null,
                            tint = when {
                                t.locked -> colors.textTertiary
                                t.accent -> colors.primary
                                else -> colors.textPrimary
                            },
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        com.innova.drive.core.design.components.WordFitText(
                            t.label,
                            style = PhoneTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
                            color = if (t.locked) colors.textSecondary else colors.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Weather card (v5 phone home): the current sky ([WeatherScene]) behind an illustrated [WeatherGlyph], temperature,
 * condition and place. Tapping opens the weather screen.
 */
@Composable
fun PhoneWeatherCard(
    scene: SceneKind,
    condition: WeatherCondition,
    isDay: Boolean,
    temperature: String,
    conditionLabel: String,
    place: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    val colors = InnovaTheme.colors
    Box(
        modifier
            .fillMaxWidth()
            .clip(PhoneCardShape)
            .border(1.dp, if (LocalGlass.current) glassStyle.stroke else colors.outline, PhoneCardShape)
            .innovaClickable(shape = PhoneCardShape, onClick = onClick)
            .testTag("weather_card"),
    ) {
        WeatherScene(scene, Modifier.matchParentSize())
        Column(Modifier.padding(16.dp)) {
            if (place != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(InnovaIcons.Places, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(place, style = PhoneTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeatherGlyph(condition, isDay, Modifier.size(72.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(temperature, style = PhoneTheme.typography.numeric.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Medium), color = Color.White)
                    Text(conditionLabel, style = PhoneTheme.typography.body, color = Color.White.copy(alpha = 0.9f))
                }
            }
            if (detail != null) {
                Text(detail, style = PhoneTheme.typography.caption, color = Color.White.copy(alpha = 0.75f))
            }
        }
    }
}

/** Ring gauge (trip summary): accent arc for [fraction] (0–1) over a faint track, content in the middle. */
@Composable
fun RingGauge(fraction: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val accent = InnovaTheme.colors.primary
    val track = InnovaTheme.colors.textPrimary.copy(alpha = 0.10f)
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.07f
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val f = fraction.coerceIn(0f, 1f)
            if (f > 0f) {
                drawArc(
                    Brush.sweepGradient(listOf(accent.copy(alpha = 0.6f), accent, accent.copy(alpha = 0.6f))),
                    135f,
                    270f * f,
                    false,
                    Offset(inset, inset),
                    arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/**
 * Bar chart of [values] with [labels] under each bar (weekly km). Bars are accent with a lighter top; zero days show
 * a faint stub. [highlight] = index of today.
 */
@Composable
fun WeekBars(values: List<Double>, labels: List<String>, modifier: Modifier = Modifier, highlight: Int? = null) {
    val colors = InnovaTheme.colors
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    Row(modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.width(18.dp).height(108.dp), contentAlignment = Alignment.BottomCenter) {
                    val h = (maxHeight * (v / max).toFloat()).coerceAtLeast(4.dp)
                    Box(
                        Modifier
                            .width(18.dp)
                            .height(h)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(
                                if (v <= 0.0) SolidColor(colors.textPrimary.copy(alpha = 0.10f))
                                else Brush.verticalGradient(listOf(colors.primary, colors.primary.copy(alpha = if (i == highlight) 0.9f else 0.6f))),
                            ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(labels.getOrElse(i) { "" }, style = PhoneTheme.typography.caption, color = if (i == highlight) colors.textPrimary else colors.textSecondary, maxLines = 1)
            }
        }
    }
}

/** Glass rail-shape for bottom bars etc. */
val PhoneBarShape = GlassTokens.railShape
