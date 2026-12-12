package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.theme.InnovaTheme
import java.util.Locale

/**
 * Two-letter monogram mark (v4: 1 dp `outlineStrong` hairline square, radius 8, `textSecondary` letters, no fill).
 * Used instead of trademarked brand logos (fuel companies, TV channels without logo).
 */
@Composable
fun Monogram(text: String, modifier: Modifier = Modifier, size: Dp = if (isCarSurface()) 48.dp else 40.dp) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    Box(
        modifier
            .size(size)
            .border(1.dp, InnovaTheme.colors.outlineStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            monogramOf(text),
            style = InnovaTheme.typography.label.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp),
            color = InnovaTheme.colors.textSecondary,
            maxLines = 1,
        )
    }
}

/** Two-letter monogram: initials of the first two words, or the first two letters. Turkish casing. */
fun monogramOf(text: String): String {
    val tr = Locale.forLanguageTag("tr")
    val words = text.trim().split(Regex("[\\s\\-_/.]+")).filter { it.isNotEmpty() && it.first().isLetterOrDigit() }
    val raw = when {
        words.size >= 2 -> "${words[0].first()}${words[1].first()}"
        words.size == 1 -> words[0].take(2)
        else -> "?"
    }
    return raw.uppercase(tr)
}

/** "CANLI": a small `danger` dot + caption in `danger` (v4: no filled pill). */
@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    val c = InnovaTheme.colors.danger
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(InnovaTheme.spacing.xs + 2.dp))
        Text(
            stringResource(R.string.innova_live),
            style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
            color = c,
            maxLines = 1,
        )
    }
}

/** Small neutral tag (e.g. price kind): v4 = 1 dp hairline in [color] at 40 %, radius 8, no fill. */
@Composable
fun InfoPill(text: String, modifier: Modifier = Modifier, color: Color = InnovaTheme.colors.textSecondary) {
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    Box(
        modifier
            .border(1.dp, color.copy(alpha = 0.4f), shape)
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xxs),
    ) {
        // Tags carry one or two short words and are never ellipsized: callers wrap them to the next line instead.
        Text(text, style = InnovaTheme.typography.caption, color = color, maxLines = 1, softWrap = false)
    }
}

enum class AlertTone { INFO, SUCCESS, WARNING, DANGER }

@Composable
fun AlertTone.color(): Color = when (this) {
    AlertTone.INFO -> InnovaTheme.colors.textSecondary
    AlertTone.SUCCESS -> InnovaTheme.colors.success
    AlertTone.WARNING -> InnovaTheme.colors.warning
    AlertTone.DANGER -> InnovaTheme.colors.danger
}

/** Status icon in the semantic colour, standing alone in a [size] slot (v4: no tinted circle behind it). */
@Composable
fun TintedIconCircle(icon: ImageVector, tone: AlertTone, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tone.color(), modifier = Modifier.size(size * 0.6f))
    }
}

/**
 * Status/alert block (flat, v4): status icon, title in the semantic colour, body `bodySmall`.
 * [label] is an optional trailing pill (e.g. "tahmini").
 */
@Composable
fun AlertCard(
    icon: ImageVector,
    title: String,
    tone: AlertTone,
    modifier: Modifier = Modifier,
    body: String? = null,
    label: String? = null,
    onClick: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    Panel(modifier = modifier, onClick = onClick, contentPadding = PaddingValues(InnovaTheme.spacing.m)) {
        Row(verticalAlignment = Alignment.Top) {
            TintedIconCircle(icon, tone)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = InnovaTheme.typography.titleSmall,
                    color = tone.color(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // Label sits on its own line so narrow cards (800 px) never squeeze the title.
                if (label != null) InfoPill(label)
                if (body != null) {
                    Text(body, style = InnovaTheme.typography.bodySmall, color = InnovaTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                if (content != null) {
                    Spacer(Modifier.height(InnovaTheme.spacing.xs))
                    content()
                }
            }
        }
    }
}
