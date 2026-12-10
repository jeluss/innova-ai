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
import com.innova.drive.ui.phone.common.PhoneIntents
import com.innova.drive.ui.phone.components.MessageBanner
import com.innova.drive.ui.phone.components.PhoneRow
import com.innova.drive.ui.phone.components.SectionTitle
import com.innova.drive.ui.phone.components.enterMotion
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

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
        onOpenYouTubeApp = { MediaIntents.openYouTubeHome(context) != MediaIntents.YouTubeOpen.FAILED },
        onOpenAppInfo = { PhoneIntents.openAppSettings(context) },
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
    /** Opens the official YouTube app's home (web fallback); returns false when nothing could be opened. */
    onOpenYouTubeApp: () -> Boolean = { true },
    onOpenAppInfo: () -> Unit = {},
) {
    var youTubeFailed by rememberSaveable { mutableStateOf(false) }
    PhoneScreen(title = stringResource(R.string.phone_tab_media)) {
        item(key = "np_h") { SectionTitle(stringResource(R.string.phone_np_title_innova)) }
        item(key = "np") { NowPlayingCard(nowPlaying, playback::togglePlayPause, playback::previous, playback::next, modifier = Modifier.enterMotion(0)) }
        item(key = "sp_h") { SectionTitle(stringResource(R.string.phone_spotify)) }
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
                        onOpenAppInfo = onOpenAppInfo,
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
                // YouTube = the official app's home page (user request). Same phone video rule: locked while the
                // connected car is moving.
                PhoneRow(
                    stringResource(R.string.phone_video_youtube),
                    subtitle = stringResource(R.string.phone_v3_youtube_app_sub),
                    icon = InnovaIcons.YouTube,
                    trailing = if (state.videoAllowed) {
                        { androidx.compose.material3.Icon(InnovaIcons.OpenExternal, null, tint = InnovaTheme.colors.textTertiary, modifier = Modifier.size(20.dp)) }
                    } else {
                        lock
                    },
                    enabled = state.videoAllowed,
                    onClick = { if (state.videoAllowed) youTubeFailed = !onOpenYouTubeApp() },
                    modifier = Modifier.testTag("row_youtube_app"),
                )
                if (youTubeFailed) {
                    // Shown right under the row that was tapped (a banner above the list could be scrolled out of view).
                    MessageBanner(
                        stringResource(R.string.phone_v3_youtube_open_failed),
                        AlertTone.WARNING,
                        { youTubeFailed = false },
                        Modifier.padding(horizontal = InnovaTheme.spacing.s).testTag("youtube_open_failed"),
                    )
                }
                GroupDivider()
                PhoneRow(
                    stringResource(R.string.phone_video_tv),
                    subtitle = stringResource(R.string.phone_video_tv_sub_keyless),
                    icon = InnovaIcons.LiveTv,
                    trailing = if (state.videoAllowed) null else lock,
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.TV) },
                    modifier = Modifier.testTag("row_tv"),
                )
                GroupDivider()
                PhoneRow(
                    stringResource(R.string.phone_video_local),
                    subtitle = stringResource(R.string.phone_video_local_sub),
                    icon = InnovaIcons.VideoFile,
                    trailing = if (state.videoAllowed) null else lock,
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.LOCAL_VIDEO) },
                )
            }
        }
        item(key = "inside") {
            // Keyless extras that play inside INNOVA (followed channels, pasted/shared links).
            SettingsGroup(stringResource(R.string.phone_v3_inside_innova), footer = stringResource(R.string.phone_v3_inside_innova_footer)) {
                PhoneRow(
                    stringResource(R.string.phone_v3_youtube_inside),
                    subtitle = stringResource(R.string.phone_video_youtube_sub_keyless),
                    icon = InnovaIcons.YouTube,
                    iconTint = InnovaTheme.colors.textSecondary,
                    trailing = if (state.videoAllowed) null else { { StatusPill(stringResource(R.string.phone_video_locked), AlertTone.WARNING) } },
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.YOUTUBE) },
                    modifier = Modifier.testTag("row_youtube_inside"),
                )
            }
        }
        item(key = "sources") {
            SettingsGroup(stringResource(R.string.phone_settings_sources_group)) {
                PhoneRow(
                    stringResource(R.string.phone_sources_title),
                    subtitle = stringResource(R.string.phone_home_sources_sub),
                    icon = PhoneIcons.VideoLibrary,
                    showChevron = true,
                    onClick = { onNavigate(MediaLinks.SOURCES) },
                )
            }
        }
    }
}
