package com.innova.drive.ui.phone.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.safeRun
import com.innova.drive.ui.phone.common.toUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Phone video gate (ARCHITECTURE §4): allowed unless connected to a car and moving. */
data class VideoGate(val allowed: Boolean, val motion: MotionState)

fun Flow<SafetyState>.toGate(): Flow<VideoGate> = map { VideoGate(it.videoAllowedOn(DisplayTarget.PHONE), it.motion) }

// ---------------- TV ----------------

data class TvUiState(
    val channels: List<TvChannel>? = null,
    val hasPlaylists: Boolean = true,
    val query: String = "",
    val favoritesOnly: Boolean = false,
    val selected: TvChannel? = null,
    val nowNext: Pair<EpgProgram?, EpgProgram?>? = null,
    val gate: VideoGate = VideoGate(true, MotionState.UNKNOWN),
    val lowData: Boolean = false,
)

@HiltViewModel
class TvViewModel @Inject constructor(
    private val tv: TvRepository,
    safety: SafetyController,
    settings: SettingsRepository,
) : ViewModel() {

    private val ui = MutableStateFlow(TvUiState())
    private val filter = MutableStateFlow("" to false)

    private val channels: Flow<List<TvChannel>> = filter.flatMapLatest { (q, fav) ->
        (if (fav) tv.favorites else tv.channels(null, q.ifBlank { null }))
            .map { list -> if (fav && q.isNotBlank()) list.filter { it.name.contains(q, ignoreCase = true) } else list }
            .catch { emit(emptyList()) }
    }

    val state: StateFlow<TvUiState> = combine(
        ui,
        channels,
        tv.playlists.map { it.isNotEmpty() }.catch { emit(false) },
        safety.state.toGate(),
        settings.settings.map { it.lowDataMode },
    ) { u, c, hasP, gate, low -> u.copy(channels = c, hasPlaylists = hasP, gate = gate, lowData = low) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TvUiState())

    private var epgJob: Job? = null

    fun setQuery(q: String) {
        ui.update { it.copy(query = q) }
        filter.update { q to it.second }
    }

    fun setFavoritesOnly(v: Boolean) {
        ui.update { it.copy(favoritesOnly = v) }
        filter.update { it.first to v }
    }

    fun select(channel: TvChannel?) {
        ui.update { it.copy(selected = channel, nowNext = null) }
        epgJob?.cancel()
        if (channel != null) {
            epgJob = viewModelScope.launch {
                val nn = runCatching { tv.nowNext(channel) }.getOrNull()
                ui.update { if (it.selected?.id == channel.id) it.copy(nowNext = nn) else it }
            }
        }
    }

    fun toggleFavorite(channel: TvChannel) {
        viewModelScope.launch {
            safeRun { tv.setFavorite(channel.id, !channel.isFavorite) }
            ui.update { s -> if (s.selected?.id == channel.id) s.copy(selected = channel.copy(isFavorite = !channel.isFavorite)) else s }
        }
    }
}

// ---------------- YouTube ----------------

data class YouTubeUiState(
    val query: String = "",
    val results: UiState<List<YouTubeVideo>>? = null,
    val recents: List<YouTubeVideo> = emptyList(),
    val selected: YouTubeVideo? = null,
    val startSeconds: Float = 0f,
    val gate: VideoGate = VideoGate(true, MotionState.UNKNOWN),
    val lowData: Boolean = false,
)

@HiltViewModel
class YouTubeViewModel @Inject constructor(
    private val youtube: YouTubeRepository,
    safety: SafetyController,
    settings: SettingsRepository,
) : ViewModel() {

    private val ui = MutableStateFlow(YouTubeUiState())

    val state: StateFlow<YouTubeUiState> = combine(
        ui,
        youtube.recents.catch { emit(emptyList()) },
        safety.state.toGate(),
        settings.settings.map { it.lowDataMode },
    ) { u, r, gate, low -> u.copy(recents = r, gate = gate, lowData = low) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouTubeUiState())

    private var searchJob: Job? = null

    fun setQuery(q: String) = ui.update { it.copy(query = q) }

    fun search() {
        val q = ui.value.query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        ui.update { it.copy(results = UiState.Loading) }
        searchJob = viewModelScope.launch {
            val r = safeCall { youtube.searchVideos(q) }
            val mapped: UiState<List<YouTubeVideo>> = when (r) {
                is DataResult.Success -> UiState.Ready(r.data.first, r.provenance)
                is DataResult.Error -> r.cached?.let { UiState.Ready(it.first, r.cachedProvenance, r.error) } ?: UiState.Failed(r.error)
            }
            ui.update { it.copy(results = mapped) }
        }
    }

    fun select(video: YouTubeVideo?) {
        if (video == null) {
            ui.update { it.copy(selected = null) }
            return
        }
        viewModelScope.launch {
            val pos = if (video.isLive) 0f else runCatching { youtube.lastPosition(video.videoId) }.getOrDefault(0f)
            ui.update { it.copy(selected = video, startSeconds = pos) }
        }
    }

    fun onProgress(video: YouTubeVideo, seconds: Float) {
        viewModelScope.launch { safeRun { youtube.markWatched(video, seconds) } }
    }
}

// ---------------- Local video ----------------

data class LocalVideoUiState(
    val folders: List<LocalFolder>? = null,
    val folder: LocalFolder? = null,
    val items: UiState<List<LocalMediaItem>>? = null,
    val selected: LocalMediaItem? = null,
    val startPositionMs: Long = 0,
    val gate: VideoGate = VideoGate(true, MotionState.UNKNOWN),
)

@HiltViewModel
class LocalVideoViewModel @Inject constructor(
    private val local: LocalMediaRepository,
    safety: SafetyController,
) : ViewModel() {

    private val ui = MutableStateFlow(LocalVideoUiState())

    val state: StateFlow<LocalVideoUiState> = combine(
        ui,
        local.folders.catch { emit(emptyList()) },
        safety.state.toGate(),
    ) { u, f, gate -> u.copy(folders = f, gate = gate) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalVideoUiState())

    fun openFolder(folder: LocalFolder?) {
        ui.update { it.copy(folder = folder, items = if (folder == null) null else UiState.Loading, selected = null) }
        if (folder == null) return
        viewModelScope.launch {
            val r = safeCall { local.items(folder.uri, LocalMediaKind.VIDEO) }.toUiState()
            ui.update { if (it.folder?.uri == folder.uri) it.copy(items = r) else it }
        }
    }

    fun retry() = openFolder(ui.value.folder)

    fun select(item: LocalMediaItem?) {
        if (item == null) {
            ui.update { it.copy(selected = null) }
            return
        }
        viewModelScope.launch {
            val pos = runCatching { local.lastPosition(item.uri) }.getOrDefault(0L)
            ui.update { it.copy(selected = item, startPositionMs = pos) }
        }
    }

    fun savePosition(item: LocalMediaItem, positionMs: Long) {
        viewModelScope.launch { safeRun { local.savePosition(item.uri, positionMs) } }
    }
}
