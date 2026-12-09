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
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.state.SpotifyScreenState
import kotlinx.coroutines.delay

/** Spotify via App Remote: one screen per connection state, real player only when connected. Never fake data. */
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
        SpotifyConnectionState.NOT_CONFIGURED -> MessageView(
            InnovaIcons.Key, stringResource(R.string.car_spotify_not_configured),
            body = stringResource(R.string.car_spotify_not_configured_body), tone = AlertTone.WARNING,
        )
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

@Composable
private fun SpotifyConnected(state: SpotifyScreenState, openApp: () -> Unit) {
    val player by state.player.collectAsState()
    val content by state.content.collectAsState()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
        Panel(Modifier.weight(0.56f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            val p = player
            if (p?.track == null) {
                MessageView(
                    InnovaIcons.Spotify, stringResource(R.string.car_spotify_idle),
                    body = stringResource(R.string.car_spotify_idle_body),
                    action = { SecondaryButton(stringResource(R.string.car_spotify_open_app), onClick = openApp, icon = InnovaIcons.OpenExternal) },
                )
            } else {
                SpotifyPlayer(state, p)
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
private fun SpotifyPlayer(state: SpotifyScreenState, p: SpotifyPlayerState) {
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
        Artwork(image, null, InnovaIcons.Media, Modifier.size(112.dp))
        Spacer(Modifier.width(InnovaTheme.spacing.l))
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
    Spacer(Modifier.height(InnovaTheme.spacing.m))
    Seekbar(position, track.durationMs, onSeek = state::seekTo, modifier = Modifier.fillMaxWidth())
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
        compact = LocalCarLayout.current.compact,
        modifier = Modifier.fillMaxWidth(),
    )
}
