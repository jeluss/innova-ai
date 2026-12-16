package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.AlertTone
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InlineLoading
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.MessageView
import com.innova.drive.core.design.components.Monogram
import com.innova.drive.core.design.components.PlayPauseButton
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.appErrorMessage
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.TvChannel
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.state.TvFilter
import com.innova.drive.ui.car.state.TvScreenState
import com.innova.drive.ui.car.state.VideoScale
import com.innova.drive.ui.car.state.videoLockReason
import kotlinx.coroutines.delay

@Composable
private fun groupLabel(g: ChannelGroup): String = stringResource(
    when (g) {
        ChannelGroup.NEWS -> R.string.car_tv_group_news
        ChannelGroup.SPORTS -> R.string.car_tv_group_sports
        ChannelGroup.MUSIC -> R.string.car_tv_group_music
        ChannelGroup.GENERAL -> R.string.car_tv_group_general
        ChannelGroup.KIDS -> R.string.car_tv_group_kids
        ChannelGroup.DOCUMENTARY -> R.string.car_tv_group_documentary
        ChannelGroup.OTHER -> R.string.car_tv_group_other
    },
)

/**
 * TV: channel rows left, player right with now/next underneath (flat, no cards). [fullscreen] hides everything but
 * the picture; a tap shows a minimal overlay (exit, channel down / up, play/pause) that hides itself after a few
 * seconds. The player keeps its place in the tree, so switching to full screen does not restart the stream. When
 * video stops being allowed the [VideoGate] removes the player at once and full screen is left.
 */
@Composable
internal fun TvScreen(
    state: TvScreenState,
    safety: SafetyController,
    playback: CarPlayback,
    fullscreen: Boolean = false,
    onFullscreen: (Boolean) -> Unit = {},
) {
    val playlists by state.playlists.collectAsState()
    val channels by state.channels.collectAsState()
    val filter by state.filter.collectAsState()
    val selected by state.selected.collectAsState()
    val nowNext by state.nowNext.collectAsState()
    val defaultLoading by state.defaultLoading.collectAsState()
    val defaultError by state.defaultError.collectAsState()
    val videoScale by state.videoScale.collectAsState()
    val lock by rememberVideoLock(safety.state)
    val locked = lock != null
    val lowData = LocalLowDataMode.current

    // Full screen only while something may play.
    LaunchedEffect(locked, selected, fullscreen) {
        if (fullscreen && (locked || selected == null)) onFullscreen(false)
    }

    if (playlists?.isEmpty() == true) {
        val err = defaultError
        when {
            defaultLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                InlineLoading(text = stringResource(R.string.car_tv_free_loading))
            }
            err != null -> MessageView(
                InnovaIcons.Offline,
                stringResource(R.string.car_tv_free_failed),
                body = appErrorMessage(err),
                tone = AlertTone.WARNING,
                action = { SecondaryButton(stringResource(com.innova.drive.core.design.R.string.innova_retry), state::ensureDefaultSource, icon = InnovaIcons.Refresh) },
            )
            else -> EmptyView(stringResource(R.string.car_tv_no_playlist), body = stringResource(R.string.car_tv_no_playlist_body), icon = InnovaIcons.LiveTv)
        }
        return
    }
    val listWeight = when {
        InnovaTheme.sizes.compact -> 0.5f
        LocalCarLayout.current.compact -> 0.44f
        else -> 0.36f
    }
    // Full screen: the whole area is the black video canvas (no themed frame around the picture).
    val area = if (fullscreen) Modifier.fillMaxSize().background(InnovaTheme.colors.videoCanvas).testTag("tv_fullscreen_canvas") else Modifier.fillMaxSize()
    Row(area, horizontalArrangement = Arrangement.spacedBy(if (fullscreen) 0.dp else GroupGap)) {
        if (!fullscreen) {
            Column(Modifier.weight(listWeight).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                    InnovaChip(stringResource(R.string.car_tv_all), filter == TvFilter.All, { state.setFilter(TvFilter.All) })
                    InnovaChip(stringResource(R.string.car_tv_favorites), filter == TvFilter.Favorites, { state.setFilter(TvFilter.Favorites) }, icon = InnovaIcons.Star)
                    ChannelGroup.entries.forEach { g ->
                        InnovaChip(groupLabel(g), filter == TvFilter.Group(g), { state.setFilter(TvFilter.Group(g)) })
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val list = channels
                    when {
                        list == null || playlists == null -> LoadingSkeleton(rows = 4)
                        list.isEmpty() -> EmptyView(stringResource(R.string.car_tv_no_channels), icon = InnovaIcons.Tv)
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(list, key = { it.id }) { ch ->
                                ListRow(
                                    title = ch.name,
                                    subtitle = ch.groupTitle,
                                    leading = { ChannelLogo(ch, lowData) },
                                    selected = selected?.id == ch.id,
                                    onClick = { state.select(ch) },
                                )
                            }
                        }
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.weight(if (fullscreen) 1f else 1f - listWeight).fillMaxHeight()) {
        // Short panels: when the programme lines would squeeze the 16:9 player below a useful size, the player wins
        // and the favourite toggle moves onto the picture.
        val epgRoom = maxHeight - 96.dp >= minOf(maxWidth * (9f / 16f), 260.dp)
        // Compact panes: when there is no room for the programme lines but a 56 dp row fits under the picture, the
        // channel name and favourite toggle go there instead of crowding the small picture.
        val rowGap = if (InnovaTheme.sizes.compact) InnovaTheme.spacing.s else InnovaTheme.spacing.l
        val nameRow = !epgRoom && !fullscreen && maxHeight - minOf(maxWidth * (9f / 16f), maxHeight) >= InnovaTheme.sizes.minTouch
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(rowGap)) {
            val ch = selected
            VideoGate(safety, Modifier.fillMaxWidth().weight(1f, fill = true)) {
                if (ch == null) {
                    EmptyView(stringResource(R.string.car_tv_pick_channel), icon = InnovaIcons.LiveTv)
                } else {
                    Box(Modifier.fillMaxSize().testTag("tv_player"), contentAlignment = if (fullscreen) Alignment.Center else Alignment.TopStart) {
                        StreamVideoPlayer(
                            url = ch.streamUrl,
                            headers = ch.httpHeaders,
                            live = true,
                            onStart = playback::pause,
                            rounded = !fullscreen,
                            // Full screen: the player is the whole area and the picture is fitted (or, by choice, fills
                            // it). In the pane: the largest 16:9 box that fits either way (narrow compact panes: width-bound).
                            modifier = if (fullscreen) Modifier.fillMaxSize() else Modifier.aspectRatio(16f / 9f),
                            scale = if (fullscreen) videoScale else VideoScale.FIT,
                            overlay = { playing, toggle ->
                                if (fullscreen) {
                                    FullscreenOverlay(
                                        channelName = ch.name,
                                        playing = playing,
                                        onTogglePlay = toggle,
                                        onExit = { onFullscreen(false) },
                                        onPrevious = { state.step(-1) },
                                        onNext = { state.step(1) },
                                        scale = videoScale,
                                        onToggleScale = state::toggleVideoScale,
                                    )
                                } else {
                                    LiveBadge(Modifier.align(Alignment.TopEnd).padding(InnovaTheme.spacing.m).then(VideoOverlayLabel))
                                    if (!epgRoom && !nameRow) {
                                        FloatingControl(
                                            if (ch.isFavorite) InnovaIcons.Star else InnovaIcons.StarBorder,
                                            stringResource(if (ch.isFavorite) R.string.car_favorite_remove else R.string.car_favorite_add),
                                            onClick = { state.toggleFavorite(ch) },
                                            modifier = Modifier.align(Alignment.TopStart),
                                        )
                                    }
                                    PlayPauseButton(
                                        isPlaying = playing,
                                        onClick = toggle,
                                        size = InnovaTheme.sizes.minTouch,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(InnovaTheme.spacing.s),
                                    )
                                    FloatingControl(
                                        InnovaIcons.Fullscreen,
                                        stringResource(R.string.car_tv_fullscreen),
                                        onClick = { onFullscreen(true) },
                                        modifier = Modifier.align(Alignment.BottomEnd).testTag("tv_fullscreen"),
                                    )
                                }
                            },
                        )
                    }
                }
            }
            if (ch != null && !fullscreen && epgRoom) EpgBlock(ch, nowNext, onToggleFavorite = { state.toggleFavorite(ch) })
            if (ch != null && nameRow) ChannelNameRow(ch, onToggleFavorite = { state.toggleFavorite(ch) })
        }
        }
    }
}

/**
 * Minimal full-screen controls, shown first and hidden after [AutoHideMs]; a tap anywhere toggles them. Back
 * (handled by the frame) leaves full screen first.
 */
@Composable
private fun BoxScope.FullscreenOverlay(
    channelName: String,
    playing: Boolean,
    onTogglePlay: () -> Unit,
    onExit: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    scale: VideoScale,
    onToggleScale: () -> Unit,
) {
    var visible by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible, touches) {
        if (visible) {
            delay(AutoHideMs)
            visible = false
        }
    }
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = source, indication = null, onClickLabel = stringResource(R.string.car_tv_fullscreen)) {
                visible = !visible
                touches++
            }
            .testTag("tv_fullscreen_surface"),
    )
    if (visible) {
        val colors = InnovaTheme.colors
        // The host's top-end box (Android Auto "Menü") may lie over the picture: the top row ends before it.
        val hostBox = LocalTopEndBox.current
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(InnovaTheme.spacing.s).padding(end = hostBox.width),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingControl(InnovaIcons.FullscreenExit, stringResource(R.string.car_tv_fullscreen_exit), onClick = onExit, modifier = Modifier.testTag("tv_fullscreen_exit"))
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            Text(
                channelName,
                style = InnovaTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(InnovaTheme.shapes.small))
                    .background(colors.surfaceElevated.copy(alpha = 0.88f))
                    .padding(horizontal = InnovaTheme.spacing.l, vertical = InnovaTheme.spacing.s),
            )
            Spacer(Modifier.width(InnovaTheme.spacing.m))
            LiveBadge(VideoOverlayLabel)
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = InnovaTheme.spacing.l),
            horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingControl(InnovaIcons.ChannelDown, stringResource(R.string.car_tv_channel_previous), onClick = { onPrevious(); touches++ })
            PlayPauseButton(isPlaying = playing, onClick = { onTogglePlay(); touches++ }, size = InnovaTheme.sizes.minTouch)
            FloatingControl(InnovaIcons.ChannelUp, stringResource(R.string.car_tv_channel_next), onClick = { onNext(); touches++ })
        }
        // Fit (whole picture) ↔ fill (no bars, edges cropped); the choice is kept for the session.
        val fill = scale == VideoScale.FILL
        FloatingControl(
            if (fill) InnovaIcons.VideoFit else InnovaIcons.VideoFill,
            stringResource(if (fill) R.string.car_video_scale_fit else R.string.car_video_scale_fill),
            onClick = { onToggleScale(); touches++ },
            modifier = Modifier.align(Alignment.BottomEnd).padding(InnovaTheme.spacing.s).testTag("tv_scale"),
        )
    }
}

private const val AutoHideMs = 4_000L

@Composable
private fun ChannelLogo(ch: TvChannel, lowData: Boolean) {
    if (ch.logoUrl != null && !lowData) {
        Artwork(ch.logoUrl, null, InnovaIcons.Tv, Modifier.width(56.dp).height(48.dp), cornerRadius = InnovaTheme.shapes.small, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    } else {
        Monogram(ch.name)
    }
}

/** Channel name (+ favourite toggle) and now / next, as plain text under the player. */
@Composable
private fun EpgBlock(channel: TvChannel, nowNext: Pair<EpgProgram?, EpgProgram?>?, onToggleFavorite: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val zone = LocalCarZone.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(channel.name, style = type.titleSmall, color = colors.textPrimary, maxLines = 2, modifier = Modifier.weight(1f))
            InnovaIconButton(
                icon = if (channel.isFavorite) InnovaIcons.Star else InnovaIcons.StarBorder,
                contentDescription = stringResource(if (channel.isFavorite) R.string.car_favorite_remove else R.string.car_favorite_add),
                onClick = onToggleFavorite,
                selected = channel.isFavorite,
                tint = if (channel.isFavorite) InnovaTheme.colors.primary else InnovaTheme.colors.textSecondary,
            )
        }
        val now = nowNext?.first
        val next = nowNext?.second
        if (now == null && next == null) {
            Text(stringResource(R.string.car_tv_no_epg), style = type.bodySmall, color = colors.textTertiary)
        } else {
            now?.let { EpgLine(formatClock(it.start, zone), it.title, highlight = true) }
            next?.let { EpgLine(formatClock(it.start, zone), it.title, highlight = false) }
        }
    }
}

/** Channel name + favourite toggle in one 56 dp row (compact panes without room for now / next). */
@Composable
private fun ChannelNameRow(channel: TvChannel, onToggleFavorite: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(channel.name, style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        InnovaIconButton(
            icon = if (channel.isFavorite) InnovaIcons.Star else InnovaIcons.StarBorder,
            contentDescription = stringResource(if (channel.isFavorite) R.string.car_favorite_remove else R.string.car_favorite_add),
            onClick = onToggleFavorite,
            selected = channel.isFavorite,
            tint = if (channel.isFavorite) InnovaTheme.colors.primary else InnovaTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun EpgLine(time: String, title: String, highlight: Boolean) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(time, style = type.bodySmall.copy(fontFeatureSettings = "tnum"), color = if (highlight) colors.primary else colors.textTertiary, modifier = Modifier.width(64.dp))
        Text(title, style = type.bodySmall, color = if (highlight) colors.textPrimary else colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
