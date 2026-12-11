package com.innova.drive.ui.phone.media

import com.innova.drive.core.design.components.color
import com.innova.drive.ui.phone.components.SoftIcon
import com.innova.drive.ui.phone.components.PhoneTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.ui.phone.components.GhostButton
import com.innova.drive.ui.phone.components.InlineLoading
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.ui.phone.components.Panel
import com.innova.drive.ui.phone.components.PrimaryButton
import com.innova.drive.ui.phone.components.SecondaryButton
import com.innova.drive.core.design.components.ThinProgressBar
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.MediaControllerPlayback
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.spotifyStateLabel
import com.innova.drive.ui.phone.components.StatusPill

/**
 * One Media3 controller to `InnovaMediaService` (by component name, like `:ui:car`) for the whole phone UI.
 * Released when the phone UI leaves composition.
 */
@Composable
fun rememberPhonePlayback(): CarPlayback {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playback = remember(context) { MediaControllerPlayback(context, scope) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    return playback
}

/** INNOVA media session card. Never shows invented metadata: every field comes from the session. */
@Composable
fun NowPlayingCard(
    state: PlaybackUiState,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMedia: (() -> Unit)? = null,
    /** Idle only: opens "Bildirim erişimi" so other apps' music (Spotify) can be shown here; null hides it. */
    onGrantExternalAccess: (() -> Unit)? = null,
) {
    val colors = InnovaTheme.colors
    Panel(modifier.fillMaxWidth()) {
        when {
            state.unavailable -> Row(verticalAlignment = Alignment.CenterVertically) {
                SoftIcon(InnovaIcons.Warning, tint = (AlertTone.WARNING).color())
                Spacer(Modifier.width(InnovaTheme.spacing.m))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.phone_np_unavailable), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary)
                    Text(stringResource(R.string.phone_np_unavailable_body), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
            !state.connected -> InlineLoading(text = stringResource(R.string.phone_np_connecting))
            !state.hasMedia -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SoftIcon(InnovaIcons.Media, tint = (AlertTone.INFO).color())
                    Spacer(Modifier.width(InnovaTheme.spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.phone_np_idle), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary)
                        Text(stringResource(R.string.phone_np_idle_body), style = PhoneTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    if (onOpenMedia != null) GhostButton(stringResource(R.string.phone_np_open_media), onOpenMedia)
                }
                if (onGrantExternalAccess != null) {
                    Spacer(Modifier.height(InnovaTheme.spacing.m))
                    SecondaryButton(
                        stringResource(R.string.phone_np_ext_access),
                        onGrantExternalAccess,
                        icon = InnovaIcons.Spotify,
                        modifier = Modifier.fillMaxWidth().testTag("np_ext_access"),
                    )
                }
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(
                        model = state.artworkUri,
                        contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                        fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                        modifier = Modifier.size(72.dp),
                    )
                    Spacer(Modifier.width(InnovaTheme.spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.title ?: stringResource(R.string.phone_np_untitled),
                            style = PhoneTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        state.subtitle?.let {
                            Text(it, style = PhoneTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (state.isLive) {
                            Spacer(Modifier.height(InnovaTheme.spacing.xs))
                            LiveBadge()
                        }
                    }
                }
                if (!state.isLive && state.durationMs > 0) {
                    Spacer(Modifier.height(InnovaTheme.spacing.m))
                    ThinProgressBar(state.positionMs.toFloat() / state.durationMs.toFloat())
                }
                if (state.errorCode != null) {
                    Text(
                        stringResource(R.string.phone_np_error),
                        style = PhoneTheme.typography.caption,
                        color = colors.warning,
                        modifier = Modifier.padding(top = InnovaTheme.spacing.s),
                    )
                }
                Spacer(Modifier.height(InnovaTheme.spacing.s))
                TransportControls(
                    isPlaying = state.isPlaying,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    canPrevious = state.canSkipPrevious,
                    canNext = state.canSkipNext,
                    loading = state.isBuffering,
                    compact = true,
                    spacing = InnovaTheme.spacing.xl,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * "Şu an çalıyor" for another app's media session (Spotify or any other player): every field comes from that
 * session; controls go to it.
 */
@Composable
fun ExternalNowPlayingCard(
    playback: ExternalPlayback,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    loadArtwork: suspend () -> ByteArray?,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val art by produceState<ByteArray?>(null, playback.artworkKey) {
        value = if (playback.artworkKey == null) null else loadArtwork()
    }
    Panel(modifier.fillMaxWidth().testTag("np_external")) {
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
                    Text(it, style = PhoneTheme.typography.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val duration = playback.durationMs
        val position = playback.positionMs
        if (duration != null && duration > 0 && position != null) {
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

/** Spotify App Remote card: real connection/player state only. */
@Composable
fun SpotifyCard(
    state: MediaHubUiState,
    onConnect: () -> Unit,
    onOpenKeys: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = InnovaTheme.colors
    val conn = state.spotifyConnection
    val tone = when (conn) {
        SpotifyConnectionState.CONNECTED -> AlertTone.SUCCESS
        SpotifyConnectionState.CONNECTING -> AlertTone.INFO
        SpotifyConnectionState.ERROR, SpotifyConnectionState.AUTH_REQUIRED -> AlertTone.WARNING
        else -> AlertTone.INFO
    }
    Panel(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftIcon(InnovaIcons.Spotify, tint = (tone).color())
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Text(stringResource(R.string.phone_spotify), style = PhoneTheme.typography.titleSmall, color = colors.textPrimary, modifier = Modifier.weight(1f))
            StatusPill(spotifyStateLabel(conn), tone)
        }
        Spacer(Modifier.height(InnovaTheme.spacing.m))
        when (conn) {
            SpotifyConnectionState.NOT_CONFIGURED -> {
                Body(stringResource(R.string.phone_spotify_body_not_configured))
                SecondaryButton(stringResource(R.string.phone_open_api_keys), onOpenKeys, icon = InnovaIcons.Key, modifier = Modifier.fillMaxWidth())
            }
            SpotifyConnectionState.SPOTIFY_NOT_INSTALLED -> Body(stringResource(R.string.phone_spotify_body_not_installed))
            SpotifyConnectionState.CONNECTING -> InlineLoading(text = stringResource(R.string.phone_spotify_state_connecting))
            SpotifyConnectionState.CONNECTED -> {
                val player = state.spotifyPlayer
                val track = player?.track
                if (player == null || track == null) {
                    Body(stringResource(R.string.phone_spotify_body_idle))
                } else {
                    Text(track.name, style = PhoneTheme.typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = PhoneTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    TransportControls(
                        isPlaying = !player.isPaused,
                        onPlayPause = onPlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        canPrevious = player.canSkipPrev,
                        canNext = player.canSkipNext,
                        compact = true,
                        spacing = InnovaTheme.spacing.xl,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            SpotifyConnectionState.PREMIUM_REQUIRED -> Body(stringResource(R.string.phone_spotify_body_premium))
            SpotifyConnectionState.DISCONNECTED, SpotifyConnectionState.AUTH_REQUIRED, SpotifyConnectionState.ERROR -> {
                Body(stringResource(if (conn == SpotifyConnectionState.AUTH_REQUIRED) R.string.phone_spotify_body_auth else R.string.phone_spotify_body_disconnected))
                val test = state.spotifyConnect
                if (test is ActionState.Failed) {
                    Text(
                        appErrorMessage(test.error),
                        style = PhoneTheme.typography.caption,
                        color = colors.warning,
                        modifier = Modifier.padding(bottom = InnovaTheme.spacing.s),
                    )
                }
                PrimaryButton(
                    stringResource(R.string.phone_spotify_connect),
                    onConnect,
                    icon = InnovaIcons.Spotify,
                    loading = test == ActionState.Running,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        style = PhoneTheme.typography.bodySmall,
        color = InnovaTheme.colors.textSecondary,
        modifier = Modifier.padding(bottom = InnovaTheme.spacing.m),
    )
}
