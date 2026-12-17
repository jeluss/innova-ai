package com.innova.drive.ui.car.state

import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.BuiltInPlaylists
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.core.model.map as mapResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---------------- Radio ----------------

sealed interface RadioSection {
    data object Favorites : RadioSection
    data object Recents : RadioSection
    data class Category(val category: RadioCategory) : RadioSection
    data class Search(val query: String) : RadioSection
}

class RadioScreenState(
    private val scope: CoroutineScope,
    private val repository: RadioRepository,
) {
    val favorites: StateFlow<List<RadioStation>?> = repository.favorites.stateIn(scope, SharingStarted.Eagerly, null)
    val recents: StateFlow<List<RadioStation>?> = repository.recents.stateIn(scope, SharingStarted.Eagerly, null)
    val favoriteIds: StateFlow<Set<String>> = repository.favorites.map { list -> list.mapTo(HashSet()) { it.id } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val _section = MutableStateFlow<RadioSection>(RadioSection.Category(RadioCategory.POPULAR_TR))
    val section: StateFlow<RadioSection> = _section.asStateFlow()

    private val _stations = MutableStateFlow<UiState<List<RadioStation>>>(UiState.Loading)
    /** Stations for category/search sections. Favorites/recents come from [favorites]/[recents]. */
    val stations: StateFlow<UiState<List<RadioStation>>> = _stations.asStateFlow()

    private var job: Job? = null

    init {
        load(_section.value, force = false)
    }

    fun select(section: RadioSection) {
        _section.value = section
        load(section, force = false)
    }

    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        select(RadioSection.Search(q))
    }

    fun refresh() = load(_section.value, force = true)

    fun toggleFavorite(station: RadioStation) {
        scope.launch { repository.setFavorite(station, station.id !in favoriteIds.value) }
    }

    private fun load(section: RadioSection, force: Boolean) {
        job?.cancel()
        when (section) {
            is RadioSection.Category -> job = scope.launch {
                _stations.value = UiState.Loading
                _stations.value = repository.stations(section.category, forceRefresh = force).toUiState()
            }
            is RadioSection.Search -> job = scope.launch {
                _stations.value = UiState.Loading
                _stations.value = repository.search(section.query).toUiState()
            }
            else -> Unit
        }
    }
}

// ---------------- TV ----------------

sealed interface TvFilter {
    data object All : TvFilter
    data object Favorites : TvFilter
    data class Group(val group: ChannelGroup) : TvFilter
}

/** How a video picture uses its area. */
enum class VideoScale {
    /** Whole picture, as large as the area allows (black bars on the short sides). */
    FIT,

    /** Picture covers the whole area; the overflowing edges are cropped. */
    FILL,
}

class TvScreenState(
    private val scope: CoroutineScope,
    private val repository: TvRepository,
) {
    private val _videoScale = MutableStateFlow(VideoScale.FIT)
    /** Full-screen picture scaling; kept for the car session (also across channel changes and surface re-creation). */
    val videoScale: StateFlow<VideoScale> = _videoScale.asStateFlow()

    fun toggleVideoScale() {
        _videoScale.value = if (_videoScale.value == VideoScale.FIT) VideoScale.FILL else VideoScale.FIT
    }

    val playlists: StateFlow<List<Playlist>?> = repository.playlists.stateIn(scope, SharingStarted.Eagerly, null)

    /** Id of the built-in "Türkiye ücretsiz kanallar" playlist (community list), if present. */
    val communityPlaylistId: StateFlow<Long?> = repository.playlists
        .map { list -> list.firstOrNull { it.sourceUri == BuiltInPlaylists.TR_FREE_URI }?.id }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Whether the built-in community list is enabled (user can hide it on the phone). */
    val defaultEnabled: StateFlow<Boolean> = repository.defaultSourceEnabled.stateIn(scope, SharingStarted.Eagerly, false)

    private val _defaultLoading = MutableStateFlow(false)
    /** True while the built-in list is being downloaded/refreshed. */
    val defaultLoading: StateFlow<Boolean> = _defaultLoading.asStateFlow()

    private val _defaultError = MutableStateFlow<AppError?>(null)
    /** Last failure of the built-in list download (the cached copy, if any, stays usable). */
    val defaultError: StateFlow<AppError?> = _defaultError.asStateFlow()

    private val _filter = MutableStateFlow<TvFilter>(TvFilter.All)
    val filter: StateFlow<TvFilter> = _filter.asStateFlow()

    /** Null while loading. */
    val channels: StateFlow<List<TvChannel>?> = _filter.flatMapLatest { f ->
        when (f) {
            TvFilter.All -> repository.channels()
            TvFilter.Favorites -> repository.favorites
            is TvFilter.Group -> repository.channels(group = f.group)
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _selected = MutableStateFlow<TvChannel?>(null)
    val selected: StateFlow<TvChannel?> = _selected.asStateFlow()

    private val _nowNext = MutableStateFlow<Pair<EpgProgram?, EpgProgram?>?>(null)
    val nowNext: StateFlow<Pair<EpgProgram?, EpgProgram?>?> = _nowNext.asStateFlow()

    private var epgJob: Job? = null
    private var defaultJob: Job? = null

    init {
        ensureDefaultSource()
    }

    /** Adds/refreshes the built-in list (at most daily; throttled by the repository). Offline keeps the cache. */
    fun ensureDefaultSource() {
        if (defaultJob?.isActive == true) return
        defaultJob = scope.launch {
            _defaultLoading.value = true
            val error = try {
                repository.ensureDefaultSources()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                AppError.Unknown(t.javaClass.simpleName)
            }
            _defaultError.value = error
            _defaultLoading.value = false
        }
    }

    fun setFilter(filter: TvFilter) {
        _filter.value = filter
    }

    fun select(channel: TvChannel) {
        _selected.value = channel
        epgJob?.cancel()
        _nowNext.value = null
        epgJob = scope.launch {
            _nowNext.value = runCatching { repository.nowNext(channel) }.getOrDefault(null to null)
        }
    }

    /** Next (+1) / previous (-1) channel of the current list, wrapping around. No-op without a list. */
    fun step(delta: Int) {
        val list = channels.value?.takeIf { it.isNotEmpty() } ?: return
        val i = list.indexOfFirst { it.id == _selected.value?.id }
        val next = if (i < 0) 0 else Math.floorMod(i + delta, list.size)
        select(list[next])
    }

    fun toggleFavorite(channel: TvChannel) {
        scope.launch { repository.setFavorite(channel.id, !channel.isFavorite) }
        if (_selected.value?.id == channel.id) _selected.value = channel.copy(isFavorite = !channel.isFavorite)
    }
}

// ---------------- YouTube ----------------

class YouTubeScreenState(
    private val scope: CoroutineScope,
    private val repository: YouTubeRepository,
) {
    val recents: StateFlow<List<YouTubeVideo>?> = repository.recents.stateIn(scope, SharingStarted.Eagerly, null)
    val favorites: StateFlow<List<YouTubeVideo>?> = repository.favorites.stateIn(scope, SharingStarted.Eagerly, null)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Null until the first search. */
    private val _results = MutableStateFlow<UiState<List<YouTubeVideo>>?>(null)
    val results: StateFlow<UiState<List<YouTubeVideo>>?> = _results.asStateFlow()

    private val _selected = MutableStateFlow<YouTubeVideo?>(null)
    val selected: StateFlow<YouTubeVideo?> = _selected.asStateFlow()

    private val _hasKey = MutableStateFlow<Boolean?>(null)
    /** Whether the optional YouTube Data API key is set (in-app search). Null until checked. */
    val hasKey: StateFlow<Boolean?> = _hasKey.asStateFlow()

    /** Channels followed via the public RSS feed (added on the phone). Null while loading. */
    val subscriptions: StateFlow<List<YouTubeChannel>?> = repository.subscriptions.stateIn(scope, SharingStarted.Eagerly, null)

    private val _feed = MutableStateFlow<UiState<List<YouTubeVideo>>?>(null)
    /** Newest uploads of [subscriptions] (keyless RSS). Null when there are no subscriptions. */
    val feed: StateFlow<UiState<List<YouTubeVideo>>?> = _feed.asStateFlow()

    private var job: Job? = null
    private var feedJob: Job? = null

    init {
        refreshKey()
        scope.launch {
            repository.subscriptions.map { list -> list.map { it.channelId } }.distinctUntilChanged().collect { ids ->
                if (ids.isEmpty()) {
                    feedJob?.cancel()
                    _feed.value = null
                } else {
                    loadFeed(force = false)
                }
            }
        }
    }

    fun refreshKey() {
        scope.launch { _hasKey.value = runCatching { repository.hasApiKey() }.getOrDefault(false) }
    }

    fun refreshFeed() = loadFeed(force = true)

    private fun loadFeed(force: Boolean) {
        feedJob?.cancel()
        feedJob = scope.launch {
            if (_feed.value !is UiState.Ready) _feed.value = UiState.Loading
            _feed.value = try {
                repository.subscriptionFeed(forceRefresh = force).toUiState()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                UiState.Failed(AppError.Unknown(t.javaClass.simpleName))
            }
        }
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    /** Car keyboard: atomic on the stored query, so two taps before a redraw never overwrite each other. */
    fun appendQuery(text: String) = _query.update { it + text }

    fun deleteLast() = _query.update { it.dropLast(1) }

    /** In-app search needs the optional API key; without it the car UI shows the keyless hint instead. */
    fun search(q: String = _query.value) {
        val trimmed = q.trim()
        if (trimmed.isEmpty() || _hasKey.value == false) return
        _query.value = trimmed
        job?.cancel()
        job = scope.launch {
            _results.value = UiState.Loading
            _results.value = repository.searchVideos(trimmed).mapResult { it.first }.toUiState()
        }
    }

    fun select(video: YouTubeVideo) {
        _selected.value = video
    }

    fun closePlayer() {
        _selected.value = null
    }

    fun toggleFavorite(video: YouTubeVideo) {
        val isFav = favorites.value.orEmpty().any { it.videoId == video.videoId }
        scope.launch { repository.setFavorite(video, !isFav) }
    }

    fun onProgress(video: YouTubeVideo, seconds: Float) {
        scope.launch { runCatching { repository.markWatched(video, seconds) } }
    }

    suspend fun startPosition(videoId: String): Float = runCatching { repository.lastPosition(videoId) }.getOrDefault(0f)
}

// ---------------- Local media ----------------

class LocalMediaScreenState(
    private val scope: CoroutineScope,
    private val repository: LocalMediaRepository,
) {
    val folders: StateFlow<List<LocalFolder>?> = repository.folders.stateIn(scope, SharingStarted.Eagerly, null)

    private val _folder = MutableStateFlow<LocalFolder?>(null)
    val folder: StateFlow<LocalFolder?> = _folder.asStateFlow()

    private val _items = MutableStateFlow<UiState<List<LocalMediaItem>>>(UiState.Loading)
    val items: StateFlow<UiState<List<LocalMediaItem>>> = _items.asStateFlow()

    private val _video = MutableStateFlow<LocalMediaItem?>(null)
    val playingVideo: StateFlow<LocalMediaItem?> = _video.asStateFlow()

    private var job: Job? = null

    fun open(folder: LocalFolder) {
        _folder.value = folder
        load(folder)
    }

    fun retry() {
        _folder.value?.let(::load)
    }

    fun back() {
        if (_video.value != null) {
            _video.value = null
            return
        }
        job?.cancel()
        _folder.value = null
        _items.value = UiState.Loading
    }

    fun playVideo(item: LocalMediaItem) {
        _video.value = item
    }

    fun closeVideo() {
        _video.value = null
    }

    fun savePosition(uri: String, positionMs: Long) {
        scope.launch { runCatching { repository.savePosition(uri, positionMs) } }
    }

    suspend fun lastPosition(uri: String): Long = runCatching { repository.lastPosition(uri) }.getOrDefault(0L)

    private fun load(folder: LocalFolder) {
        job?.cancel()
        job = scope.launch {
            _items.value = UiState.Loading
            _items.value = repository.items(folder.uri).toUiState()
        }
    }
}

// ---------------- Spotify ----------------

/**
 * Keyless "now playing" of other apps (Spotify or any other player) through the system MediaSessionManager, once the
 * user grants notification access on the phone. One instance per car UI, shared by Home and the Spotify tab, so the
 * platform session listener is registered once. Null [controller] → access null, nothing playing.
 */
class ExternalMediaState(
    private val scope: CoroutineScope,
    private val controller: ExternalMediaController?,
) {
    val access: StateFlow<MediaSessionAccess?> =
        (controller?.access ?: flowOf(null)).stateIn(scope, SharingStarted.Eagerly, null)
    val playback: StateFlow<ExternalPlayback?> =
        (controller?.nowPlaying ?: flowOf(null)).stateIn(scope, SharingStarted.Eagerly, null)

    fun refreshAccess() { controller?.refreshAccess() }
    fun playPause() { scope.launch { runCatching { controller?.playPause() } } }
    fun next() { scope.launch { runCatching { controller?.skipNext() } } }
    fun previous() { scope.launch { runCatching { controller?.skipPrevious() } } }
    suspend fun artwork(): ByteArray? = runCatching { controller?.artwork() }.getOrNull()

    private val artLock = Mutex()
    @Volatile private var artCache: Pair<String, ImageBitmap>? = null

    /** Artwork already decoded for [key], if any (no work; lets a screen start with the image instead of a placeholder). */
    fun cachedArtwork(key: String): ImageBitmap? = artCache?.takeIf { it.first == key }?.second

    /**
     * The session's artwork for [key] (`ExternalPlayback.artworkKey`), fetched and decoded once per key and
     * downsampled to at most [maxPx] on a background thread; later calls (returning to Home, the Spotify tab) reuse it.
     */
    suspend fun artworkBitmap(key: String, maxPx: Int = ArtworkMaxPx): ImageBitmap? = artLock.withLock {
        cachedArtwork(key)?.let { return@withLock it }
        val bytes = artwork() ?: return@withLock null
        val image = withContext(Dispatchers.Default) { decodeArtwork(bytes, maxPx) } ?: return@withLock null
        artCache = key to image
        image
    }
}

/** Largest edge of decoded session artwork: the biggest car hero art is ~280 dp. */
internal const val ArtworkMaxPx = 384

/** Decodes [bytes] downsampled so that the longer edge is at most about [maxPx]; null when not an image. */
internal fun decodeArtwork(bytes: ByteArray, maxPx: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest <= 0) return@runCatching null
    var sample = 1
    while (longest / (sample * 2) >= maxPx) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
    val edge = maxOf(bitmap.width, bitmap.height)
    val scaled = if (edge > maxPx) {
        val k = maxPx.toFloat() / edge
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * k).toInt().coerceAtLeast(1), (bitmap.height * k).toInt().coerceAtLeast(1), true)
    } else {
        bitmap
    }
    scaled.prepareToDraw()
    scaled.asImageBitmap()
}.getOrNull()

class SpotifyScreenState(
    private val scope: CoroutineScope,
    private val controller: SpotifyController,
    external: ExternalMediaController? = null,
    /** Shared keyless session state; by default a private one over [external]. */
    private val externalState: ExternalMediaState = ExternalMediaState(scope, external),
) {
    /**
     * Keyless path (no Spotify client id): the phone's active media session of Spotify or another player, read via the
     * system MediaSessionManager once the user grants notification access. Null when no controller is wired.
     */
    val externalAccess: StateFlow<MediaSessionAccess?> get() = externalState.access
    val externalPlayback: StateFlow<ExternalPlayback?> get() = externalState.playback

    fun refreshExternalAccess() = externalState.refreshAccess()
    fun externalPlayPause() = externalState.playPause()
    fun externalNext() = externalState.next()
    fun externalPrevious() = externalState.previous()
    suspend fun externalArtwork(): ByteArray? = externalState.artwork()
    fun cachedExternalArtwork(key: String): ImageBitmap? = externalState.cachedArtwork(key)
    suspend fun externalArtworkBitmap(key: String): ImageBitmap? = externalState.artworkBitmap(key)

    /** Null until the controller reports its first state. */
    val connection: StateFlow<SpotifyConnectionState?> = controller.connectionState.stateIn(scope, SharingStarted.Eagerly, null)
    val player: StateFlow<SpotifyPlayerState?> = controller.playerState.stateIn(scope, SharingStarted.Eagerly, null)

    /** Package of the official Spotify app (to open it on the phone). */
    val spotifyPackage: String get() = controller.spotifyPackage

    private val _connectError = MutableStateFlow<AppError?>(null)
    val connectError: StateFlow<AppError?> = _connectError.asStateFlow()

    private val _stack = MutableStateFlow<List<SpotifyContentItem>>(emptyList())
    /** Browse path; empty = recommended root. */
    val browseStack: StateFlow<List<SpotifyContentItem>> = _stack.asStateFlow()

    private val _content = MutableStateFlow<UiState<List<SpotifyContentItem>>?>(null)
    val content: StateFlow<UiState<List<SpotifyContentItem>>?> = _content.asStateFlow()

    private var contentJob: Job? = null

    init {
        scope.launch {
            connection.collect { state ->
                if (state == SpotifyConnectionState.CONNECTED && _content.value == null) loadContent()
            }
        }
    }

    fun connect() {
        scope.launch {
            _connectError.value = null
            val result = controller.connect()
            if (result is DataResult.Error) _connectError.value = result.error
        }
    }

    fun open(item: SpotifyContentItem) {
        when {
            item.hasChildren -> {
                _stack.value = _stack.value + item
                loadContent()
            }
            item.playable -> scope.launch { controller.play(item.uri) }
        }
    }

    fun back(): Boolean {
        if (_stack.value.isEmpty()) return false
        _stack.value = _stack.value.dropLast(1)
        loadContent()
        return true
    }

    fun retryContent() = loadContent()

    fun playPause() {
        val paused = player.value?.isPaused ?: true
        scope.launch { if (paused) controller.resume() else controller.pause() }
    }

    fun next() { scope.launch { controller.skipNext() } }
    fun previous() { scope.launch { controller.skipPrevious() } }
    fun seekTo(ms: Long) { scope.launch { controller.seekTo(ms) } }
    fun toggleShuffle() { scope.launch { controller.toggleShuffle() } }
    fun toggleRepeat() { scope.launch { controller.toggleRepeat() } }
    fun toggleSaved() {
        val p = player.value ?: return
        val track = p.track ?: return
        scope.launch { controller.setSaved(track.uri, !(p.isSaved ?: false)) }
    }

    suspend fun image(imageUri: String): ByteArray? = runCatching { controller.loadImage(imageUri) }.getOrNull()

    private fun loadContent() {
        contentJob?.cancel()
        contentJob = scope.launch {
            _content.value = UiState.Loading
            val parent = _stack.value.lastOrNull()
            _content.value = (if (parent == null) controller.recommendedRoot() else controller.children(parent)).toUiState()
        }
    }
}
