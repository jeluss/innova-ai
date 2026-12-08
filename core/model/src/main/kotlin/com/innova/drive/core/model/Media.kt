package com.innova.drive.core.model

import java.time.Instant
import kotlinx.coroutines.flow.Flow

// ---------- Radio ----------

data class RadioStation(
    /** Radio Browser stationuuid or user-defined id. */
    val id: String,
    val name: String,
    val streamUrl: String,
    val homepage: String?,
    val faviconUrl: String?,
    val countryCode: String?,
    val language: String?,
    val tags: List<String>,
    val codec: String?,
    val bitrateKbps: Int?,
    /** Result of Radio Browser's last health check; false = known broken. */
    val lastCheckOk: Boolean,
    /** Optional container hint, e.g. "application/x-mpegURL" for HLS links not ending in .m3u8 (Radio Browser `hls` flag). */
    val mimeTypeHint: String? = null,
)

enum class RadioCategory(val tag: String?) {
    POPULAR_TR(null), POP("pop"), ROCK("rock"), NEWS("news"), TURKISH("turkish"), FOREIGN(null), CLASSICAL("classical"), JAZZ("jazz")
}

interface RadioRepository {
    suspend fun stations(category: RadioCategory, limit: Int = 50, forceRefresh: Boolean = false): DataResult<List<RadioStation>>
    suspend fun search(query: String, limit: Int = 50): DataResult<List<RadioStation>>
    val favorites: Flow<List<RadioStation>>
    val recents: Flow<List<RadioStation>>
    suspend fun setFavorite(station: RadioStation, favorite: Boolean)
    suspend fun markPlayed(station: RadioStation)
    /** Reports a click to Radio Browser (their API etiquette) — optional, best effort. */
    suspend fun reportClick(stationId: String)
}

// ---------- Live TV / IPTV ----------

enum class ChannelGroup { NEWS, SPORTS, MUSIC, GENERAL, KIDS, DOCUMENTARY, OTHER }

data class TvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String?,
    val group: ChannelGroup,
    val groupTitle: String?,
    /** tvg-id used to match XMLTV EPG. */
    val epgId: String?,
    val playlistId: Long,
    val isFavorite: Boolean,
    /** HTTP headers some streams require (user-agent/referrer from #EXTVLCOPT). */
    val httpHeaders: Map<String, String> = emptyMap(),
)

data class EpgProgram(val channelEpgId: String, val title: String, val start: Instant, val end: Instant, val description: String?)

data class Playlist(val id: Long, val name: String, val sourceUri: String, val channelCount: Int, val updatedAt: Instant, val epgUrl: String?)

interface TvRepository {
    val playlists: Flow<List<Playlist>>
    fun channels(group: ChannelGroup? = null, query: String? = null): Flow<List<TvChannel>>
    val favorites: Flow<List<TvChannel>>
    /** Import from http(s) URL or content:// URI (SAF). */
    suspend fun importPlaylist(name: String, uri: String, epgUrl: String? = null): DataResult<Playlist>
    suspend fun refreshPlaylist(id: Long): DataResult<Playlist>
    suspend fun deletePlaylist(id: Long)
    suspend fun setFavorite(channelId: String, favorite: Boolean)
    /** Current + next program, if EPG available. */
    suspend fun nowNext(channel: TvChannel): Pair<EpgProgram?, EpgProgram?>
    suspend fun refreshEpg(playlistId: Long): DataResult<Int>
}

// ---------- YouTube ----------

data class YouTubeVideo(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val channelId: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val publishedAt: Instant?,
    val isLive: Boolean,
)

data class YouTubeChannel(val channelId: String, val title: String, val thumbnailUrl: String?)

interface YouTubeRepository {
    /** Requires user-provided YouTube Data API key; otherwise [AppError.MissingApiKey]. */
    suspend fun searchVideos(query: String, liveOnly: Boolean = false, pageToken: String? = null): DataResult<Pair<List<YouTubeVideo>, String?>>
    suspend fun searchChannels(query: String): DataResult<List<YouTubeChannel>>
    suspend fun channelVideos(channelId: String): DataResult<List<YouTubeVideo>>
    val recents: Flow<List<YouTubeVideo>>
    val favorites: Flow<List<YouTubeVideo>>
    suspend fun markWatched(video: YouTubeVideo, positionSeconds: Float)
    suspend fun setFavorite(video: YouTubeVideo, favorite: Boolean)
    suspend fun lastPosition(videoId: String): Float
}

// ---------- Local media ----------

enum class LocalMediaKind { AUDIO, VIDEO }

data class LocalMediaItem(
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val kind: LocalMediaKind,
    val folderUri: String,
    val mimeType: String?,
    val subtitleUri: String? = null,
)

data class LocalFolder(val uri: String, val name: String, val itemCount: Int)

interface LocalMediaRepository {
    /** SAF tree URIs the user granted persistable permission for. */
    val folders: Flow<List<LocalFolder>>
    suspend fun addFolder(treeUri: String): DataResult<LocalFolder>
    suspend fun removeFolder(treeUri: String)
    suspend fun items(folderUri: String, kind: LocalMediaKind? = null): DataResult<List<LocalMediaItem>>
    /** Folder (granted tree) that contains [itemUri], or null if not inside any granted folder. */
    suspend fun folderOf(itemUri: String): LocalFolder?
    suspend fun rescan(): DataResult<Int>
    suspend fun savePosition(uri: String, positionMs: Long)
    suspend fun lastPosition(uri: String): Long
}

// ---------- Spotify (App Remote) ----------

enum class SpotifyConnectionState { NOT_CONFIGURED, SPOTIFY_NOT_INSTALLED, DISCONNECTED, CONNECTING, CONNECTED, AUTH_REQUIRED, PREMIUM_REQUIRED, ERROR }

data class SpotifyTrack(
    val uri: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    /** spotify:image:... reference; load via [SpotifyController.loadImage]. */
    val imageUri: String?,
)

data class SpotifyPlayerState(
    val track: SpotifyTrack?,
    val isPaused: Boolean,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    val canSkipNext: Boolean,
    val canSkipPrev: Boolean,
    val isSaved: Boolean?,
)

data class SpotifyContentItem(val id: String, val uri: String, val title: String, val subtitle: String?, val imageUri: String?, val playable: Boolean, val hasChildren: Boolean)

interface SpotifyController {
    val connectionState: Flow<SpotifyConnectionState>
    val playerState: Flow<SpotifyPlayerState?>
    suspend fun connect(): DataResult<Unit>
    fun disconnect()
    suspend fun play(uri: String)
    suspend fun resume()
    suspend fun pause()
    suspend fun skipNext()
    suspend fun skipPrevious()
    suspend fun seekTo(positionMs: Long)
    suspend fun toggleShuffle()
    suspend fun toggleRepeat()
    suspend fun setSaved(trackUri: String, saved: Boolean)
    suspend fun recommendedRoot(): DataResult<List<SpotifyContentItem>>
    suspend fun children(item: SpotifyContentItem): DataResult<List<SpotifyContentItem>>
    /** Returns encoded image bytes (JPEG) or null. */
    suspend fun loadImage(imageUri: String): ByteArray?
    /** Intent package to open the official Spotify app. */
    val spotifyPackage: String get() = "com.spotify.music"
}
