package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.Seekbar
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.components.ambientWash
import com.innova.drive.core.design.components.rememberAmbientAccent
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.MediaIds
import com.innova.drive.ui.car.state.CarStateHolders

/** Now Playing: square art left (≤ 240 dp), metadata right, seek + transport below, ambient wash ≤ 12 %. */
@Composable
internal fun NowPlayingScreen(holders: CarStateHolders, playback: CarPlayback) {
    val state by playback.state.collectAsState()
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val lowData = LocalLowDataMode.current
    if (!state.hasMedia) {
        EmptyView(
            stringResource(R.string.car_np_nothing),
            body = if (state.unavailable) stringResource(R.string.car_media_service_unavailable) else null,
            icon = InnovaIcons.Media,
        )
        return
    }
    val art = if (lowData) null else state.artworkUri
    val accent = rememberAmbientAccent(art)

    // Radio favourite: only when the station object is known locally (never invented).
    val stationId = MediaIds.radioStationId(state.mediaId)
    val radio = holders.radio
    val favorites by radio.favorites.collectAsState()
    val recents by radio.recents.collectAsState()
    val favoriteIds by radio.favoriteIds.collectAsState()
    val station = stationId?.let { id -> (favorites.orEmpty() + recents.orEmpty()).firstOrNull { it.id == id } }

    BoxWithConstraints(Modifier.fillMaxSize().ambientWash(accent).padding(ScreenPadding)) {
        // 240 dp on 800x480; grows to ~420 dp on 1280x720 so the artwork anchors the screen like the board.
        val artSize = min(maxHeight - 8.dp, maxWidth * 0.38f).coerceAtMost(420.dp)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                model = art,
                contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                modifier = Modifier.size(artSize),
                cornerRadius = InnovaTheme.shapes.large,
            )
            Spacer(Modifier.width(InnovaTheme.spacing.xl))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        if (state.isLive) {
                            LiveBadge()
                            Spacer(Modifier.height(InnovaTheme.spacing.s))
                        }
                        Text(state.title.orEmpty(), style = type.headline, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        state.subtitle?.let { Text(it, style = type.title.copy(fontWeight = type.body.fontWeight), color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        state.album?.takeIf { it != state.title }?.let { Text(it, style = type.body, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    if (station != null) {
                        val fav = station.id in favoriteIds
                        InnovaIconButton(
                            icon = if (fav) InnovaIcons.Favorite else InnovaIcons.FavoriteBorder,
                            contentDescription = stringResource(if (fav) R.string.car_favorite_remove else R.string.car_favorite_add),
                            onClick = { radio.toggleFavorite(station) },
                            selected = fav,
                        )
                    }
                }
                if (state.isBuffering) {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    InlineLoading(text = stringResource(R.string.car_np_buffering))
                }
                state.errorCode?.let {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    Text(stringResource(R.string.car_playback_error, it), style = type.caption, color = colors.warning)
                }
                Spacer(Modifier.height(InnovaTheme.spacing.l))
                if (!state.isLive) {
                    Seekbar(state.positionMs, state.durationMs, onSeek = playback::seekTo, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                }
                TransportControls(
                    isPlaying = state.isPlaying,
                    onPlayPause = playback::togglePlayPause,
                    onPrevious = playback::previous,
                    onNext = playback::next,
                    canPrevious = state.canSkipPrevious,
                    canNext = state.canSkipNext,
                    loading = state.isBuffering,
                    shuffle = if (state.isLive) null else state.shuffle,
                    onShuffle = playback::toggleShuffle,
                    repeat = if (state.isLive) null else state.repeat,
                    onRepeat = playback::cycleRepeat,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
