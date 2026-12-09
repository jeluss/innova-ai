package com.innova.drive.ui.car.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.innova.drive.core.design.components.EmptyView
import com.innova.drive.core.design.components.ListRow
import com.innova.drive.core.design.components.LoadingSkeleton
import com.innova.drive.core.design.components.RowIcon
import com.innova.drive.core.design.components.UiStateView
import com.innova.drive.core.design.components.formatDuration
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.SafetyController
import com.innova.drive.ui.car.R
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.MediaIds
import com.innova.drive.ui.car.state.LocalMediaScreenState

/** Local media: folders → items. Audio goes to the media session; video plays behind the safety gate. */
@Composable
internal fun LocalMediaScreen(state: LocalMediaScreenState, playback: CarPlayback, safety: SafetyController) {
    val folders by state.folders.collectAsState()
    val folder by state.folder.collectAsState()
    val items by state.items.collectAsState()
    val video by state.playingVideo.collectAsState()
    val playing by playback.state.collectAsState()

    val v = video
    if (v != null) {
        LocalVideoPane(state, v, safety, playback)
        return
    }
    if (folder == null) {
        val list = folders
        when {
            list == null -> LoadingSkeleton()
            list.isEmpty() -> EmptyView(stringResource(R.string.car_local_no_folders), body = stringResource(R.string.car_local_no_folders_body), icon = InnovaIcons.Folder)
            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(list, key = { it.uri }) { f ->
                    ListRow(
                        title = f.name,
                        subtitle = stringResource(R.string.car_local_folder_count, f.itemCount),
                        leading = { RowIcon(InnovaIcons.Folder) },
                        showChevron = true,
                        onClick = { state.open(f) },
                    )
                }
            }
        }
        return
    }
    val currentUri = MediaIds.localUri(playing.mediaId)
    UiStateView(items, onRetry = state::retry) { list, _ ->
        if (list.isEmpty()) {
            EmptyView(stringResource(R.string.car_local_empty_folder), icon = InnovaIcons.Folder)
        } else {
            val audio = list.filter { it.kind == LocalMediaKind.AUDIO }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(list, key = { it.uri }) { item ->
                    val isVideo = item.kind == LocalMediaKind.VIDEO
                    ListRow(
                        title = item.title,
                        subtitle = if (isVideo) stringResource(R.string.car_local_video) else item.artist ?: stringResource(R.string.car_unknown_artist),
                        leading = { RowIcon(if (isVideo) InnovaIcons.VideoFile else InnovaIcons.AudioFile) },
                        trailingValue = item.durationMs?.let { formatDuration(it) },
                        playing = item.uri == currentUri,
                        onClick = {
                            if (isVideo) state.playVideo(item) else playback.playLocal(audio, audio.indexOf(item))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalVideoPane(state: LocalMediaScreenState, item: LocalMediaItem, safety: SafetyController, playback: CarPlayback) {
    var start by remember(item.uri) { mutableStateOf<Long?>(null) }
    LaunchedEffect(item.uri) { start = state.lastPosition(item.uri) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(InnovaTheme.spacing.s)) {
        Text(item.title, style = InnovaTheme.typography.titleSmall, color = InnovaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        VideoGate(safety, Modifier.weight(1f).fillMaxWidth()) {
            val s = start
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (s != null) {
                    StreamVideoPlayer(
                        url = item.uri,
                        live = false,
                        startPositionMs = s,
                        onStart = playback::pause,
                        onPosition = { pos -> state.savePosition(item.uri, pos) },
                        modifier = Modifier.fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true),
                    )
                }
            }
        }
    }
}
