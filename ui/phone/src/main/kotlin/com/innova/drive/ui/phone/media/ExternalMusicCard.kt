package com.innova.drive.ui.phone.media

import com.innova.drive.core.design.components.color
import com.innova.drive.ui.phone.components.SoftIcon
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.core.design.components.ThinProgressBar
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.components.StatusPill

/**
 * Keyless music card: whatever Spotify (or another music app) reports through its system media session.
 * Without "Bildirim erişimi" it explains why the permission is needed and opens the system screen.
 * Every field shown comes from the other app's session.
 */
@Composable
fun ExternalMusicCard(
    access: MediaSessionAccess?,
    playback: ExternalPlayback?,
    onOpenAccess: () -> Unit,
    onOpenSpotify: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    loadArtwork: suspend () -> ByteArray?,
    modifier: Modifier = Modifier,
    /** App info page, where Android 13+ hides "Kısıtlanmış ayarlara izin ver" for sideloaded apps. */
    onOpenAppInfo: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    val granted = access == MediaSessionAccess.GRANTED
    Panel(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftIcon(InnovaIcons.Media, tint = (if (granted) AlertTone.SUCCESS else AlertTone.INFO).color())
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(stringResource(R.string.phone_ext_title), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary, modifier = Modifier.weight(1f))
            if (access != null) {
                StatusPill(
                    stringResource(if (granted) R.string.phone_ext_granted else R.string.phone_ext_not_granted),
                    if (granted) AlertTone.SUCCESS else AlertTone.WARNING,
                )
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        when {
            access == null -> InlineLoading()
            !granted -> {
                Text(stringResource(R.string.phone_ext_access_title), style = PhoneTheme.typography.body, color = colors.textPrimary)
                Spacer(Modifier.height(InnovaTheme.spacing.m))
                PrimaryButton(
                    stringResource(R.string.phone_ext_open_settings),
                    onOpenAccess,
                    icon = InnovaIcons.OpenExternal,
                    modifier = Modifier.fillMaxWidth().testTag("ext_open_access"),
                )
                Text(
                    stringResource(R.string.phone_ext_restricted),
                    style = PhoneTheme.typography.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.padding(top = InnovaTheme.spacing.s),
                )
                if (onOpenAppInfo != null) {
                    GhostButton(
                        stringResource(R.string.phone_v3_open_app_info),
                        onOpenAppInfo,
                        icon = InnovaIcons.Settings,
                        modifier = Modifier.fillMaxWidth().testTag("ext_open_app_info"),
                    )
                }
            }
            playback == null -> {
                Text(stringResource(R.string.phone_ext_idle), style = PhoneTheme.typography.body, color = colors.textPrimary)
                CardBody(stringResource(R.string.phone_ext_idle_body))
                SecondaryButton(stringResource(R.string.phone_ext_open_spotify), onOpenSpotify, icon = InnovaIcons.Spotify, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                val art by produceState<ByteArray?>(null, playback.artworkKey) {
                    value = if (playback.artworkKey == null) null else loadArtwork()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(
                        model = art,
                        contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                        fallbackIcon = InnovaIcons.Media,
                        modifier = Modifier.size(72.dp),
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(
                            playback.title ?: stringResource(R.string.phone_ext_untitled),
                            style = PhoneTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        playback.artist?.let {
                            Text(it, style = PhoneTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        playback.appName?.let {
                            Text(stringResource(R.string.phone_ext_from, it), style = PhoneTheme.typography.caption, color = colors.textTertiary, maxLines = 1)
                        }
                    }
                }
                val duration = playback.durationMs
                val position = playback.positionMs
                if (duration != null && position != null) {
                    Spacer(Modifier.height(InnovaTheme.spacing.m))
                    ThinProgressBar((position.toFloat() / duration.toFloat()).coerceIn(0f, 1f))
                }
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                TransportControls(
                    isPlaying = playback.isPlaying,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    canPrevious = playback.canSkipPrevious,
                    canNext = playback.canSkipNext,
                    compact = true,
                    spacing = InnovaTheme.spacing.xl,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CardBody(text: String) {
    Text(
        text,
        style = PhoneTheme.typography.bodySmall,
        color = InnovaTheme.colors.textSecondary,
        modifier = Modifier.padding(bottom = InnovaTheme.spacing.m),
    )
}
