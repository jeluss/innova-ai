package com.innova.drive.ui.car.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.MessageView
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.components.RepeatState
import com.innova.drive.core.design.components.RowThumb
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SectionHeader
import com.innova.drive.core.design.components.Seekbar
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.SpotifyScreenState
import kotlinx.coroutines.delay

/**
 * Spotify via App Remote (optional client id): one screen per connection state, real player only when connected.
 * Without a client id the keyless system media-session view is shown. Never fake data.
 */
@Composable
internal fun SpotifyScreen(state: SpotifyScreenState) {
    val connection by state.connection.collectAsState()
    val connectError by state.connectError.collectAsState()
    val context = LocalContext.current
    val toast = LocalCarToast.current
    val openFailed = stringResource(R.string.car_spotify_open_failed)
    val openApp = { if (!openSpotify(context, state)) toast(openFailed) }
    val openButton: @Composable () -> Unit = {
        SecondaryButton(stringResource(R.string.car_spotify_open_app), onClick = openApp, icon = InnovaIcons.OpenExternal)
    }
    when (connection) {
        null, SpotifyConnectionState.CONNECTING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            InlineLoading(text = stringResource(R.string.car_spotify_connecting))
        }
        // No client id (the default): keyless control of the phone's active media session instead of a key nag.
        SpotifyConnectionState.NOT_CONFIGURED -> ExternalMusic(state, openApp)
        SpotifyConnectionState.SPOTIFY_NOT_INSTALLED -> MessageView(
            InnovaIcons.Phone, stringResource(R.string.car_spotify_not_installed),
            body = stringResource(R.string.car_spotify_not_installed_body),
        )
        SpotifyConnectionState.DISCONNECTED -> MessageView(
            InnovaIcons.Spotify, stringResource(R.string.car_spotify_disconnected),
            body = connectError?.let { appErrorMessage(it) } ?: stringResource(R.string.car_spotify_disconnected_body),
            action = {
                Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                    PrimaryButton(stringResource(R.string.car_spotify_connect), onClick = state::connect, icon = InnovaIcons.Spotify)
                    openButton()
                }
            },
        )
        SpotifyConnectionState.AUTH_REQUIRED -> MessageView(
            InnovaIcons.Lock, stringResource(R.string.car_spotify_auth_required),
            body = stringResource(R.string.car_spotify_auth_required_body), tone = AlertTone.WARNING,
            action = {
                Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                    PrimaryButton(stringResource(R.string.car_spotify_open_app), onClick = openApp, icon = InnovaIcons.OpenExternal)
                    SecondaryButton(stringResource(R.string.car_spotify_connect), onClick = state::connect)
                }
            },
        )
        SpotifyConnectionState.PREMIUM_REQUIRED -> MessageView(
            InnovaIcons.Info, stringResource(R.string.car_spotify_premium_required),
            body = stringResource(R.string.car_spotify_premium_required_body), tone = AlertTone.WARNING, action = openButton,
        )
        SpotifyConnectionState.ERROR -> MessageView(
            InnovaIcons.Error, stringResource(R.string.car_spotify_error),
            body = connectError?.let { appErrorMessage(it) }, tone = AlertTone.WARNING,
            action = {
                Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
                    PrimaryButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), onClick = state::connect, icon = InnovaIcons.Refresh)
                    openButton()
                }
            },
        )
        SpotifyConnectionState.CONNECTED -> SpotifyConnected(state, openApp)
    }
}

private fun openSpotify(context: Context, state: SpotifyScreenState): Boolean {
    val pkg = state.spotifyPackage
    val intent = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
    return runCatching { context.startActivity(intent) }.isSuccess
}

/**
 * Keyless now playing from the system media session (Spotify or any other player). Every field comes from the
 * session; missing fields stay empty. Needs notification access, granted on the phone only.
 */
@Composable
private fun ExternalMusic(state: SpotifyScreenState, openApp: () -> Unit) {
    val access by state.externalAccess.collectAsState()
    val playback by state.externalPlayback.collectAsState()
    LaunchedEffect(Unit) { state.refreshExternalAccess() }
    val p = playback
    when {
        access == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { InlineLoading() }
        access == MediaSessionAccess.NOT_GRANTED -> MessageView(
            InnovaIcons.Phone, stringResource(R.string.car_ext_access_title),
            body = stringResource(R.string.car_ext_access_body), tone = AlertTone.INFO,
            modifier = Modifier.testTag("ext_access"),
        )
        p == null -> MessageView(
            InnovaIcons.Media, stringResource(R.string.car_ext_idle),
            body = stringResource(R.string.car_ext_idle_body),
            action = { SecondaryButton(stringResource(R.string.car_spotify_open_app), onClick = openApp, icon = InnovaIcons.OpenExternal) },
        )
        // Short frames (8" units with the Android Auto dock): smaller artwork + compact controls so the buttons fit.
        else -> androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val short = maxHeight < SHORT_PLAYER
            Panel(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, contentPadding = androidx.compose.foundation.layout.PaddingValues(if (short) InnovaTheme.spacing.m else InnovaTheme.spacing.l)) { ExternalPlayer(state, p, short) }
        }
    }
}

@Composable
private fun ExternalPlayer(state: SpotifyScreenState, p: ExternalPlayback, short: Boolean = false) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val lowData = LocalLowDataMode.current
    val key = p.artworkKey
    val image by produceState(if (lowData || key == null) null else state.cachedExternalArtwork(key), key, lowData) {
        value = if (lowData || key == null) null else state.externalArtworkBitmap(key)
    }
    val duration = p.durationMs
    Row(verticalAlignment = Alignment.CenterVertically) {
        Artwork(image, null, InnovaIcons.Media, Modifier.size(if (short) 64.dp else 112.dp))
        Spacer(Modifier.width(if (short) InnovaTheme.spacing.m else InnovaTheme.spacing.l))
        Column(Modifier.weight(1f)) {
            Text(p.title ?: stringResource(R.string.car_ext_untitled), style = type.title, color = colors.textPrimary, maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis)
            p.artist?.let { Text(it, style = type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val meta = listOfNotNull(p.album, p.appName).joinToString(" · ")
            if (meta.isNotEmpty() && !short) Text(meta, style = type.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Short frames: full-size controls beside the title instead of squeezed under the seek bar.
        if (short) {
            TransportControls(
                isPlaying = p.isPlaying,
                onPlayPause = state::externalPlayPause,
                onPrevious = state::externalPrevious,
                onNext = state::externalNext,
                canPrevious = p.canSkipPrevious,
                canNext = p.canSkipNext,
                compact = true,
                modifier = Modifier.testTag("ext_transport"),
            )
        }
    }
    Spacer(Modifier.height(if (short) InnovaTheme.spacing.xs else InnovaTheme.spacing.m))
    if (duration != null && duration > 0 && p.positionMs != null) {
        ExternalSeekbar(p, duration)
    }
    if (!short) {
        TransportControls(
            isPlaying = p.isPlaying,
            onPlayPause = state::externalPlayPause,
            onPrevious = state::externalPrevious,
            onNext = state::externalNext,
            canPrevious = p.canSkipPrevious,
            canNext = p.canSkipNext,
            compact = LocalCarLayout.current.compact,
            modifier = Modifier.fillMaxWidth().testTag("ext_transport"),
        )
    }
}


@Composable
private fun SpotifyConnected(state: SpotifyScreenState, openApp: () -> Unit) {
    val player by state.player.collectAsState()
    val content by state.content.collectAsState()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(0.56f).fillMaxHeight()) {
        val short = maxHeight < SHORT_PLAYER
        Panel(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            val p = player
            if (p?.track == null) {
                MessageView(
                    InnovaIcons.Spotify, stringResource(R.string.car_spotify_idle),
                    body = stringResource(R.string.car_spotify_idle_body),
                    action = { SecondaryButton(stringResource(R.string.car_spotify_open_app), onClick = openApp, icon = InnovaIcons.OpenExternal) },
                )
            } else {
                SpotifyPlayer(state, p, short)
            }
        }
        }
        Column(Modifier.weight(0.44f).fillMaxHeight()) {
            SectionHeader(stringResource(R.string.car_spotify_for_you))
            val c = content
            if (c != null) {
                UiStateView(c, onRetry = state::retryContent) { items, _ ->
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(items, key = { it.id }) { item -> SpotifyItemRow(state, item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyItemRow(state: SpotifyScreenState, item: SpotifyContentItem) {
    val lowData = LocalLowDataMode.current
    val image by produceState<ByteArray?>(null, item.imageUri, lowData) {
        value = if (lowData) null else item.imageUri?.let { state.image(it) }
    }
    ListRow(
        title = item.title,
        subtitle = item.subtitle,
        leading = { RowThumb(image, InnovaIcons.Media) },
        showChevron = item.hasChildren,
        enabled = item.playable || item.hasChildren,
        onClick = { state.open(item) },
    )
}

@Composable
private fun SpotifyPlayer(state: SpotifyScreenState, p: SpotifyPlayerState, short: Boolean = false) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val track = p.track ?: return
    val lowData = LocalLowDataMode.current
    val image by produceState<ByteArray?>(null, track.imageUri, lowData) {
        value = if (lowData) null else track.imageUri?.let { state.image(it) }
    }
    // App Remote reports position snapshots; advance locally between updates while playing.
    var position by remember(p) { mutableLongStateOf(p.positionMs) }
    LaunchedEffect(p) {
        while (!p.isPaused && position < track.durationMs) {
            delay(1_000)
            position = (position + 1_000).coerceAtMost(track.durationMs)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Artwork(image, null, InnovaIcons.Media, Modifier.size(if (short) 64.dp else 112.dp))
        Spacer(Modifier.width(if (short) InnovaTheme.spacing.m else InnovaTheme.spacing.l))
        Column(Modifier.weight(1f)) {
            Text(track.name, style = type.title, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = type.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.album, style = type.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (p.isSaved != null) {
            InnovaIconButton(
                icon = if (p.isSaved == true) InnovaIcons.Favorite else InnovaIcons.FavoriteBorder,
                contentDescription = stringResource(R.string.car_spotify_save),
                onClick = state::toggleSaved,
                selected = p.isSaved == true,
            )
        }
    }
    Spacer(Modifier.height(if (short) InnovaTheme.spacing.xs else InnovaTheme.spacing.m))
    Seekbar(position, track.durationMs, onSeek = state::seekTo, modifier = Modifier.fillMaxWidth())
    // Short frames: no shuffle/repeat row, compact controls (always visible).
    if (short) {
        TransportControls(
            isPlaying = !p.isPaused,
            onPlayPause = state::playPause,
            onPrevious = state::previous,
            onNext = state::next,
            canPrevious = p.canSkipPrev,
            canNext = p.canSkipNext,
            compact = true,
            modifier = Modifier.fillMaxWidth().testTag("spotify_transport"),
        )
        return
    }
    TransportControls(
        isPlaying = !p.isPaused,
        onPlayPause = state::playPause,
        onPrevious = state::previous,
        onNext = state::next,
        canPrevious = p.canSkipPrev,
        canNext = p.canSkipNext,
        shuffle = p.shuffle,
        onShuffle = state::toggleShuffle,
        repeat = when (p.repeatMode) {
            1 -> RepeatState.ONE
            2 -> RepeatState.ALL
            else -> RepeatState.OFF
        },
        onRepeat = state::toggleRepeat,
        compact = short || LocalCarLayout.current.compact,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Below this height the now-playing panel uses its compact form (controls must stay visible). */
private val SHORT_PLAYER = 340.dp

/** Read-only seek bar with times; its own scope, so the per-second tick recomposes only this bar. */
@Composable
private fun ExternalSeekbar(p: ExternalPlayback, duration: Long) {
    val position = com.innova.drive.ui.car.playback.rememberSessionPosition(p)
    Seekbar(position, duration, onSeek = {}, enabled = false, modifier = Modifier.fillMaxWidth())
}
