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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.coerceIn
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

/** Now Playing: square art left, metadata right, seek + transport below (stacked on narrow canvases). Open, on the canvas. */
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

    // Radio favourite: only when the station object is known locally (never invented).
    val stationId = MediaIds.radioStationId(state.mediaId)
    val radio = holders.radio
    val favorites by radio.favorites.collectAsState()
    val recents by radio.recents.collectAsState()
    val favoriteIds by radio.favoriteIds.collectAsState()
    val station = stationId?.let { id -> (favorites.orEmpty() + recents.orEmpty()).firstOrNull { it.id == id } }

    // v4: no ambient wash or glow; the artwork is the only colour on the screen.
    BoxWithConstraints(Modifier.fillMaxSize().padding(ScreenPadding)) {
        val sizes = InnovaTheme.sizes
        val gap = InnovaTheme.spacing.xl
        // The transport row (shuffle, prev, play, next, repeat) never shrinks below its touch targets; the artwork
        // takes what is left. When that would make the art small, art + text stack above a full-width transport.
        val transportMin = sizes.minTouch * 4 + sizes.primaryControl + InnovaTheme.spacing.s * 4
        val sideArt = minOf(maxHeight - 8.dp, maxWidth * 0.4f, maxWidth - gap - transportMin).coerceAtMost(480.dp)
        val favorite: @Composable () -> Unit = {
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
        val meta: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                if (state.isLive) {
                    LiveBadge()
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                }
                Text(state.title.orEmpty(), style = type.headline, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                state.subtitle?.let { Text(it, style = type.title.copy(fontWeight = type.body.fontWeight), color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                state.album?.takeIf { it != state.title }?.let { Text(it, style = type.body, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (state.isBuffering) {
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    InlineLoading(text = stringResource(R.string.car_np_buffering))
                }
                state.error?.let { err ->
                    Spacer(Modifier.height(InnovaTheme.spacing.s))
                    Text(streamErrorMessage(err), style = type.bodySmall, color = colors.warning, maxLines = 2)
                }
            }
        }
        val controls: @Composable () -> Unit = {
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
                spacing = InnovaTheme.spacing.s,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (sideArt >= 180.dp) {
            // Ultra-wide panels: the group stays a readable width, centred, instead of a 1000 dp seek bar.
            Row(
                Modifier.fillMaxHeight().widthIn(max = 1200.dp).align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(
                    model = art,
                    contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                    fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                    modifier = Modifier.size(sideArt),
                    cornerRadius = InnovaTheme.shapes.small,
                )
                Spacer(Modifier.width(gap))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    Row(verticalAlignment = Alignment.Top) {
                        meta(Modifier.weight(1f))
                        favorite()
                    }
                    Spacer(Modifier.height(InnovaTheme.spacing.l))
                    controls()
                }
            }
        } else {
            val artSize = (maxHeight * 0.4f).coerceIn(96.dp, 160.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(
                        model = art,
                        contentDescription = stringResource(com.innova.drive.core.design.R.string.innova_artwork),
                        fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                        modifier = Modifier.size(artSize),
                        cornerRadius = InnovaTheme.shapes.small,
                    )
                    Spacer(Modifier.width(gap))
                    meta(Modifier.weight(1f))
                    favorite()
                }
                Spacer(Modifier.height(InnovaTheme.spacing.l))
                controls()
            }
        }
    }
}
