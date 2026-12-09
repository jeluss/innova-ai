package com.innova.drive.ui.phone.media

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.GhostButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.SectionHeader
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.R
import com.innova.drive.ui.phone.components.GroupDivider
import com.innova.drive.ui.phone.components.PhoneIcons
import com.innova.drive.ui.phone.components.PhoneScreen
import com.innova.drive.ui.phone.components.SettingsGroup
import com.innova.drive.ui.phone.components.StatusPill
import com.innova.drive.ui.phone.video.MediaIntents

object MediaLinks {
    const val TV = "media/tv"
    const val YOUTUBE = "media/youtube"
    const val LOCAL_VIDEO = "media/local"
    const val SOURCES = "settings/sources"
    const val KEYS = "settings/keys"
}

@Composable
fun MediaHubRoute(playback: CarPlayback, onNavigate: (String) -> Unit, viewModel: MediaHubViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val np by playback.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshExternalAccess()
        onPauseOrDispose { }
    }
    MediaHubScreen(
        state = state,
        nowPlaying = np,
        playback = playback,
        onConnectSpotify = viewModel::connectSpotify,
        onSpotifyPlayPause = viewModel::spotifyPlayPause,
        onSpotifyPrevious = viewModel::spotifyPrevious,
        onSpotifyNext = viewModel::spotifyNext,
        onNavigate = onNavigate,
        onOpenNotificationAccess = { MediaIntents.notificationAccessSettings(context, viewModel.listenerComponent) },
        onOpenSpotifyApp = { MediaIntents.openApp(context, SPOTIFY_PACKAGE) },
        onExternalPlayPause = viewModel::externalPlayPause,
        onExternalPrevious = viewModel::externalPrevious,
        onExternalNext = viewModel::externalNext,
        loadExternalArtwork = viewModel::externalArtwork,
    )
}

private const val SPOTIFY_PACKAGE = "com.spotify.music"

@Composable
fun MediaHubScreen(
    state: MediaHubUiState,
    nowPlaying: PlaybackUiState,
    playback: CarPlayback,
    onConnectSpotify: () -> Unit,
    onSpotifyPlayPause: () -> Unit,
    onSpotifyPrevious: () -> Unit,
    onSpotifyNext: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenNotificationAccess: () -> Unit = {},
    onOpenSpotifyApp: () -> Unit = {},
    onExternalPlayPause: () -> Unit = {},
    onExternalPrevious: () -> Unit = {},
    onExternalNext: () -> Unit = {},
    loadExternalArtwork: suspend () -> ByteArray? = { null },
) {
    val headerPad = Modifier.padding(start = InnovaTheme.spacing.xs, top = InnovaTheme.spacing.s)
    PhoneScreen(title = stringResource(R.string.phone_tab_media)) {
        item(key = "np_h") { SectionHeader(stringResource(R.string.phone_np_title_innova), headerPad) }
        item(key = "np") { NowPlayingCard(nowPlaying, playback::togglePlayPause, playback::previous, playback::next) }
        item(key = "sp_h") { SectionHeader(stringResource(R.string.phone_spotify), headerPad) }
        item(key = "sp") {
            if (state.spotifyConnection == SpotifyConnectionState.NOT_CONFIGURED) {
                // Default, keyless: control whatever Spotify (or another music app) plays via its media session.
                Column {
                    ExternalMusicCard(
                        access = state.externalAccess,
                        playback = state.externalPlayback,
                        onOpenAccess = onOpenNotificationAccess,
                        onOpenSpotify = onOpenSpotifyApp,
                        onPlayPause = onExternalPlayPause,
                        onPrevious = onExternalPrevious,
                        onNext = onExternalNext,
                        loadArtwork = loadExternalArtwork,
                    )
                    GhostButton(stringResource(R.string.phone_spotify_advanced), { onNavigate(MediaLinks.KEYS) }, modifier = Modifier.testTag("spotify_advanced"))
                }
            } else {
                // Optional advanced path: the user stored a Spotify client id (App Remote).
                SpotifyCard(state, onConnectSpotify, { onNavigate(MediaLinks.KEYS) }, onSpotifyPlayPause, onSpotifyPrevious, onSpotifyNext)
            }
        }
        item(key = "video") {
            SettingsGroup(
                stringResource(R.string.phone_video_title),
                footer = stringResource(if (state.videoAllowed) R.string.phone_video_footer else R.string.phone_video_footer_locked),
            ) {
                val lock: @Composable () -> Unit = { StatusPill(stringResource(R.string.phone_video_locked), AlertTone.WARNING) }
                ListRow(
                    stringResource(R.string.phone_video_tv),
                    subtitle = stringResource(R.string.phone_video_tv_sub_keyless),
                    leading = { RowIcon(InnovaIcons.LiveTv) },
                    trailingContent = if (state.videoAllowed) null else lock,
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.TV) },
                )
                GroupDivider()
                ListRow(
                    stringResource(R.string.phone_video_youtube),
                    subtitle = stringResource(R.string.phone_video_youtube_sub_keyless),
                    leading = { RowIcon(InnovaIcons.YouTube) },
                    trailingContent = if (state.videoAllowed) null else lock,
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.YOUTUBE) },
                )
                GroupDivider()
                ListRow(
                    stringResource(R.string.phone_video_local),
                    subtitle = stringResource(R.string.phone_video_local_sub),
                    leading = { RowIcon(InnovaIcons.VideoFile) },
                    trailingContent = if (state.videoAllowed) null else lock,
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.LOCAL_VIDEO) },
                )
            }
        }
        item(key = "sources") {
            SettingsGroup(stringResource(R.string.phone_settings_sources_group)) {
                ListRow(
                    stringResource(R.string.phone_sources_title),
                    subtitle = stringResource(R.string.phone_home_sources_sub),
                    leading = { RowIcon(PhoneIcons.VideoLibrary) },
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.SOURCES) },
                )
            }
        }
    }
}
