package com.innova.drive.ui.phone.compat

import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.UnknownSourcesIllustration

/**
 * "Bilinmeyen kaynaklar" in Android Auto: illustrated steps + "Android Auto ayarlarını aç". Only shown for installs
 * that did not come from the Play Store. The switch makes the media part (radio, local media, Spotify controls)
 * appear; it does not apply to Car App Library screens, which only appear for Google Play installs.
 * [onOpenSettings] returns what could be opened so the card can say how to go on.
 */
@Composable
fun UnknownSourcesCard(aaInstalled: Boolean, onOpenSettings: () -> AaSettingsOutcome, modifier: Modifier = Modifier) {
    var outcome by rememberSaveable { mutableStateOf<AaSettingsOutcome?>(null) }
    Panel(modifier.fillMaxWidth().testTag("unknown_sources_card")) {
        Text(
            stringResource(R.string.phone_v3_aa_steps_title),
            style = PhoneTheme.typography.title,
            color = InnovaTheme.colors.textPrimary,
        )
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        UnknownSourcesIllustration()
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        NumberedSteps(stringArrayResource(R.array.phone_v3_steps_unknown_sources).toList())
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        SecondaryButton(
            stringResource(if (aaInstalled) R.string.phone_v3_aa_open_settings else R.string.phone_v3_aa_install),
            { outcome = onOpenSettings() },
            icon = InnovaIcons.OpenExternal,
            modifier = Modifier.fillMaxWidth().testTag("open_aa_settings"),
        )
        val hint = when (outcome) {
            AaSettingsOutcome.APP_INFO -> R.string.phone_v3_aa_outcome_app_info to AlertTone.INFO
            AaSettingsOutcome.FAILED -> R.string.phone_v3_aa_outcome_failed to AlertTone.WARNING
            else -> null
        }
        if (hint != null) {
            Text(
                stringResource(hint.first),
                style = PhoneTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = hint.second.color(),
                modifier = Modifier.padding(top = InnovaTheme.spacing.s).testTag("aa_outcome"),
            )
        }
        // Unknown sources only covers media (developer.android.com/training/cars/testing); Car App Library screens
        // need a Play install.
        Text(
            stringResource(R.string.phone_v3_aa_play_note),
            style = PhoneTheme.typography.bodySmall,
            color = InnovaTheme.colors.textSecondary,
            modifier = Modifier.padding(top = InnovaTheme.spacing.m).testTag("aa_play_note"),
        )
    }
}
