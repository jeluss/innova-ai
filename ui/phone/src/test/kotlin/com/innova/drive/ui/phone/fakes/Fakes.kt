package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.TvRepository
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.car.playback.CarPlayback
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.OnboardingStepStore
import com.innova.drive.ui.phone.platform.PhoneEnvironment
import com.innova.drive.ui.phone.platform.PhonePermission
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

// TEST-ONLY fakes. Nothing here is referenced from the main source set.

class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    val state = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = state
    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        state.value = transform(state.value)
    }
}

class FakeSecretStore(initial: Map<SecretKey, String> = emptyMap()) : SecretStore {
    val values = MutableStateFlow(initial)
    val reads = mutableListOf<SecretKey>()
    override suspend fun get(key: SecretKey): String? {
        reads += key
        return values.value[key]
    }
    override suspend fun put(key: SecretKey, value: String?) {
        values.value = if (value == null) values.value - key else values.value + (key to value)
    }
    override fun observeConfigured(): Flow<Set<SecretKey>> = values.map { it.keys }
}

class FakeSafetyController(initial: SafetyState = SafetyStates.disconnected) : SafetyController {
    val mutable = MutableStateFlow(initial)
    override val state: StateFlow<SafetyState> = mutable
    override fun onCarConnectionChanged(connected: Boolean) = Unit
    override fun onCarSpeed(metersPerSecond: Float?) = Unit
    override fun onCarSpeedUnavailable() = Unit
    override fun confirmParked(): Boolean = false
}

object SafetyStates {
    val disconnected = SafetyState(MotionState.UNKNOWN, carConnected = false, carSpeedAvailable = false, lastCarSpeedKmh = null, lastGpsSpeedKmh = null, userConfirmedParked = false)
    val moving = SafetyState(MotionState.MOVING, carConnected = true, carSpeedAvailable = true, lastCarSpeedKmh = 48f, lastGpsSpeedKmh = 47f, userConfirmedParked = false)
    val connectedStopped = SafetyState(MotionState.STOPPED_UNCONFIRMED, carConnected = true, carSpeedAvailable = true, lastCarSpeedKmh = 0f, lastGpsSpeedKmh = 0f, userConfirmedParked = false)
}

class FakeSpotifyController(initial: SpotifyConnectionState = SpotifyConnectionState.NOT_CONFIGURED) : SpotifyController {
    val connection = MutableStateFlow(initial)
    val player = MutableStateFlow<SpotifyPlayerState?>(null)
    var connectResult: DataResult<Unit> = DataResult.Success(Unit, TestData.provenance)
    var connectCalls = 0
    var disconnectCalls = 0
    override val connectionState: Flow<SpotifyConnectionState> = connection
    override val playerState: Flow<SpotifyPlayerState?> = player
    override suspend fun connect(): DataResult<Unit> {
        connectCalls++
        if (connectResult is DataResult.Success) connection.value = SpotifyConnectionState.CONNECTED
        return connectResult
    }
    override fun disconnect() { disconnectCalls++ }
    override suspend fun play(uri: String) = Unit
    override suspend fun resume() = Unit
    override suspend fun pause() = Unit
    override suspend fun skipNext() = Unit
    override suspend fun skipPrevious() = Unit
    override suspend fun seekTo(positionMs: Long) = Unit
    override suspend fun toggleShuffle() = Unit
    override suspend fun toggleRepeat() = Unit
    override suspend fun setSaved(trackUri: String, saved: Boolean) = Unit
    override suspend fun recommendedRoot() = DataResult.Success(emptyList<SpotifyContentItem>(), TestData.provenance)
    override suspend fun children(item: SpotifyContentItem) = DataResult.Success(emptyList<SpotifyContentItem>(), TestData.provenance)
    override suspend fun loadImage(imageUri: String): ByteArray? = null
}

class FakeEnvironment(
    var apps: Map<String, InstalledApp> = emptyMap(),
    var granted: Set<PhonePermission> = emptySet(),
    override val sdkInt: Int = 35,
    var location: GeoPoint? = TestData.here,
    network: NetworkStatus = NetworkStatus(online = true, metered = false),
    var installer: String? = null,
    var locationServiceOn: Boolean? = true,
    var notificationsOn: Boolean? = null,
    var carSurface: com.innova.drive.ui.phone.diagnostics.CarSurfaceMetrics? = null,
) : PhoneEnvironment {
    override fun carSurfaceMetrics() = carSurface
    override val appVersion: String = "1.0.0-test"
    override val androidRelease: String = "15"
    override val deviceModel: String = "Test Cihazı"
    override val network: StateFlow<NetworkStatus> = MutableStateFlow(network)
    val appliedLanguages = mutableListOf<String>()
    var locationCalls = 0
    override fun installedApp(packageName: String): InstalledApp? = apps[packageName]
    override fun installerPackage(): String? = installer
    override fun isLocationServiceEnabled(): Boolean? = locationServiceOn
    override fun notificationsEnabled(): Boolean = notificationsOn ?: isGranted(PhonePermission.NOTIFICATIONS)
    override fun isGranted(permission: PhonePermission): Boolean = !applies(permission) || permission in granted
    override suspend fun currentLocation(): GeoPoint? {
        locationCalls++
        return location
    }
    override fun applyLanguage(languageTag: String): Boolean {
        appliedLanguages += languageTag
        return true
    }
}

class FakeStepStore(var step: Int = 0) : OnboardingStepStore {
    override fun load(): Int = step
    override fun save(step: Int) { this.step = step }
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

class FakeTripRepository(history: List<TripStats> = TestData.trips, parked: ParkedLocation? = TestData.parked) : TripRepository {
    val historyFlow = MutableStateFlow(history)
    val active = MutableStateFlow<TripStats?>(null)
    val parkedFlow = MutableStateFlow(parked)
    var deleteCalls = 0
    override val activeTrip: Flow<TripStats?> = active
    override val history: Flow<List<TripStats>> = historyFlow
    override val lastParkedLocation: Flow<ParkedLocation?> = parkedFlow
    override suspend fun startTrip() = Unit
    override suspend fun stopTrip() = Unit
    override suspend fun saveParkedLocation(location: GeoPoint, note: String?) = Unit
    override suspend fun deleteHistory() {
        deleteCalls++
        historyFlow.value = emptyList()
    }
}

class FakeRadioRepository(favorites: List<RadioStation> = TestData.radioFavorites) : RadioRepository {
    val favs = MutableStateFlow(favorites)
    override suspend fun stations(category: RadioCategory, limit: Int, forceRefresh: Boolean) = DataResult.Success(emptyList<RadioStation>(), TestData.provenance)
    override suspend fun search(query: String, limit: Int) = DataResult.Success(emptyList<RadioStation>(), TestData.provenance)
    override val favorites: Flow<List<RadioStation>> = favs
    override val recents: Flow<List<RadioStation>> = MutableStateFlow(emptyList())
    override suspend fun setFavorite(station: RadioStation, favorite: Boolean) {
        favs.value = if (favorite) favs.value + station else favs.value.filterNot { it.id == station.id }
    }
    override suspend fun markPlayed(station: RadioStation) = Unit
    override suspend fun reportClick(stationId: String) = Unit
}

class FakeTvRepository(playlists: List<Playlist> = TestData.playlists, private val channelList: List<TvChannel> = emptyList()) : TvRepository {
    val playlistFlow = MutableStateFlow(playlists)
    val imports = mutableListOf<Triple<String, String, String?>>()
    val deleted = mutableListOf<Long>()
    var importResult: DataResult<Playlist>? = null
    override val playlists: Flow<List<Playlist>> = playlistFlow
    override fun channels(group: ChannelGroup?, query: String?): Flow<List<TvChannel>> = MutableStateFlow(channelList)
    override val favorites: Flow<List<TvChannel>> = MutableStateFlow(channelList.filter { it.isFavorite })
    override suspend fun importPlaylist(name: String, uri: String, epgUrl: String?): DataResult<Playlist> {
        imports += Triple(name, uri, epgUrl)
        val r = importResult ?: DataResult.Success(Playlist(99, name, uri, 12, TestData.now, epgUrl), TestData.provenance)
        if (r is DataResult.Success) playlistFlow.value = playlistFlow.value + r.data
        return r
    }
    override suspend fun refreshPlaylist(id: Long): DataResult<Playlist> =
        playlistFlow.value.firstOrNull { it.id == id }?.let { DataResult.Success(it, TestData.provenance) } ?: DataResult.Error(AppError.NoData)
    override suspend fun deletePlaylist(id: Long) {
        deleted += id
        playlistFlow.value = playlistFlow.value.filterNot { it.id == id }
    }
    override suspend fun setFavorite(channelId: String, favorite: Boolean) = Unit
    override suspend fun nowNext(channel: TvChannel): Pair<EpgProgram?, EpgProgram?> = null to null
    override suspend fun refreshEpg(playlistId: Long) = DataResult.Success(240, TestData.provenance)

    // Built-in community list.
    val defaultEnabledFlow = MutableStateFlow(true)
    var defaultResult: AppError? = null
    var ensureCalls = 0
    val defaultToggles = mutableListOf<Boolean>()
    override val defaultSourceEnabled: Flow<Boolean> = defaultEnabledFlow
    override suspend fun ensureDefaultSources(): AppError? {
        ensureCalls++
        return defaultResult
    }
    override suspend fun setDefaultSourceEnabled(enabled: Boolean): AppError? {
        defaultToggles += enabled
        if (defaultResult == null) defaultEnabledFlow.value = enabled
        return defaultResult
    }
}

class FakeLocalMediaRepository(folders: List<LocalFolder> = TestData.folders) : LocalMediaRepository {
    val folderFlow = MutableStateFlow(folders)
    val removed = mutableListOf<String>()
    override val folders: Flow<List<LocalFolder>> = folderFlow
    override suspend fun addFolder(treeUri: String): DataResult<LocalFolder> {
        val f = LocalFolder(treeUri, "Test klasörü", 7)
        folderFlow.value = folderFlow.value + f
        return DataResult.Success(f, TestData.provenance)
    }
    override suspend fun removeFolder(treeUri: String) {
        removed += treeUri
        folderFlow.value = folderFlow.value.filterNot { it.uri == treeUri }
    }
    override suspend fun items(folderUri: String, kind: LocalMediaKind?) = DataResult.Success(emptyList<LocalMediaItem>(), TestData.provenance)
    override suspend fun folderOf(itemUri: String): LocalFolder? = null
    override suspend fun rescan() = DataResult.Success(42, TestData.provenance)
    override suspend fun savePosition(uri: String, positionMs: Long) = Unit
    override suspend fun lastPosition(uri: String) = 0L
}

class FakeYouTubeRepository(
    var hasKey: Boolean = false,
    subscribed: List<YouTubeChannel> = emptyList(),
) : YouTubeRepository {
    val subscriptionFlow = MutableStateFlow(subscribed)
    override val subscriptions: Flow<List<YouTubeChannel>> = subscriptionFlow
    var feedResult: DataResult<List<YouTubeVideo>> = DataResult.Success(emptyList(), TestData.provenance)
    var feedCalls = 0
    var linkResult: DataResult<YouTubeVideo>? = null
    var addResult: DataResult<YouTubeChannel>? = null
    val linkInputs = mutableListOf<String>()
    override suspend fun hasApiKey() = hasKey
    override suspend fun subscriptionFeed(forceRefresh: Boolean): DataResult<List<YouTubeVideo>> {
        feedCalls++
        return feedResult
    }
    override suspend fun videoFromLink(input: String): DataResult<YouTubeVideo> {
        linkInputs += input
        return linkResult ?: DataResult.Error(AppError.NoData)
    }
    override suspend fun addSubscription(input: String): DataResult<YouTubeChannel> {
        val r = addResult ?: DataResult.Error(AppError.NoData)
        if (r is DataResult.Success) subscriptionFlow.value = subscriptionFlow.value + r.data
        return r
    }
    override suspend fun removeSubscription(channelId: String) {
        subscriptionFlow.value = subscriptionFlow.value.filterNot { it.channelId == channelId }
    }

    override suspend fun searchVideos(query: String, liveOnly: Boolean, pageToken: String?) =
        DataResult.Error<Pair<List<YouTubeVideo>, String?>>(AppError.MissingApiKey(com.innova.drive.core.model.ApiService.YOUTUBE_DATA))
    override suspend fun searchChannels(query: String) = DataResult.Success(emptyList<YouTubeChannel>(), TestData.provenance)
    override suspend fun channelVideos(channelId: String) = DataResult.Success(emptyList<YouTubeVideo>(), TestData.provenance)
    override val recents: Flow<List<YouTubeVideo>> = MutableStateFlow(emptyList())
    override val favorites: Flow<List<YouTubeVideo>> = MutableStateFlow(emptyList())
    override suspend fun markWatched(video: YouTubeVideo, positionSeconds: Float) = Unit
    override suspend fun setFavorite(video: YouTubeVideo, favorite: Boolean) = Unit
    override suspend fun lastPosition(videoId: String) = 0f
}

class FakePlayback(initial: PlaybackUiState = PlaybackUiState(connected = true)) : CarPlayback {
    val mutable = MutableStateFlow(initial)
    override val state: StateFlow<PlaybackUiState> = mutable
    val commands = mutableListOf<String>()
    override fun playRadio(station: RadioStation, queue: List<RadioStation>) { commands += "radio" }
    override fun playLocal(items: List<LocalMediaItem>, startIndex: Int) { commands += "local" }
    override fun togglePlayPause() { commands += "toggle" }
    override fun pause() { commands += "pause" }
    override fun next() { commands += "next" }
    override fun previous() { commands += "previous" }
    override fun seekTo(positionMs: Long) { commands += "seek" }
    override fun toggleShuffle() { commands += "shuffle" }
    override fun cycleRepeat() { commands += "repeat" }
    override fun release() { commands += "release" }
}
