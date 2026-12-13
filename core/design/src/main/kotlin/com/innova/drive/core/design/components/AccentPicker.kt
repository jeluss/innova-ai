package com.innova.drive.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.R
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.design.theme.accentColorFor
import com.innova.drive.core.model.AccentColor

/** Turkish name of an accent (also the swatch's content description). */
@Composable
fun accentColorLabel(accent: AccentColor): String = stringResource(
    when (accent) {
        AccentColor.AMBER -> R.string.innova_accent_amber
        AccentColor.PURPLE -> R.string.innova_accent_purple
        AccentColor.BLUE -> R.string.innova_accent_blue
        AccentColor.RED -> R.string.innova_accent_red
        AccentColor.YELLOW -> R.string.innova_accent_yellow
        AccentColor.GREEN -> R.string.innova_accent_green
    },
)

/**
 * Accent colour picker: one round swatch per [AccentColor], drawn in the colour it would have in the current
 * (dark/light) palette. Selected = check mark + a 2 dp `textPrimary` ring. Hit boxes are `minTouch` (76 / 56 / 48 dp);
 * swatches are focusable (rotary / D-pad) and wrap to a second line on narrow screens. Radio semantics for TalkBack.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentPicker(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val sizes = InnovaTheme.sizes
    val swatch = if (sizes.car) sizes.iconLarge + 4.dp else 32.dp
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
        AccentColor.entries.forEach { accent ->
            val isSelected = accent == selected
            val label = accentColorLabel(accent)
            Box(
                Modifier
                    .size(sizes.minTouch)
                    .innovaClickable(shape = CircleShape, role = Role.RadioButton, onClick = { onSelect(accent) })
                    .semantics {
                        this.selected = isSelected
                        contentDescription = label
                    }
                    .testTag("accent_${accent.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                val fill = accentColorFor(accent, colors.isDark)
                Box(
                    Modifier
                        .size(swatch + 8.dp)
                        .then(if (isSelected) Modifier.border(2.dp, colors.textPrimary, CircleShape) else Modifier)
                        .padding(4.dp)
                        .background(fill, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(InnovaIcons.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(sizes.iconSmall))
                    }
                }
            }
        }
    }
}
