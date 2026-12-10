package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme

/**
 * List row: `listRow` tall (84 dp car / 56 dp phone), flat (no card, no stroke). Leading slot ([RowThumb],
 * [Monogram] or [RowIcon]), title (car `titleSmall` 24 sp, wraps to two lines instead of truncating; phone `body`
 * medium), subtitle (car `bodySmall` 18 sp, phone `caption`), trailing value (`numeric`) + caption and/or chevron.
 * Selected = `surfaceElevated` fill; playing = `primary` title + equalizer glyph.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingValue: String? = null,
    trailingCaption: String? = null,
    trailingCaptionColor: Color? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    selected: Boolean = false,
    playing: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val car = isCarSurface()
    val shape = RoundedCornerShape(if (car) InnovaTheme.shapes.medium else InnovaTheme.shapes.small)
    val highlighted = selected
    val minHeight = InnovaTheme.sizes.listRow
    val base = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = minHeight)
        .clip(shape)
        .semantics { this.selected = highlighted || playing }
    val clickable = if (onClick != null) {
        base.innovaClickable(
            enabled = enabled,
            shape = shape,
            baseColor = if (highlighted) colors.surfaceElevated else Color.Transparent,
            role = Role.Button,
            interactionSource = remember { MutableInteractionSource() },
            onClick = onClick,
        )
    } else {
        base.background(if (highlighted) colors.surfaceElevated else Color.Transparent, shape)
    }
    Row(
        clickable.padding(horizontal = if (car) InnovaTheme.spacing.l else InnovaTheme.spacing.m, vertical = InnovaTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(if (car) InnovaTheme.spacing.l else InnovaTheme.spacing.m))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (car) type.titleSmall else type.body.copy(fontWeight = FontWeight.Medium),
                color = if (playing) colors.primary else colors.textPrimary,
                maxLines = if (car) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(subtitle, style = if (car) type.bodySmall else type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (playing) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Icon(
                InnovaIcons.Equalizer,
                stringResource(R.string.innova_now_playing),
                tint = colors.primary,
                modifier = Modifier.size(InnovaTheme.sizes.iconSmall),
            )
        }
        if (trailingValue != null || trailingCaption != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(horizontalAlignment = Alignment.End) {
                if (trailingValue != null) {
                    Text(trailingValue, style = type.numeric, color = colors.textPrimary, maxLines = 1, textAlign = TextAlign.End)
                }
                if (trailingCaption != null) {
                    Text(
                        trailingCaption,
                        style = type.caption,
                        color = trailingCaptionColor ?: colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            trailingContent()
        }
        if (showChevron) {
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Icon(InnovaIcons.Chevron, null, tint = colors.textTertiary, modifier = Modifier.size(if (car) 28.dp else 20.dp))
        }
    }
}

/** Rounded (8 dp) thumbnail with artwork (56 dp car, 48 dp phone), falling back to [fallbackIcon]. */
@Composable
fun RowThumb(model: Any?, fallbackIcon: ImageVector, modifier: Modifier = Modifier) {
    Artwork(
        model = model,
        contentDescription = null,
        fallbackIcon = fallbackIcon,
        modifier = modifier.size(if (isCarSurface()) 56.dp else 48.dp),
        cornerRadius = InnovaTheme.shapes.small,
    )
}

/** Filled rounded well (48 dp car, 40 dp phone) holding an outline icon, for setting/category rows. */
@Composable
fun RowIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = InnovaTheme.colors.primary) {
    val car = isCarSurface()
    Box(
        modifier
            .size(if (car) 48.dp else 40.dp)
            .clip(RoundedCornerShape(InnovaTheme.shapes.medium))
            .background(InnovaTheme.colors.surfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(if (car) 26.dp else InnovaTheme.sizes.iconSmall + 2.dp))
    }
}

/** Settings row with an INNOVA-styled switch as trailing content. Whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = InnovaTheme.colors
    ListRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        enabled = enabled,
        leading = icon?.let { { RowIcon(it) } },
        onClick = { onCheckedChange(!checked) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onPrimary,
                    checkedTrackColor = colors.primary,
                    checkedBorderColor = colors.primary,
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.surfaceElevated,
                    uncheckedBorderColor = colors.outlineStrong,
                ),
            )
        },
    )
}

/** Convenience to tell whether the current theme uses car metrics. */
@Composable
fun isCarSurface(): Boolean = InnovaTheme.sizes.minTouch > 56.dp

/** Horizontal arrangement helper with standard gutter. */
val GutterArrangement: Arrangement.HorizontalOrVertical
    @Composable get() = Arrangement.spacedBy(InnovaTheme.spacing.m)
