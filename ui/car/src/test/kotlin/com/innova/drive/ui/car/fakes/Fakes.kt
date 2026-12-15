package com.innova.drive.ui.car.fakes

import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.design.components.RepeatState
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.car.CarUiDeps
import com.innova.drive.ui.car.CarUiLocationSource
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.PlaybackUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

// Test-only fakes. Nothing here may be referenced from the main source set.

class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    val state = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = state
    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        state.value = transform(state.value)
    }
}

class FakeSafetyController(initial: SafetyState = SafetyStates.moving) : SafetyController {
    val mutable = MutableStateFlow(initial)
    override val state: StateFlow<SafetyState> = mutable
    override fun onCarConnectionChanged(connected: Boolean) = Unit
    override fun onCarSpeed(metersPerSecond: Float?) = Unit
    override fun onCarSpeedUnavailable() = Unit
}

object SafetyStates {
    val moving = SafetyState(MotionState.MOVING, carConnected = true, carSpeedAvailable = true, lastCarSpeedKmh = 48f, lastGpsSpeedKmh = 47f)
    val stopped = SafetyState(MotionState.STOPPED, carConnected = true, carSpeedAvailable = true, lastCarSpeedKmh = 0f, lastGpsSpeedKmh = 0f)
    val noSpeed = SafetyState(MotionState.UNKNOWN, carConnected = true, carSpeedAvailable = false, lastCarSpeedKmh = null, lastGpsSpeedKmh = 0f)
    val parked = SafetyState(MotionState.PARKED, carConnected = true, carSpeedAvailable = true, lastCarSpeedKmh = 0f, lastGpsSpeedKmh = 0f)
}

class FakeLocation(var point: GeoPoint? = TestData.here) : CarUiLocationSource {
    override suspend fun current(): GeoPoint? = point
    override val updates: Flow<GeoPoint?> = MutableStateFlow(point)
}

class FakeFuelRepository(var result: DataResult<List<FuelStation>> = DataResult.Success(TestData.stations, TestData.provenance)) : FuelRepository {
    val queries = mutableListOf<FuelQuery>()
    override suspend fun nearbyStations(query: FuelQuery, forceRefresh: Boolean): DataResult<List<FuelStation>> {
        queries += query
        return result
    }
}

class FakeWeatherRepository(var result: DataResult<WeatherReport> = DataResult.Success(TestData.weather, TestData.provenance)) : WeatherRepository {
    override suspend fun weather(at: GeoPoint, forceRefresh: Boolean) = result
}

class FakeTrafficRepository(var result: DataResult<TrafficSummary> = DataResult.Error(AppError.MissingApiKey(com.innova.drive.core.model.ApiService.TOMTOM_TRAFFIC))) : TrafficRepository {
    override suspend fun summary(center: GeoPoint, radiusMeters: Int, forceRefresh: Boolean) = result
}

class FakePlacesRepository(var result: DataResult<List<Place>> = DataResult.Success(TestData.places, TestData.provenance)) : PlacesRepository {
    override suspend fun nearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int, forceRefresh: Boolean) = result
}

class FakeTripRepository(
    trip: TripStats? = TestData.trip,
    parked: ParkedLocation? = null,
    past: List<TripStats> = emptyList(),
    private val tracks: Map<Long, List<com.innova.drive.core.model.TrackPoint>> = emptyMap(),
) : TripRepository {
    val active = MutableStateFlow(trip)
    val parkedFlow = MutableStateFlow(parked)
    override val activeTrip: Flow<TripStats?> = active
    override val history: Flow<List<TripStats>> = MutableStateFlow(past)
    override suspend fun track(tripId: Long) = tracks[tripId].orEmpty()
    override val lastParkedLocation: Flow<ParkedLocation?> = parkedFlow
    override suspend fun startTrip() = Unit
    override suspend fun stopTrip() = Unit
    override suspend fun saveParkedLocation(location: GeoPoint, note: String?) {
        parkedFlow.value = ParkedLocation(location, TestData.now, note)
    }
    override suspend fun deleteHistory() = Unit
}

class FakeRadioRepository(
    var stationsResult: DataResult<List<RadioStation>> = DataResult.Success(TestData.radioStations, TestData.provenance),
) : RadioRepository {
    val favs = MutableStateFlow<List<RadioStation>>(emptyList())
    val recentList = MutableStateFlow<List<RadioStation>>(emptyList())
    val played = mutableListOf<String>()
    val searched = mutableListOf<String>()
    override suspend fun stations(category: RadioCategory, limit: Int, forceRefresh: Boolean) = stationsResult
    override suspend fun search(query: String, limit: Int): DataResult<List<RadioStation>> {
        searched += query
        return stationsResult
    }
    override val favorites: Flow<List<RadioStation>> = favs
    override val recents: Flow<List<RadioStation>> = recentList
    override suspend fun setFavorite(station: RadioStation, favorite: Boolean) {
        favs.value = if (favorite) favs.value + station else favs.value.filterNot { it.id == station.id }
    }
    override suspend fun markPlayed(station: RadioStation) {
        played += station.id
    }
    override suspend fun reportClick(stationId: String) = Unit
}

class FakeTvRepository(
    playlists: List<Playlist> = listOf(TestData.playlist),
    private val channelList: List<TvChannel> = TestData.channels,
    /** Result of the built-in community list download; null = success. */
    var defaultResult: AppError? = null,
) : TvRepository {
    override val playlists: Flow<List<Playlist>> = MutableStateFlow(playlists)
    var ensureCalls = 0
    override suspend fun ensureDefaultSources(): AppError? {
        ensureCalls++
        return defaultResult
    }
    override val defaultSourceEnabled: Flow<Boolean> = MutableStateFlow(true)
    private val all = MutableStateFlow(channelList)
    override fun channels(group: ChannelGroup?, query: String?): Flow<List<TvChannel>> =
        all.map { list -> list.filter { group == null || it.group == group } }
    override val favorites: Flow<List<TvChannel>> = all.map { list -> list.filter { it.isFavorite } }
    override suspend fun importPlaylist(name: String, uri: String, epgUrl: String?) = DataResult.Error<Playlist>(AppError.Unsupported("test"))
    override suspend fun refreshPlaylist(id: Long) = DataResult.Error<Playlist>(AppError.Unsupported("test"))
    override suspend fun deletePlaylist(id: Long) = Unit
    override suspend fun setFavorite(channelId: String, favorite: Boolean) {
        all.value = all.value.map { if (it.id == channelId) it.copy(isFavorite = favorite) else it }
    }
    override suspend fun nowNext(channel: TvChannel): Pair<EpgProgram?, EpgProgram?> = TestData.nowNext(channel)
    override suspend fun refreshEpg(playlistId: Long) = DataResult.Success(0, TestData.provenance)
}

class FakeYouTubeRepository(
    var searchResult: DataResult<Pair<List<YouTubeVideo>, String?>> = DataResult.Error(AppError.MissingApiKey(com.innova.drive.core.model.ApiService.YOUTUBE_DATA)),
    /** Optional API key set (in-app search). Existing tests assume the keyed UI. */
    var hasKey: Boolean = true,
    subscribed: List<YouTubeChannel> = emptyList(),
    var feedResult: DataResult<List<YouTubeVideo>> = DataResult.Success(emptyList(), TestData.provenance),
) : YouTubeRepository {
    override suspend fun searchVideos(query: String, liveOnly: Boolean, pageToken: String?) = searchResult
    override suspend fun searchChannels(query: String) = DataResult.Success(emptyList<YouTubeChannel>(), TestData.provenance)
    override suspend fun channelVideos(channelId: String) = DataResult.Success(emptyList<YouTubeVideo>(), TestData.provenance)
    override val recents: Flow<List<YouTubeVideo>> = MutableStateFlow(emptyList())
    override val favorites: Flow<List<YouTubeVideo>> = MutableStateFlow(emptyList())
    override suspend fun markWatched(video: YouTubeVideo, positionSeconds: Float) = Unit
    override suspend fun setFavorite(video: YouTubeVideo, favorite: Boolean) = Unit
    override suspend fun lastPosition(videoId: String) = 0f
    override suspend fun hasApiKey() = hasKey
    override val subscriptions: Flow<List<YouTubeChannel>> = MutableStateFlow(subscribed)
    var feedCalls = 0
    override suspend fun subscriptionFeed(forceRefresh: Boolean): DataResult<List<YouTubeVideo>> {
        feedCalls++
        return feedResult
    }
}

class FakeLocalMediaRepository(folders: List<LocalFolder> = emptyList()) : LocalMediaRepository {
    override val folders: Flow<List<LocalFolder>> = MutableStateFlow(folders)
    override suspend fun addFolder(treeUri: String) = DataResult.Error<LocalFolder>(AppError.Unsupported("test"))
    override suspend fun removeFolder(treeUri: String) = Unit
    override suspend fun items(folderUri: String, kind: LocalMediaKind?) = DataResult.Success(
        listOf(LocalMediaItem("content://test/1", "Test Parça 1", "Test Sanatçı", null, 200_000, LocalMediaKind.AUDIO, folderUri, "audio/mpeg")),
        TestData.provenance,
    )
    override suspend fun rescan() = DataResult.Success(0, TestData.provenance)
    override suspend fun savePosition(uri: String, positionMs: Long) = Unit
    override suspend fun lastPosition(uri: String) = 0L
    override suspend fun folderOf(itemUri: String): LocalFolder? = null
}

class FakeSpotifyController(initial: SpotifyConnectionState = SpotifyConnectionState.DISCONNECTED) : SpotifyController {
    val connection = MutableStateFlow(initial)
    val player = MutableStateFlow<SpotifyPlayerState?>(null)
    var connectResult: DataResult<Unit> = DataResult.Success(Unit, TestData.provenance)
    var rootResult: DataResult<List<SpotifyContentItem>> = DataResult.Success(emptyList(), TestData.provenance)
    val playedUris = mutableListOf<String>()
    override val connectionState: Flow<SpotifyConnectionState> = connection
    override val playerState: Flow<SpotifyPlayerState?> = player
    override suspend fun connect(): DataResult<Unit> = connectResult
    override fun disconnect() = Unit
    override suspend fun play(uri: String) {
        playedUris += uri
    }
    override suspend fun resume() = Unit
    override suspend fun pause() = Unit
    override suspend fun skipNext() = Unit
    override suspend fun skipPrevious() = Unit
    override suspend fun seekTo(positionMs: Long) = Unit
    override suspend fun toggleShuffle() = Unit
    override suspend fun toggleRepeat() = Unit
    override suspend fun setSaved(trackUri: String, saved: Boolean) = Unit
    override suspend fun recommendedRoot() = rootResult
    override suspend fun children(item: SpotifyContentItem) = rootResult
    override suspend fun loadImage(imageUri: String): ByteArray? = null
}

class FakePlayback(initial: PlaybackUiState = PlaybackUiState(connected = true)) : CarPlayback {
    val mutable = MutableStateFlow(initial)
    override val state: StateFlow<PlaybackUiState> = mutable
    val commands = mutableListOf<String>()
    override fun playRadio(station: RadioStation, queue: List<RadioStation>) { commands += "radio:${station.id}" }
    override fun playLocal(items: List<LocalMediaItem>, startIndex: Int) { commands += "local:$startIndex" }
    override fun togglePlayPause() { commands += "toggle" }
    override fun pause() { commands += "pause" }
    override fun next() { commands += "next" }
    override fun previous() { commands += "previous" }
    override fun seekTo(positionMs: Long) { commands += "seek:$positionMs" }
    override fun toggleShuffle() { commands += "shuffle" }
    override fun cycleRepeat() { commands += "repeat" }
    override fun release() { commands += "release" }
}

class FakeFavorites(initial: List<FavoriteLocation> = emptyList()) : FavoriteLocationRepository {
    override val favorites = MutableStateFlow(initial)
    override suspend fun save(kind: FavoriteKind, location: GeoPoint, address: String?) {
        favorites.value = favorites.value.filterNot { it.kind == kind } + FavoriteLocation(kind.ordinal.toLong(), kind, kind.name, location, address)
    }
    override suspend fun remove(kind: FavoriteKind) {
        favorites.value = favorites.value.filterNot { it.kind == kind }
    }
}

fun fakeDeps(
    settings: FakeSettingsRepository = FakeSettingsRepository(),
    safety: FakeSafetyController = FakeSafetyController(),
    fuel: FakeFuelRepository = FakeFuelRepository(),
    weather: FakeWeatherRepository = FakeWeatherRepository(),
    traffic: FakeTrafficRepository = FakeTrafficRepository(),
    places: FakePlacesRepository = FakePlacesRepository(),
    trip: FakeTripRepository = FakeTripRepository(),
    radio: FakeRadioRepository = FakeRadioRepository(),
    tv: FakeTvRepository = FakeTvRepository(),
    youtube: FakeYouTubeRepository = FakeYouTubeRepository(),
    spotify: FakeSpotifyController = FakeSpotifyController(),
    local: FakeLocalMediaRepository = FakeLocalMediaRepository(),
    location: FakeLocation = FakeLocation(),
    network: NetworkStatus = NetworkStatus(online = true, metered = true),
    favorites: FakeFavorites = FakeFavorites(),
    external: FakeExternalMedia = FakeExternalMedia(),
    pharmacy: FakePharmacyRepository = FakePharmacyRepository(),
    earthquakes: FakeEarthquakeRepository = FakeEarthquakeRepository(),
    speedLimit: FakeSpeedLimitRepository = FakeSpeedLimitRepository(),
    bookmarks: com.innova.drive.ui.car.state.BookmarkStore = com.innova.drive.ui.car.state.InMemoryBookmarkStore(),
    navigation: com.innova.drive.core.model.NavigationRepository? = null,
    navSession: com.innova.drive.core.model.NavigationSession? = null,
    placeSearch: com.innova.drive.core.model.PlaceSearchRepository? = null,
    secrets: com.innova.drive.core.model.SecretStore? = null,
    savedPlaces: com.innova.drive.core.model.SavedPlacesRepository? = null,
) = CarUiDeps(
    settings = settings, safety = safety, fuel = fuel, weather = weather, traffic = traffic, places = places,
    trip = trip, radio = radio, tv = tv, youtube = youtube, spotify = spotify, localMedia = local,
    location = location, network = MutableStateFlow(network), favorites = favorites, externalMedia = external,
    pharmacy = pharmacy, earthquakes = earthquakes, speedLimit = speedLimit, bookmarks = bookmarks,
    navigation = navigation, navSession = navSession, placeSearch = placeSearch, secrets = secrets, savedPlaces = savedPlaces,
)

class FakeExternalMedia(
    access: MediaSessionAccess = MediaSessionAccess.NOT_GRANTED,
    playback: ExternalPlayback? = null,
) : ExternalMediaController {
    override val access = MutableStateFlow(access)
    override val nowPlaying = MutableStateFlow(playback)
    override val listenerComponent: String? = null
    val commands = mutableListOf<String>()
    override fun refreshAccess() { commands += "refresh" }
    override suspend fun artwork(): ByteArray? = null
    override suspend fun playPause() { commands += "playPause" }
    override suspend fun skipNext() { commands += "next" }
    override suspend fun skipPrevious() { commands += "previous" }
}

/** Playing-state sample for screenshots. */
fun samplePlaying(): PlaybackUiState = PlaybackUiState(
    connected = true,
    mediaId = "local:item:content://test/1",
    title = TestData.TRACK_TITLE,
    subtitle = TestData.TRACK_ARTIST,
    album = TestData.TRACK_ALBUM,
    isPlaying = true,
    positionMs = 134_000,
    durationMs = 267_000,
    repeat = RepeatState.ALL,
    canSkipNext = true,
    canSkipPrevious = true,
)
