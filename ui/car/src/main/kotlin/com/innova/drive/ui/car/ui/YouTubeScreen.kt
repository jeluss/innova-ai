package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.Artwork
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.InfoPill
import com.innova.drive.core.design.components.InnovaIconButton
import com.innova.drive.core.design.components.LiveBadge
import com.innova.drive.core.design.components.Panel
import com.innova.drive.core.design.components.SecondaryButton
import com.innova.drive.core.design.components.SectionHeader
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.components.formatDuration
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.state.YouTubeScreenState
import com.innova.drive.ui.car.state.videoLockReason

/**
 * YouTube: on-screen search (only while video is allowed — Android Auto restricts typing while driving),
 * results grid, and the IFrame player behind the safety gate.
 */
@Composable
internal fun YouTubeScreen(state: YouTubeScreenState, safety: SafetyController, playback: CarPlayback) {
    val selected by state.selected.collectAsState()
    val video = selected
    if (video != null) {
        YouTubePlayerPane(state, video, safety, playback)
        return
    }
    val safetyState by safety.state.collectAsState()
    val searchAllowed = videoLockReason(safetyState, LocalDisplayTarget.current) == null
    val query by state.query.collectAsState()
    val results by state.results.collectAsState()
    val recents by state.recents.collectAsState()
    val favorites by state.favorites.collectAsState()
    var typing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        CarSearchField(
            value = query,
            hint = stringResource(R.string.car_yt_search_hint),
            onClick = { typing = true },
            enabled = searchAllowed,
            active = typing && searchAllowed,
            disabledHint = stringResource(R.string.car_search_locked),
            onClear = { state.setQuery("") },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (typing && searchAllowed) {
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
            } else {
                val r = results
                if (r != null) {
                    UiStateView(r, onRetry = { state.search() }) { list, _ ->
                        if (list.isEmpty()) EmptyView(stringResource(R.string.car_yt_no_results), icon = InnovaIcons.YouTube) else VideoGrid(list, state::select)
                    }
                } else {
                    val fav = favorites.orEmpty()
                    val rec = recents.orEmpty()
                    when {
                        fav.isNotEmpty() -> Column { SectionHeader(stringResource(R.string.car_yt_favorites)); VideoGrid(fav, state::select) }
                        rec.isNotEmpty() -> Column { SectionHeader(stringResource(R.string.car_yt_recents)); VideoGrid(rec, state::select) }
                        else -> EmptyView(stringResource(R.string.car_yt_empty), icon = InnovaIcons.Search)
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoGrid(videos: List<YouTubeVideo>, onSelect: (YouTubeVideo) -> Unit) {
    val compact = LocalCarLayout.current.compact
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (compact) 3 else 4),
        horizontalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
        verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.m),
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
    Panel(onClick = onClick, contentPadding = PaddingValues(InnovaTheme.spacing.s)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Artwork(if (lowData) null else video.thumbnailUrl, null, InnovaIcons.YouTube, Modifier.fillMaxSize(), cornerRadius = InnovaTheme.shapes.small)
            when {
                video.isLive -> LiveBadge(Modifier.align(Alignment.BottomEnd).padding(4.dp))
                video.durationSeconds != null -> InfoPill(formatDuration(video.durationSeconds!! * 1000), Modifier.align(Alignment.BottomEnd).padding(4.dp), color = colors.textPrimary)
            }
        }
        Spacer(Modifier.height(InnovaTheme.spacing.s))
        Text(video.title, style = type.bodySmall, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val views = video.viewCount?.let { stringResource(R.string.car_yt_views, compactCount(it)) }
        Text(listOfNotNull(video.channelTitle, views).joinToString(" • "), style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    LaunchedEffect(video.videoId) { start = state.startPosition(video.videoId) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        VideoGate(safety, Modifier.weight(1f).fillMaxWidth()) {
            val s = start
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    error -> EmptyView(stringResource(R.string.car_yt_error), icon = InnovaIcons.Error)
                    s != null -> YouTubeVideoPlayer(
                        videoId = video.videoId,
                        startSeconds = s,
                        onStart = playback::pause,
                        onProgress = { sec -> state.onProgress(video, sec) },
                        onError = { error = true },
                        modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(video.title, style = type.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(video.channelTitle, style = type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            InnovaIconButton(
                icon = if (isFav) InnovaIcons.Favorite else InnovaIcons.FavoriteBorder,
                contentDescription = stringResource(if (isFav) R.string.car_favorite_remove else R.string.car_favorite_add),
                onClick = { state.toggleFavorite(video) },
                selected = isFav,
            )
            Spacer(Modifier.width(InnovaTheme.spacing.s))
            SecondaryButton(stringResource(R.string.car_yt_close), onClick = state::closePlayer, icon = InnovaIcons.Close)
        }
    }
}
