package com.innova.drive.core.model

import java.net.URI
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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

    // --- keyless built-in sources (additive; defaults keep older implementations/fakes compiling) ---

    /**
     * Adds the out-of-the-box source ([BuiltInPlaylists.TR_FREE_URI]) if it is enabled and missing, and refreshes it
     * when its cache is older than a day. Cheap to call on every TV screen open. Returns the error of a failed
     * download (channels cached by an earlier download stay available), or null.
     */
    suspend fun ensureDefaultSources(): AppError? = null

    /** Whether the built-in "Türkiye ücretsiz kanallar" list is shown (default true; the user can hide it). */
    val defaultSourceEnabled: Flow<Boolean> get() = flowOf(false)

    /** Shows (downloads) or hides (removes) the built-in list. Returns the download error, or null. */
    suspend fun setDefaultSourceEnabled(enabled: Boolean): AppError? = null
}

/** Pseudo-URIs of playlists built into the app (see `:data:tv` `BuiltInSources`). */
object BuiltInPlaylists {
    /** "Resmî yayınlar": a few verified TRT streams, added only on request. */
    const val OFFICIAL_URI = "innova-builtin://resmi-yayinlar"

    /** "Türkiye ücretsiz kanallar": community list (iptv-org) filtered to free-to-air broadcasters; on by default. */
    const val TR_FREE_URI = "innova-builtin://tr-ucretsiz"

    fun isBuiltIn(uri: String): Boolean = uri.startsWith("innova-builtin://")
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

    // --- keyless features (additive; defaults keep older implementations/fakes compiling) ---

    /** True when the user stored an optional YouTube Data API key (enables in-app search). */
    suspend fun hasApiKey(): Boolean = false

    /** Channels the user follows via the public RSS feed (no key). */
    val subscriptions: Flow<List<YouTubeChannel>> get() = flowOf(emptyList())

    /**
     * Follows a channel given as channel URL (`/channel/UC…`), bare channel id, or `@handle` (handles need the
     * optional API key; without it [AppError.Unsupported] with reason [YouTubeLinks.HANDLE_NEEDS_KEY]). The channel is
     * verified through its public RSS feed before it is stored.
     */
    suspend fun addSubscription(input: String): DataResult<YouTubeChannel> = DataResult.Error(AppError.Unsupported("subscriptions"))

    suspend fun removeSubscription(channelId: String) {}

    /** Latest uploads of all followed channels (public RSS feeds, newest first). */
    suspend fun subscriptionFeed(forceRefresh: Boolean = false): DataResult<List<YouTubeVideo>> = DataResult.Error(AppError.NoData)

    /** Resolves a shared/pasted YouTube link to a playable video (title via YouTube's public oEmbed endpoint). */
    suspend fun videoFromLink(input: String): DataResult<YouTubeVideo> = DataResult.Error(AppError.Unsupported("links"))

    /** Channel suggestions whose ids were verified against their RSS feed (may be empty). */
    val suggestedChannels: List<YouTubeChannel> get() = emptyList()
}

/** Pure parsing of YouTube links (shared by the share target, the paste field and the repository). */
object YouTubeLinks {
    /** [AppError.Unsupported] reason when an @handle is given without the optional API key. */
    const val HANDLE_NEEDS_KEY = "handle_needs_key"

    /** [AppError.Parse] detail when the text contains no usable YouTube link. */
    const val NOT_A_LINK = "not_a_youtube_link"

    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private val HANDLE = Regex("^@[A-Za-z0-9._-]{3,30}$")
    private val URL_IN_TEXT = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val YOUTUBE_HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com",
    )

    fun isVideoId(s: String): Boolean = VIDEO_ID.matches(s)
    fun isChannelId(s: String): Boolean = CHANNEL_ID.matches(s)

    /**
     * Video id from `youtu.be/<id>`, `youtube.com/watch?v=<id>`, `/shorts/<id>`, `/live/<id>`, `/embed/<id>`, or from
     * a shared text that contains such a link. Null if none.
     */
    fun videoId(text: String): String? {
        val trimmed = text.trim()
        if (isVideoId(trimmed)) return trimmed
        val candidates = URL_IN_TEXT.findAll(trimmed).map { it.value.trimEnd('.', ',', ')', ']', '"', '\'') }.toList()
            .ifEmpty { if (trimmed.contains(' ')) emptyList() else listOf(if (trimmed.contains("://")) trimmed else "https://$trimmed") }
        for (c in candidates) {
            val uri = runCatching { URI(c) }.getOrNull() ?: continue
            val host = uri.host?.lowercase() ?: continue
            val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            val id = when {
                host == "youtu.be" || host == "www.youtu.be" -> segments.firstOrNull()
                host in YOUTUBE_HOSTS -> when (segments.firstOrNull()) {
                    "watch" -> query(uri, "v")
                    "shorts", "live", "embed", "v" -> segments.getOrNull(1)
                    else -> null
                }
                else -> null
            }
            if (id != null && isVideoId(id)) return id
        }
        return null
    }

    /** Channel reference from a channel URL, bare id or handle. */
    sealed interface ChannelRef {
        data class Id(val channelId: String) : ChannelRef
        data class Handle(val handle: String) : ChannelRef
    }

    fun channelRef(text: String): ChannelRef? {
        val t = text.trim().trimEnd('/')
        if (isChannelId(t)) return ChannelRef.Id(t)
        if (HANDLE.matches(t)) return ChannelRef.Handle(t)
        val url = URL_IN_TEXT.find(t)?.value
            ?: if (!t.contains(' ') && t.contains("youtube.com", ignoreCase = true)) "https://" + t.substringAfter("://") else return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.host?.lowercase() !in YOUTUBE_HOSTS) return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val first = segments.firstOrNull() ?: return null
        return when {
            first == "channel" -> segments.getOrNull(1)?.takeIf(::isChannelId)?.let { ChannelRef.Id(it) }
            first.startsWith("@") && HANDLE.matches(first) -> ChannelRef.Handle(first)
            first == "feeds" -> query(uri, "channel_id")?.takeIf(::isChannelId)?.let { ChannelRef.Id(it) }
            else -> null
        }
    }

    private fun query(uri: URI, name: String): String? =
        uri.rawQuery?.split('&')?.firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")?.ifEmpty { null }
}

// ---------- Other apps' media sessions (keyless "now playing" for Spotify or any music app) ----------

enum class MediaSessionAccess {
    /** The user enabled INNOVA Drive under Android's "Bildirim erişimi" (notification access). */
    GRANTED,
    NOT_GRANTED,
}

/** Snapshot of another app's media session. Every field comes from that session; nothing is filled in. */
data class ExternalPlayback(
    val packageName: String,
    /** Label of the app that owns the session (e.g. "Spotify"), if the system reports it. */
    val appName: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val positionMs: Long?,
    val isPlaying: Boolean,
    val canPlayPause: Boolean,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean,
    /** Changes whenever the artwork changes; load it with [ExternalMediaController.artwork]. Null = no artwork. */
    val artworkKey: String?,
)

/**
 * Controls whatever music app is playing through the platform MediaSession API (`MediaSessionManager`), which
 * needs the user to enable the app's notification listener. No account, client id or key.
 */
interface ExternalMediaController {
    val access: Flow<MediaSessionAccess>

    /** The most relevant active session of another app (playing first, Spotify preferred), or null. */
    val nowPlaying: Flow<ExternalPlayback?>

    /** Flattened component name of the notification listener, for the system settings deep link. */
    val listenerComponent: String?

    /** Re-checks [access] (call when the user returns from system settings). */
    fun refreshAccess()

    /** Encoded (PNG) artwork of the current session, or null. */
    suspend fun artwork(): ByteArray?

    suspend fun playPause()
    suspend fun skipNext()
    suspend fun skipPrevious()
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
