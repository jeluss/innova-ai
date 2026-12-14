package com.innova.drive.core.design.components

import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.theme.GlassTokens
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import com.innova.drive.core.design.theme.InnovaTheme
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Artwork image (Coil; an [ImageBitmap] model is drawn as is). Shows a calm `surfaceElevated` tile with [fallbackIcon] while loading,
 * on error and when [model] is null (e.g. low-data mode). Crossfade is disabled when the theme's
 * motion is reduced.
 */
@Composable
fun Artwork(
    model: Any?,
    contentDescription: String?,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = InnovaTheme.shapes.small,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val context = LocalContext.current
    val motion = InnovaTheme.motion
    // Already decoded artwork (e.g. another app's session art, decoded once and downsampled): drawn directly.
    if (model is ImageBitmap) {
        Box(modifier.clip(shape).background(InnovaTheme.colors.surfaceElevated)) {
            Image(model, contentDescription, Modifier.fillMaxSize(), contentScale = contentScale)
        }
        return
    }
    var loaded by remember(model) { mutableStateOf(false) }
    val glass = LocalGlass.current
    val accent = InnovaTheme.colors.primary
    val g = glassStyle
    Box(
        modifier
            .clip(shape)
            .then(
                if (glass) {
                    // v5.1: no artwork yet = a calm accent light wave on navy instead of a grey tile with a glyph.
                    Modifier.drawWithCache {
                        val w = size.width
                        val h = size.height
                        val bg = Brush.linearGradient(listOf(accent.copy(alpha = 0.55f).compositeOver(g.artworkBase), g.artworkBase), Offset(0f, 0f), Offset(w, h))
                        val waves = List(3) { i ->
                            Path().apply {
                                moveTo(-w * 0.1f, h * (0.62f + i * 0.08f))
                                cubicTo(w * 0.3f, h * (0.38f + i * 0.08f), w * 0.6f, h * (0.95f + i * 0.04f), w * 1.1f, h * (0.55f + i * 0.08f))
                            }
                        }
                        onDrawBehind {
                            drawRect(bg)
                            waves.forEachIndexed { i, p ->
                                drawPath(p, accent.copy(alpha = 0.55f - i * 0.15f), style = Stroke(width = (2.5f - i * 0.6f).dp.toPx(), cap = StrokeCap.Round))
                            }
                        }
                    }
                } else {
                    Modifier.background(InnovaTheme.colors.surfaceElevated)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded && !glass) {
            Icon(
                fallbackIcon,
                contentDescription = if (model == null) contentDescription else null,
                tint = InnovaTheme.colors.textTertiary,
                modifier = Modifier.fillMaxSize(0.42f),
            )
        }
        if (model != null) {
            val request = remember(model, motion.enabled) {
                ImageRequest.Builder(context).data(model).crossfade(motion.enabled).build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                onState = { loaded = it is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Extracts an accent colour from artwork with Palette (vibrant → muted → dominant swatch).
 * Returns null until extracted or when nothing can be loaded.
 */
@Composable
fun rememberAmbientAccent(model: Any?): Color? {
    val context = LocalContext.current
    val accent by produceState<Color?>(initialValue = null, model) {
        value = if (model == null) null else runCatching { extractAccent(context, model) }.getOrNull()
    }
    return accent
}

private suspend fun extractAccent(context: Context, model: Any): Color? {
    val loader = SingletonImageLoader.get(context)
    val request = ImageRequest.Builder(context).data(model).allowHardware(false).size(128).build()
    val result = loader.execute(request) as? SuccessResult ?: return null
    return withContext(Dispatchers.Default) {
        val palette = Palette.from(result.image.toBitmap()).generate()
        val swatch = palette.vibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch
        swatch?.let { Color(it.rgb) }
    }
}

/** Maximum alpha for the ambient album-art wash (DESIGN.md: ≤ 12 %). */
const val AmbientWashMaxAlpha = 0.12f

/**
 * Top-left radial wash of [accent] at ≤ 12 % alpha. v4 does not use it (no ambient gradients or glows); kept for
 * source compatibility only.
 */
fun Modifier.ambientWash(accent: Color?, alpha: Float = AmbientWashMaxAlpha): Modifier =
    if (accent == null) {
        this
    } else {
        this.drawBehind {
            val a = min(alpha, AmbientWashMaxAlpha)
            drawRect(
                Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = a), Color.Transparent),
                    center = Offset(0f, 0f),
                    radius = max(size.width, size.height) * 0.75f,
                ),
            )
        }
    }
