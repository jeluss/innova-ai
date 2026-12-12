package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.ThinProgressBar
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.rememberPlaybackMeta
import com.innova.drive.ui.car.playback.rememberProgressReader
import androidx.compose.runtime.getValue

/** 64 dp bottom bar on non-media screens: 48 dp art, title/artist, prev/play/next. Tap opens Now Playing. */
@Composable
internal fun MiniPlayer(playback: CarPlayback, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    // Position-free state: the ticking position only redraws the progress line.
    val state by playback.rememberPlaybackMeta()
    val progress = playback.rememberProgressReader()
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val lowData = LocalLowDataMode.current
    Panel(
        modifier = modifier.fillMaxWidth().height(84.dp),
        onClick = onOpen,
        elevated = true,
        radius = InnovaTheme.shapes.large,
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 0.dp, bottom = 0.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(84.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                model = if (lowData) null else state.artworkUri,
                contentDescription = null,
                fallbackIcon = if (state.isLive) InnovaIcons.Radio else InnovaIcons.Media,
                modifier = Modifier.size(60.dp),
                cornerRadius = InnovaTheme.shapes.small,
            )
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.title.orEmpty(), style = type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (state.isLive) {
                        Spacer(Modifier.width(InnovaTheme.spacing.s))
                        LiveBadge()
                    }
                }
                state.subtitle?.let { Text(it, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (!state.isLive && state.durationMs > 0) {
                    Spacer(Modifier.height(4.dp))
                    ThinProgressBar(progress, Modifier.fillMaxWidth(0.9f))
                }
            }
            TransportControls(
                isPlaying = state.isPlaying,
                onPlayPause = playback::togglePlayPause,
                onPrevious = playback::previous,
                onNext = playback::next,
                canPrevious = state.canSkipPrevious,
                canNext = state.canSkipNext,
                loading = state.isBuffering,
                compact = true,
            )
        }
    }
}
