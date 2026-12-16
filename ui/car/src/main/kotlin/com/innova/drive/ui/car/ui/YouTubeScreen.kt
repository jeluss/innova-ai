package com.innova.drive.ui.car.ui

import androidx.compose.foundation.background

import com.innova.drive.core.design.components.PrimaryButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaChip
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.innovaClickable
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.components.formatDuration
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.state.VideoScale
import com.innova.drive.ui.car.state.YouTubeScreenState
import androidx.activity.compose.BackHandler
import com.innova.drive.ui.car.state.videoLockReason

/**
 * YouTube: followed channels (keyless RSS), favourites and recents; on-screen search only with the optional API key
 * and only while video is allowed (Android Auto restricts typing while driving); the IFrame player behind the safety gate.
 */
@Composable
internal fun YouTubeScreen(state: YouTubeScreenState, safety: SafetyController, playback: CarPlayback, onOpenHome: () -> Unit = {}) {
    val selected by state.selected.collectAsState()
    val video = selected
    if (video != null) {
        YouTubePlayerPane(state, video, safety, playback)
        return
    }
    val lock by rememberVideoLock(safety.state)
    val searchAllowed = lock == null
    val hasKey by state.hasKey.collectAsState()
    val query by state.query.collectAsState()
    val results by state.results.collectAsState()
    val recents by state.recents.collectAsState()
    val favorites by state.favorites.collectAsState()
    val feed by state.feed.collectAsState()
    var typing by remember { mutableStateOf(false) }
    var section by remember { mutableStateOf<YtSection?>(null) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m)) {
        YouTubeHomeCard(lock = lock, onOpen = onOpenHome)
        if (hasKey == true) {
            CarSearchField(
                value = query,
                hint = stringResource(R.string.car_yt_search_hint),
                onClick = { typing = true },
                enabled = searchAllowed,
                active = typing && searchAllowed,
                disabledHint = stringResource(R.string.car_search_locked),
                onClear = { state.setQuery("") },
            )
        } else if (hasKey == false) {
            // Keyless: no in-app search. Videos arrive from the phone (share/link) and followed channels (RSS).
            Text(
                stringResource(R.string.car_yt_keyless_hint),
                style = InnovaTheme.typography.bodySmall,
                color = InnovaTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("yt_keyless_hint"),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val r = results
            if (typing && searchAllowed && hasKey == true) {
                CarKeyboard(
                    onText = { state.setQuery(query + it) },
                    onBackspace = { state.setQuery(query.dropLast(1)) },
                    onSubmit = {
                        typing = false
                        state.search()
                    },
                    onHide = { typing = false },
                    submitLabel = stringResource(R.string.car_yt_search),
                )
            } else if (r != null && hasKey == true) {
                UiStateView(r, onRetry = { state.search() }) { list, _ ->
                    if (list.isEmpty()) EmptyView(stringResource(R.string.car_yt_no_results), icon = InnovaIcons.YouTube) else VideoGrid(list, state::select)
                }
            } else {
                val available = buildList {
                    if (feed != null) add(YtSection.CHANNELS)
                    if (!favorites.isNullOrEmpty()) add(YtSection.FAVORITES)
                    if (!recents.isNullOrEmpty()) add(YtSection.RECENTS)
                }
                val current = section?.takeIf { it in available } ?: available.firstOrNull()
                if (current == null) {
                    EmptyView(
                        stringResource(if (hasKey == false) R.string.car_yt_keyless_empty else R.string.car_yt_empty),
                        icon = if (hasKey == false) InnovaIcons.YouTube else InnovaIcons.Search,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.xs)) {
                            available.forEach { sec ->
                                InnovaChip(sectionLabel(sec), sec == current, { section = sec })
                            }
                        }
                        when (current) {
                            YtSection.CHANNELS -> feed?.let { f ->
                                UiStateView(f, onRetry = state::refreshFeed) { list, _ ->
                                    if (list.isEmpty()) EmptyView(stringResource(R.string.car_yt_keyless_empty), icon = InnovaIcons.YouTube) else VideoGrid(list, state::select)
                                }
                            }
                            YtSection.FAVORITES -> VideoGrid(favorites.orEmpty(), state::select)
                            YtSection.RECENTS -> VideoGrid(recents.orEmpty(), state::select)
                        }
                    }
                }
            }
        }
    }
}

private enum class YtSection { CHANNELS, FAVORITES, RECENTS }

/**
 * Primary action: the real YouTube mobile site, full screen (no URL chrome). While video is locked the row says so
 * in one line. Channels / shared links stay below.
 */
@Composable
private fun YouTubeHomeCard(lock: com.innova.drive.ui.car.state.VideoLockReason?, onOpen: () -> Unit) {
    val colors = InnovaTheme.colors
    Row(Modifier.fillMaxWidth().testTag("yt_home_card"), verticalAlignment = Alignment.CenterVertically) {
        if (lock == null) {
            PrimaryButton(
                stringResource(R.string.car_yt_open),
                onClick = onOpen,
                icon = InnovaIcons.YouTube,
                modifier = Modifier.testTag("yt_home"),
            )
        } else {
            androidx.compose.material3.Icon(InnovaIcons.Lock, null, tint = colors.textSecondary, modifier = Modifier.padding(end = InnovaTheme.spacing.s))
            Text(
                stringResource(R.string.car_video_locked_title),
                style = InnovaTheme.typography.body,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun sectionLabel(section: YtSection): String = stringResource(
    when (section) {
        YtSection.CHANNELS -> R.string.car_yt_channels
        YtSection.FAVORITES -> R.string.car_yt_favorites
        YtSection.RECENTS -> R.string.car_yt_recents
    },
)

@Composable
private fun VideoGrid(videos: List<YouTubeVideo>, onSelect: (YouTubeVideo) -> Unit) {
    val compact = LocalCarLayout.current.compact
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (compact) 200.dp else 240.dp),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.l),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(videos, key = { it.videoId }) { v -> VideoCard(v) { onSelect(v) } }
    }
}

@Composable
private fun VideoCard(video: YouTubeVideo, onClick: () -> Unit) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val lowData = LocalLowDataMode.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(InnovaTheme.shapes.small)
    Column(Modifier.innovaClickable(shape = shape, onClick = onClick).padding(InnovaTheme.spacing.xs)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Artwork(if (lowData) null else video.thumbnailUrl, null, InnovaIcons.YouTube, Modifier.fillMaxSize(), cornerRadius = InnovaTheme.shapes.small)
            // Labels over a thumbnail need a backing to stay legible on any image (the only boxes on this screen).
            val overlay = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .background(colors.background.copy(alpha = 0.82f), shape)
                .padding(horizontal = InnovaTheme.spacing.s, vertical = InnovaTheme.spacing.xxs)
            when {
                video.isLive -> LiveBadge(overlay)
                video.durationSeconds != null -> Text(
                    formatDuration(video.durationSeconds!! * 1000),
                    style = type.caption.copy(fontFeatureSettings = "tnum"),
                    color = colors.textPrimary,
                    maxLines = 1,
                    modifier = overlay,
                )
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        Text(video.title, style = type.body, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val views = video.viewCount?.let { stringResource(R.string.car_yt_views, compactCount(it)) }
        Text(listOfNotNull(video.channelTitle, views).joinToString(" • "), style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun YouTubePlayerPane(state: YouTubeScreenState, video: YouTubeVideo, safety: SafetyController, playback: CarPlayback) {
    val colors = InnovaTheme.colors
    val type = InnovaTheme.typography
    val favorites by state.favorites.collectAsState()
    val isFav = favorites.orEmpty().any { it.videoId == video.videoId }
    var start by remember(video.videoId) { mutableStateOf<Float?>(null) }
    var error by remember(video.videoId) { mutableStateOf(false) }
    // Full screen like TV: black canvas, picture as large as it fits, only an exit control. Back leaves it first.
    var fullscreen by remember(video.videoId) { mutableStateOf(false) }
    LaunchedEffect(video.videoId) { start = state.startPosition(video.videoId) }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (fullscreen) 0.dp else InnovaTheme.spacing.s)) {
        VideoGate(safety, Modifier.weight(1f).fillMaxWidth()) {
            // Only while the gate is open: the request (and with it the chrome-less frame) ends when the car moves.
            RequestImmersive(fullscreen)
            val s = start
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (fullscreen) Modifier.background(colors.videoCanvas) else Modifier)
                    .testTag("yt_player_area"),
                contentAlignment = Alignment.Center,
            ) {
                // 16:9 box that fits both ways: full height on wide screens, full width on narrow ones (split screen).
                when {
                    error -> EmptyView(stringResource(R.string.car_yt_error), icon = InnovaIcons.Error)
                    s != null -> YouTubeVideoPlayer(
                        videoId = video.videoId,
                        startSeconds = s,
                        onStart = playback::pause,
                        onProgress = { sec -> state.onProgress(video, sec) },
                        onError = { error = true },
                        rounded = !fullscreen,
                        modifier = Modifier.videoFrame(DefaultVideoAspect, VideoScale.FIT),
                    )
                }
                if (fullscreen) {
                    FloatingControl(
                        InnovaIcons.FullscreenExit,
                        stringResource(R.string.car_yt_fullscreen_exit),
                        onClick = { fullscreen = false },
                        modifier = Modifier.align(Alignment.TopStart).testTag("yt_fullscreen_exit"),
                    )
                }
            }
        }
        if (!fullscreen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(video.title, style = type.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(video.channelTitle, style = type.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                InnovaIconButton(
                    icon = if (isFav) InnovaIcons.Favorite else InnovaIcons.FavoriteBorder,
                    contentDescription = stringResource(if (isFav) R.string.car_favorite_remove else R.string.car_favorite_add),
                    onClick = { state.toggleFavorite(video) },
                    selected = isFav,
                )
                InnovaIconButton(
                    icon = InnovaIcons.Fullscreen,
                    contentDescription = stringResource(R.string.car_yt_fullscreen),
                    onClick = { fullscreen = true },
                    enabled = !error && start != null,
                    modifier = Modifier.testTag("yt_fullscreen"),
                )
                Spacer(Modifier.width(InnovaTheme.spacing.s))
                SecondaryButton(stringResource(R.string.car_yt_close), onClick = state::closePlayer, icon = InnovaIcons.Close)
            }
        }
    }
}
