package com.innova.drive.core.design.components

import androidx.compose.foundation.background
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
 * 40 dp rounded monogram chip (2 letters, `surfaceElevated`, `textPrimary`).
 * Used instead of trademarked brand logos (fuel companies, TV channels without logo).
 */
@Composable
fun Monogram(text: String, modifier: Modifier = Modifier, size: Dp = if (isCarSurface()) 48.dp else 40.dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(InnovaTheme.shapes.small + 2.dp))
            .background(InnovaTheme.colors.surfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            monogramOf(text),
            style = InnovaTheme.typography.label.copy(fontWeight = FontWeight.Medium),
            color = InnovaTheme.colors.textPrimary,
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

/** "CANLI" caption bold on a `danger` pill. */
@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(InnovaTheme.colors.danger)
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xxs),
    ) {
        Text(
            stringResource(R.string.innova_live),
            style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
            color = InnovaTheme.colors.textPrimary,
            maxLines = 1,
        )
    }
}

/** Small neutral info pill (e.g. price kind, "tahmini"). */
@Composable
fun InfoPill(text: String, modifier: Modifier = Modifier, color: Color = InnovaTheme.colors.textSecondary) {
    Box(
        modifier
            .clip(RoundedCornerShape(InnovaTheme.shapes.small))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xxs),
    ) {
        // Pills carry one or two short words and are never ellipsized: callers wrap them to the next line instead.
        Text(text, style = InnovaTheme.typography.caption, color = color, maxLines = 1, softWrap = false)
    }
}

enum class AlertTone { INFO, SUCCESS, WARNING, DANGER }

@Composable
fun AlertTone.color(): Color = when (this) {
    AlertTone.INFO -> InnovaTheme.colors.primary
    AlertTone.SUCCESS -> InnovaTheme.colors.success
    AlertTone.WARNING -> InnovaTheme.colors.warning
    AlertTone.DANGER -> InnovaTheme.colors.danger
}

/** Icon in a 40 dp circle tinted at 16 % of the semantic colour. */
@Composable
fun TintedIconCircle(icon: ImageVector, tone: AlertTone, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val c = tone.color()
    Box(modifier.size(size).clip(CircleShape).background(c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = c, modifier = Modifier.size(size * 0.55f))
    }
}

/**
 * Status/alert card: tinted icon circle, title in the semantic colour, body `bodySmall`.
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
