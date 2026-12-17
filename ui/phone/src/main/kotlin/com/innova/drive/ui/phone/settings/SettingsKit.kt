package com.innova.drive.ui.phone.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.DisabledAlpha
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.components.InnovaDialog
import com.innova.drive.ui.phone.components.PhoneTheme
import com.innova.drive.ui.phone.components.QuietButton
import com.innova.drive.ui.phone.components.RowIcon
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.ui.phone.components.flatClickable

/** Minimum height of every settings row (≥ phone `minTouch` 48 dp; one rhythm for value, switch and choice rows). */
private val SettingsRowHeight = 56.dp

/**
 * Settings row: optional bare leading icon, one-line-or-wrapping title, the current value on the right
 * (`textSecondary`, one line) and a chevron when it opens something. No subtitle: values, not explanations.
 * Pressed / focus visuals come from [flatClickable]; disabled = 38 %.
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    icon: ImageVector? = null,
    valueColor: Color? = null,
    enabled: Boolean = true,
    showChevron: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val base = modifier.fillMaxWidth().defaultMinSize(minHeight = SettingsRowHeight)
    val m = if (onClick != null) base.flatClickable(enabled = enabled, onClick = onClick) else base
    Row(
        m.alpha(if (enabled) 1f else DisabledAlpha).padding(vertical = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            RowIcon(icon)
            Spacer(Modifier.width(InnovaTheme.spacing.l))
        }
        Text(title, style = PhoneTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            trailing()
        }
        if (value != null) {
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(
                value,
                style = PhoneTheme.typography.bodySmall,
                color = valueColor ?: colors.textSecondary,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 180.dp),
            )
        }
        if (onClick != null && showChevron) {
            Spacer(Modifier.width(InnovaTheme.spacing.xs))
            Icon(InnovaIcons.Chevron, null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * One option of an inline single- or multi-choice list: title + accent check when selected.
 * Radio (single) or checkbox (multi) semantics; the whole row is the target.
 */
@Composable
fun SettingsChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    multi: Boolean = false,
) {
    val colors = InnovaTheme.colors
    val on = stringResource(R.string.phone_set_selected)
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SettingsRowHeight)
            .flatClickable(role = if (multi) Role.Checkbox else Role.RadioButton, onClick = onClick)
            .semantics {
                this.selected = selected
                if (selected) stateDescription = on
            }
            .padding(vertical = InnovaTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = PhoneTheme.typography.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(InnovaTheme.spacing.m))
        if (selected) {
            Icon(InnovaIcons.Check, null, tint = colors.primary, modifier = Modifier.size(InnovaTheme.sizes.iconSmall))
        } else {
            Spacer(Modifier.size(InnovaTheme.sizes.iconSmall))
        }
    }
}

/** Title left, − value + right, on one row (the title wraps before the stepper shrinks). */
@Composable
fun SettingsStepperRow(
    title: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    canMinus: Boolean,
    canPlus: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = SettingsRowHeight).padding(vertical = InnovaTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = PhoneTheme.typography.body, color = InnovaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(InnovaTheme.spacing.s))
        // Compact − value + : body-size tabular value so a two-word title stays on one line.
        Row(Modifier.offset(x = InnovaTheme.spacing.s), verticalAlignment = Alignment.CenterVertically) {
            InnovaIconButton(PhoneIcons.Remove, stringResource(R.string.phone_decrease, title), onMinus, enabled = canMinus, iconSize = InnovaTheme.sizes.iconSmall)
            Text(
                value,
                style = PhoneTheme.typography.body.copy(fontFeatureSettings = "tnum"),
                color = InnovaTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 48.dp),
            )
            InnovaIconButton(PhoneIcons.Add, stringResource(R.string.phone_increase, title), onPlus, enabled = canPlus, iconSize = InnovaTheme.sizes.iconSmall)
        }
    }
}

/** A small disc in the current accent (value of the "Vurgu rengi" row). Decorative. */
@Composable
fun AccentDot(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(modifier.size(12.dp).background(InnovaTheme.colors.primary, CircleShape))
}

/** Single-choice dialog: the options as check rows; picking one applies it and closes. */
@Composable
fun <K> ChoiceDialog(
    title: String,
    options: List<Pair<K, String>>,
    selected: K,
    onSelect: (K) -> Unit,
    onDismiss: () -> Unit,
    tagPrefix: String,
) {
    InnovaDialog(
        title = title,
        onDismiss = onDismiss,
        buttons = { QuietButton(stringResource(R.string.phone_cancel), onDismiss) },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            options.forEach { (key, label) ->
                SettingsChoiceRow(
                    label,
                    selected = key == selected,
                    onClick = {
                        onSelect(key)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("${tagPrefix}_$key"),
                )
            }
        }
    }
}
