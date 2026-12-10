package com.innova.drive.ui.phone.compat

import androidx.compose.foundation.layout.Column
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
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.color
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.AaSettingsOutcome
import com.innova.drive.ui.phone.components.CarScreensIllustration
import com.innova.drive.ui.phone.components.NoticeCard
import com.innova.drive.ui.phone.components.NumberedSteps
import com.innova.drive.ui.phone.components.UnknownSourcesIllustration
import com.innova.drive.ui.phone.platform.KnownInstallers

/** "Only the media part shows on the car screen" explanation with the off/on illustration. */
@Composable
fun AllScreensExplainer(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        NoticeCard(
            title = stringResource(R.string.phone_v3_aa_media_only_title),
            body = stringResource(R.string.phone_v3_aa_media_only_body),
            tone = AlertTone.WARNING,
        )
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        Panel(Modifier.fillMaxWidth()) { CarScreensIllustration() }
    }
}

/** Whether "Unknown sources" applies, stated honestly from the installer package. */
@Composable
fun InstallSourceNote(installer: String?, modifier: Modifier = Modifier) {
    val fromPlay = KnownInstallers.isPlayStore(installer)
    NoticeCard(
        title = stringResource(if (fromPlay) R.string.phone_v3_aa_installed_play else R.string.phone_v3_aa_installed_sideload),
        body = stringResource(R.string.phone_v3_aa_applies_note),
        tone = if (fromPlay) AlertTone.SUCCESS else AlertTone.INFO,
        modifier = modifier.testTag("install_source_note"),
    )
}

/**
 * Illustrated steps + "Android Auto ayarlarını aç". [onOpenSettings] returns what could be opened so the card can
 * tell the user how to continue (e.g. from Android's App info page).
 */
@Composable
fun UnknownSourcesCard(aaInstalled: Boolean, onOpenSettings: () -> AaSettingsOutcome, modifier: Modifier = Modifier) {
    var outcome by rememberSaveable { mutableStateOf<AaSettingsOutcome?>(null) }
    Panel(modifier.fillMaxWidth().testTag("unknown_sources_card")) {
        Text(
            stringResource(R.string.phone_v3_aa_steps_title),
            style = InnovaTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = InnovaTheme.colors.textPrimary,
        )
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        UnknownSourcesIllustration()
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        NumberedSteps(stringArrayResource(R.array.phone_v3_steps_unknown_sources).toList())
        Spacer(Modifier.height(InnovaTheme.spacing.l))
        PrimaryButton(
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
                style = InnovaTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = hint.second.color(),
                modifier = Modifier.padding(top = InnovaTheme.spacing.s).testTag("aa_outcome"),
            )
        }
        Text(
            stringResource(R.string.phone_v3_aa_version_note),
            style = InnovaTheme.typography.caption,
            color = InnovaTheme.colors.textTertiary,
            modifier = Modifier.padding(top = InnovaTheme.spacing.s),
        )
    }
}
