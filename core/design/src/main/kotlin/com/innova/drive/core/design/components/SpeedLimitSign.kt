package com.innova.drive.core.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import com.innova.drive.core.design.R
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * Regulatory speed-limit roundel (white face, red ring, black numerals) — identical in day and night so it reads
 * as a sign at a glance. Purely presentational; the caller decides whether a limit is known (never pass a guess).
 */
@Composable
fun SpeedLimitSign(kmh: Int, modifier: Modifier = Modifier, size: Dp = 64.dp) {
    val colors = InnovaTheme.colors
    val label = stringResource(R.string.innova_speed_limit_cd, kmh)
    Box(
        modifier
            .size(size)
            .clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val ring = this.size.minDimension * 0.11f
            drawCircle(colors.signFace)
            drawCircle(colors.signRed, radius = this.size.minDimension / 2 - ring / 2, style = Stroke(ring))
        }
        val digits = kmh.toString().length
        // Numerals fill the face: 2 digits ≈ 40 % of the diameter, 3 digits a bit smaller.
        val fontPx = with(LocalDensity.current) { (size * if (digits >= 3) 0.32f else 0.40f).toSp() }
        Text(
            kmh.toString(),
            color = colors.signInk,
            fontSize = fontPx,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            style = InnovaTheme.typography.numeric.copy(lineHeight = fontPx),
        )
    }
}
