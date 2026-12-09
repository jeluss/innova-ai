package com.innova.drive.ui.phone.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.BuiltInPlaylists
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
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeLinks
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.phone.common.ActionState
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Phone video gate (ARCHITECTURE §4): allowed unless connected to a car and moving. */
data class VideoGate(val allowed: Boolean, val motion: MotionState)

fun Flow<SafetyState>.toGate(): Flow<VideoGate> = map { VideoGate(it.videoAllowedOn(DisplayTarget.PHONE), it.motion) }

// ---------------- TV ----------------

/** Download state of the built-in "Türkiye ücretsiz kanallar" list. */
sealed interface DefaultSourceState {
    data object Idle : DefaultSourceState
    data object Loading : DefaultSourceState
    data class Failed(val error: AppError) : DefaultSourceState
}

data class TvUiState(
    val channels: List<TvChannel>? = null,
    val hasPlaylists: Boolean = true,
    /** Id of the built-in community playlist when present (its channels get the honest source label). */
    val communityPlaylistId: Long? = null,
    val defaultEnabled: Boolean = true,
    val defaultState: DefaultSourceState = DefaultSourceState.Idle,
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

    private val playlistInfo: Flow<Pair<Boolean, Long?>> = tv.playlists
        .map { list -> list.isNotEmpty() to list.firstOrNull { it.sourceUri == BuiltInPlaylists.TR_FREE_URI }?.id }
        .catch { emit(false to null) }

    val state: StateFlow<TvUiState> = combine(
        combine(ui, tv.defaultSourceEnabled.catch { emit(false) }) { u, enabled -> u.copy(defaultEnabled = enabled) },
        channels,
        playlistInfo,
        safety.state.toGate(),
        settings.settings.map { it.lowDataMode },
    ) { u, c, (hasP, communityId), gate, low ->
        u.copy(channels = c, hasPlaylists = hasP, communityPlaylistId = communityId, gate = gate, lowData = low)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TvUiState())

    private var epgJob: Job? = null
    private var defaultJob: Job? = null

    init {
        ensureDefaultSource()
    }

    /** Adds/refreshes the built-in free-to-air list when due (at most daily; offline keeps the cache). */
    fun ensureDefaultSource() {
        if (defaultJob?.isActive == true) return
        defaultJob = viewModelScope.launch {
            ui.update { it.copy(defaultState = DefaultSourceState.Loading) }
            val error = try {
                tv.ensureDefaultSources()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                AppError.Unknown(t.javaClass.simpleName)
            }
            ui.update { it.copy(defaultState = if (error == null) DefaultSourceState.Idle else DefaultSourceState.Failed(error)) }
        }
    }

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
    /** In-app search results (only with the optional API key). */
    val results: UiState<List<YouTubeVideo>>? = null,
    val recents: List<YouTubeVideo> = emptyList(),
    val selected: YouTubeVideo? = null,
    val startSeconds: Float = 0f,
    val gate: VideoGate = VideoGate(true, MotionState.UNKNOWN),
    val lowData: Boolean = false,
    /** Optional user key stored: in-app search. Without it the search box opens the YouTube app. */
    val hasKey: Boolean = false,
    val link: String = "",
    val linkAction: ActionState = ActionState.Idle,
    val channelInput: String = "",
    val channelAction: ActionState = ActionState.Idle,
    /** Title of the channel just added (shown once). */
    val channelAdded: String? = null,
    val subscriptions: List<YouTubeChannel> = emptyList(),
    /** Verified suggestions not yet followed. */
    val suggested: List<YouTubeChannel> = emptyList(),
    /** Latest uploads of the followed channels (public RSS). Null until loaded / no channels. */
    val feed: UiState<List<YouTubeVideo>>? = null,
)

@HiltViewModel
class YouTubeViewModel @Inject constructor(
    private val youtube: YouTubeRepository,
    safety: SafetyController,
    settings: SettingsRepository,
) : ViewModel() {

    private val ui = MutableStateFlow(YouTubeUiState())

    private val subscriptions: Flow<List<YouTubeChannel>> = youtube.subscriptions.catch { emit(emptyList()) }

    val state: StateFlow<YouTubeUiState> = combine(
        ui,
        youtube.recents.catch { emit(emptyList()) },
        safety.state.toGate(),
        settings.settings.map { it.lowDataMode },
        subscriptions,
    ) { u, r, gate, low, subs ->
        val followed = subs.mapTo(HashSet()) { it.channelId }
        u.copy(
            recents = r,
            gate = gate,
            lowData = low,
            subscriptions = subs,
            suggested = youtube.suggestedChannels.filter { it.channelId !in followed },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouTubeUiState())

    private var searchJob: Job? = null
    private var feedJob: Job? = null

    init {
        refreshKey()
        // Reload the feed whenever the followed channels change.
        viewModelScope.launch {
            subscriptions.map { list -> list.map { it.channelId } }.distinctUntilChanged().collect { ids ->
                if (ids.isEmpty()) ui.update { it.copy(feed = null) } else loadFeed(force = false)
            }
        }
    }

    /** Re-reads whether the optional key exists (call when the screen resumes). */
    fun refreshKey() {
        viewModelScope.launch {
            val has = runCatching { youtube.hasApiKey() }.getOrDefault(false)
            ui.update { it.copy(hasKey = has) }
        }
    }

    fun setQuery(q: String) = ui.update { it.copy(query = q) }

    /** In-app search; only meaningful with the optional key (the UI opens the YouTube app otherwise). */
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

    fun clearResults() = ui.update { it.copy(results = null) }

    // ---- pasted / shared links ----

    fun setLink(text: String) = ui.update { it.copy(link = text, linkAction = ActionState.Idle) }

    /** Resolves [text] (or the current field) to a video and opens the player. */
    fun playLink(text: String = ui.value.link) {
        if (text.isBlank() || ui.value.linkAction == ActionState.Running) return
        if (YouTubeLinks.videoId(text) == null) {
            ui.update { it.copy(linkAction = ActionState.Failed(AppError.Parse(YouTubeLinks.NOT_A_LINK))) }
            return
        }
        ui.update { it.copy(linkAction = ActionState.Running) }
        viewModelScope.launch {
            when (val r = safeCall { youtube.videoFromLink(text) }) {
                is DataResult.Success -> {
                    ui.update { it.copy(linkAction = ActionState.Done, link = "") }
                    select(r.data)
                }
                is DataResult.Error -> ui.update { it.copy(linkAction = ActionState.Failed(r.error)) }
            }
        }
    }

    // ---- RSS channels ----

    fun setChannelInput(text: String) = ui.update { it.copy(channelInput = text, channelAction = ActionState.Idle) }

    fun addChannel(input: String = ui.value.channelInput) {
        if (input.isBlank() || ui.value.channelAction == ActionState.Running) return
        ui.update { it.copy(channelAction = ActionState.Running, channelAdded = null) }
        viewModelScope.launch {
            when (val r = safeCall { youtube.addSubscription(input) }) {
                is DataResult.Success -> ui.update { it.copy(channelAction = ActionState.Done, channelInput = "", channelAdded = r.data.title) }
                is DataResult.Error -> ui.update { it.copy(channelAction = ActionState.Failed(r.error)) }
            }
        }
    }

    fun channelMessageShown() = ui.update { it.copy(channelAdded = null) }

    fun removeChannel(channel: YouTubeChannel) {
        viewModelScope.launch { safeRun { youtube.removeSubscription(channel.channelId) } }
    }

    fun refreshFeed() = loadFeed(force = true)

    private fun loadFeed(force: Boolean) {
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            if (ui.value.feed !is UiState.Ready) ui.update { it.copy(feed = UiState.Loading) }
            val r = safeCall { youtube.subscriptionFeed(force) }
            ui.update { it.copy(feed = if (r is DataResult.Error && r.error == AppError.NoData && r.cached == null) null else r.toUiState()) }
        }
    }

    // ---- player ----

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
