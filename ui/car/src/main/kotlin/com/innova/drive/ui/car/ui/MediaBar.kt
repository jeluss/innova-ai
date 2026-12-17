package com.innova.drive.ui.car.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.TransportControls
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaCompactTier
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.HomeMediaSource
import com.innova.drive.ui.car.playback.homeMediaSource
import com.innova.drive.ui.car.playback.rememberPlaybackMeta
import com.innova.drive.ui.car.state.ExternalMediaState

/**
 * One media bar for every place outside the media tab (frame bottom bar, navigation side panel): it shows and controls
 * whatever plays — INNOVA's own session (radio, local) or another app's session (Spotify, YouTube Music…), picked by
 * [homeMediaSource]. Before, the bar only knew our own session, so Spotify had no controls outside its tab.
 */
@Composable
internal fun MediaBar(
    playback: CarPlayback,
    external: ExternalMediaState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 84.dp,
) {
    val own by playback.rememberPlaybackMeta()
    val ext by external.playback.collectAsState()
    when (val source = homeMediaSource(own, ext)) {
        HomeMediaSource.Idle -> Unit
        is HomeMediaSource.Own -> {
            val s = source.state
            BarShell(
                title = s.title.orEmpty(),
                subtitle = s.subtitle,
                live = s.isLive,
                art = { size -> Artwork(model = if (LocalLowDataMode.current) null else s.artworkUri, contentDescription = null, fallbackIcon = if (s.isLive) InnovaIcons.Radio else InnovaIcons.Media, modifier = Modifier.size(size), cornerRadius = InnovaTheme.shapes.small) },
                isPlaying = s.isPlaying,
                loading = s.isBuffering,
                canPrevious = s.canSkipPrevious,
                canNext = s.canSkipNext,
                onPlayPause = playback::togglePlayPause,
                onPrevious = playback::previous,
                onNext = playback::next,
                onOpen = onOpen,
                height = height,
                modifier = modifier.testTag("media_bar_own"),
            )
        }
        is HomeMediaSource.External -> {
            val p = source.playback
            var art by remember(p.artworkKey) { mutableStateOf<ImageBitmap?>(p.artworkKey?.let(external::cachedArtwork)) }
            val lowData = LocalLowDataMode.current
            LaunchedEffect(p.artworkKey, lowData) {
                val key = p.artworkKey
                art = if (lowData || key == null) null else external.artworkBitmap(key)
            }
            BarShell(
                title = p.title.orEmpty(),
                subtitle = listOfNotNull(p.artist, p.appName).joinToString(" · ").ifEmpty { null },
                live = false,
                art = { size ->
                    val a = art
                    if (a != null) {
                        Image(a, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(RoundedCornerShape(InnovaTheme.shapes.small)))
                    } else {
                        Artwork(model = null, contentDescription = null, fallbackIcon = InnovaIcons.Media, modifier = Modifier.size(size), cornerRadius = InnovaTheme.shapes.small)
                    }
                },
                isPlaying = p.isPlaying,
                loading = false,
                canPrevious = p.canSkipPrevious,
                canNext = p.canSkipNext,
                onPlayPause = external::playPause,
                onPrevious = external::previous,
                onNext = external::next,
                onOpen = onOpen,
                height = height,
                modifier = modifier.testTag("media_bar_external"),
            )
        }
    }
}

/** True when [MediaBar] would show something. */
@Composable
internal fun rememberHasAnyMedia(playback: CarPlayback, external: ExternalMediaState): Boolean {
    val own by playback.rememberPlaybackMeta()
    val ext by external.playback.collectAsState()
    return homeMediaSource(own, ext) !is HomeMediaSource.Idle
}

@Composable
private fun BarShell(
    title: String,
    subtitle: String?,
    live: Boolean,
    art: @Composable (Dp) -> Unit,
    isPlaying: Boolean,
    loading: Boolean,
    canPrevious: Boolean,
    canNext: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
    height: Dp,
    modifier: Modifier,
) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val artSize = (height - 20.dp).coerceIn(36.dp, 60.dp)
    Panel(
        modifier = modifier.fillMaxWidth().height(height),
        onClick = onOpen,
        elevated = true,
        radius = InnovaTheme.shapes.small,
        contentPadding = PaddingValues(start = 10.dp, end = 4.dp, top = 0.dp, bottom = 0.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
            art(artSize)
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = type.body.copy(fontWeight = FontWeight.Medium), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (live) {
                        Spacer(Modifier.width(InnovaTheme.spacing.s))
                        LiveBadge()
                    }
                }
                subtitle?.let { Text(it, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            // The controls follow the bar, not the frame tier: 76 dp car targets in a 60 dp bar were squeezed into an
            // oval play button sticking out of the bar's edges. A short bar uses the compact 56 dp targets.
            InnovaCompactTier(height < InnovaTheme.sizes.minTouch + BarControlMargin) {
                TransportControls(
                    isPlaying = isPlaying,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    canPrevious = canPrevious,
                    canNext = canNext,
                    loading = loading,
                    compact = true,
                    modifier = Modifier.testTag("media_bar_controls"),
                )
            }
        }
    }
}

/** Free height a bar keeps around its transport controls (4 dp above and below). */
private val BarControlMargin = 8.dp
