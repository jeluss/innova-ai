package com.innova.drive.ui.phone.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.phone.R

/*
 * Schematic, Compose-drawn illustrations for the Android Auto setup. They show the idea (what the car screen
 * lists, where to tap) with INNOVA tokens; they are not copies of Google's UI and contain no screenshots.
 */

/**
 * Three mini phone screens for the Android Auto developer settings: tap "Sürüm" 10 times → ⋮ "Geliştirici
 * ayarları" → "Bilinmeyen kaynaklar" on. Menu names in Android Auto may differ slightly between versions.
 */
@Composable
fun UnknownSourcesIllustration(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.phone_v3_ill_steps_desc)
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
    ) {
        MiniPhone(1, Modifier.weight(1f).fillMaxHeight()) {
            FakeLine(widthFraction = 0.8f)
            FakeLine(widthFraction = 0.6f)
            HighlightRow(stringResource(R.string.phone_v3_ill_version), trailing = {
                Box(Modifier.clip(CircleShape).background(InnovaTheme.colors.primary).padding(horizontal = 4.dp)) {
                    Text(stringResource(R.string.phone_v3_ill_times), style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Bold), color = InnovaTheme.colors.onPrimary, maxLines = 1)
                }
            })
            Icon(PhoneIcons.TouchApp, null, tint = InnovaTheme.colors.primary, modifier = Modifier.align(Alignment.End).size(20.dp))
        }
        MiniPhone(2, Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(stringResource(R.string.phone_v3_ill_overflow), style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = InnovaTheme.colors.primary)
            }
            HighlightRow(stringResource(R.string.phone_v3_ill_dev_settings))
            FakeLine(widthFraction = 0.7f)
            FakeLine(widthFraction = 0.5f)
        }
        MiniPhone(3, Modifier.weight(1f).fillMaxHeight()) {
            FakeLine(widthFraction = 0.7f)
            HighlightRow(stringResource(R.string.phone_v3_ill_unknown_sources), trailing = { InnovaToggle(checked = true) }, stacked = true)
            FakeLine(widthFraction = 0.55f)
        }
    }
}

@Composable
private fun MiniPhone(step: Int, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = InnovaTheme.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(colors.primaryMuted),
            contentAlignment = Alignment.Center,
        ) {
            Text("$step", style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.primary)
        }
        Spacer(Modifier.height(InnovaTheme.spacing.xs))
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(InnovaTheme.shapes.large))
                .background(colors.background)
                .border(2.dp, colors.outlineStrong, RoundedCornerShape(InnovaTheme.shapes.large))
                .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s),
            content = content,
        )
    }
}

@Composable
private fun FakeLine(widthFraction: Float) {
    Box(Modifier.fillMaxWidth(widthFraction).height(6.dp).clip(CircleShape).background(InnovaTheme.colors.surfaceElevated))
}

@Composable
private fun HighlightRow(text: String, trailing: (@Composable () -> Unit)? = null, stacked: Boolean = false) {
    val colors = InnovaTheme.colors
    val shape = RoundedCornerShape(InnovaTheme.shapes.small)
    val label: @Composable () -> Unit = {
        Text(text, style = InnovaTheme.typography.caption.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    val box = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(colors.primaryMuted, shape)
        .border(1.dp, colors.primary.copy(alpha = 0.5f), shape)
        .padding(InnovaTheme.spacing.xs + 2.dp)
    if (stacked) {
        Column(box, verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
            label()
            trailing?.invoke()
        }
    } else {
        Row(box, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { label() }
            trailing?.invoke()
        }
    }
}
