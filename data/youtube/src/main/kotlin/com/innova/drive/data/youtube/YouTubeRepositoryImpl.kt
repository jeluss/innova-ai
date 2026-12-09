package com.innova.drive.data.youtube

import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.core.model.map
import com.innova.drive.data.youtube.api.Snippet
import com.innova.drive.data.youtube.api.Video
import com.innova.drive.data.youtube.api.YouTubeApi
import com.innova.drive.data.youtube.db.FavoriteVideoEntity
import com.innova.drive.data.youtube.db.RecentVideoEntity
import com.innova.drive.data.youtube.db.ResponseCacheEntity
import com.innova.drive.data.youtube.db.YouTubeDatabase
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Singleton
class YouTubeRepositoryImpl @Inject constructor(
    private val api: YouTubeApi,
    db: YouTubeDatabase,
    private val secrets: SecretStore,
    private val settings: SettingsRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val time: TimeSource,
) : YouTubeRepository {

    private val dao = db.dao()
    private val json = Json { ignoreUnknownKeys = true }

    override val recents: Flow<List<YouTubeVideo>> = dao.observeRecents(RECENTS_SHOWN).map { list -> list.map { it.toModel() } }
    override val favorites: Flow<List<YouTubeVideo>> = dao.observeFavorites().map { list -> list.map { it.toModel() } }

    override suspend fun searchVideos(query: String, liveOnly: Boolean, pageToken: String?): DataResult<Pair<List<YouTubeVideo>, String?>> {
        val q = query.trim()
        if (q.isEmpty()) return DataResult.Error(AppError.NoData)
        val key = "v|live=$liveOnly|page=${pageToken.orEmpty()}|q=${q.lowercase(TR)}"
        return cached(key, VideoPage.serializer()) { apiKey ->
            val search = api.search(
                key = apiKey,
                query = q,
                type = "video",
                eventType = if (liveOnly) "live" else null,
                pageToken = pageToken,
            )
            val ids = search.items.mapNotNull { it.id?.videoId }.distinct()
            val details = if (ids.isEmpty()) emptyMap() else api.videos(apiKey, ids.joinToString(",")).items.associateBy { it.id }
            val videos = search.items.mapNotNull { item ->
                val id = item.id?.videoId ?: return@mapNotNull null
                details[id]?.toCached() ?: item.snippet?.toCached(id)
            }.distinctBy { it.videoId }
            VideoPage(videos, search.nextPageToken)
        }.map { page -> page.videos.map { it.toModel() } to page.nextPageToken }
    }

    override suspend fun searchChannels(query: String): DataResult<List<YouTubeChannel>> {
        val q = query.trim()
        if (q.isEmpty()) return DataResult.Error(AppError.NoData)
        return cached("c|q=${q.lowercase(TR)}", ChannelPage.serializer()) { apiKey ->
            val search = api.search(key = apiKey, query = q, type = "channel")
            ChannelPage(
                search.items.mapNotNull { item ->
                    val id = item.id?.channelId ?: item.snippet?.channelId ?: return@mapNotNull null
                    CachedChannel(id, item.snippet?.title ?: item.snippet?.channelTitle ?: return@mapNotNull null, item.snippet?.thumbnails?.best())
                }.distinctBy { it.channelId },
            )
        }.map { page -> page.channels.map { YouTubeChannel(it.channelId, it.title, it.thumbnailUrl) } }
    }

    override suspend fun channelVideos(channelId: String): DataResult<List<YouTubeVideo>> {
        val id = channelId.trim()
        if (id.isEmpty()) return DataResult.Error(AppError.NoData)
        return cached("u|$id", VideoPage.serializer()) { apiKey ->
            val uploads = api.channels(apiKey, id).items.firstOrNull()?.contentDetails?.relatedPlaylists?.uploads
                ?: throw NoDataException()
            val items = api.playlistItems(apiKey, uploads).items
            val ids = items.mapNotNull { it.contentDetails?.videoId ?: it.snippet?.resourceId?.videoId }.distinct()
            // Private/deleted uploads are not returned by videos.list and are left out.
            val details = if (ids.isEmpty()) emptyMap() else api.videos(apiKey, ids.joinToString(",")).items.associateBy { it.id }
            VideoPage(ids.mapNotNull { details[it]?.toCached() }, null)
        }.map { page -> page.videos.map { it.toModel() } }
    }

    override suspend fun markWatched(video: YouTubeVideo, positionSeconds: Float) = withContext(io) {
        dao.upsertRecent(
            RecentVideoEntity(
                videoId = video.videoId,
                title = video.title,
                channelTitle = video.channelTitle,
                channelId = video.channelId,
                thumbnailUrl = video.thumbnailUrl,
                durationSeconds = video.durationSeconds,
                viewCount = video.viewCount,
                publishedAt = video.publishedAt?.toEpochMilli(),
                isLive = video.isLive,
                positionSeconds = if (positionSeconds.isFinite()) positionSeconds.coerceAtLeast(0f) else 0f,
                watchedAt = time.nowMillis(),
            ),
        )
        dao.trimRecents(RECENTS_KEPT)
    }

    override suspend fun setFavorite(video: YouTubeVideo, favorite: Boolean) = withContext(io) {
        if (!favorite) {
            dao.deleteFavorite(video.videoId)
        } else {
            dao.upsertFavorite(
                FavoriteVideoEntity(
                    videoId = video.videoId,
                    title = video.title,
                    channelTitle = video.channelTitle,
                    channelId = video.channelId,
                    thumbnailUrl = video.thumbnailUrl,
                    durationSeconds = video.durationSeconds,
                    viewCount = video.viewCount,
                    publishedAt = video.publishedAt?.toEpochMilli(),
                    isLive = video.isLive,
                    addedAt = time.nowMillis(),
                ),
            )
        }
    }

    override suspend fun lastPosition(videoId: String): Float = withContext(io) { dao.position(videoId) ?: 0f }

    // ------------------------------------------------------------------ cache + error policy

    private class NoDataException : RuntimeException()

    /**
     * Serves a fresh cache entry without touching the network (quota!), otherwise fetches. On failure returns the
     * stale entry, if any, as [DataResult.Error.cached].
     */
    private suspend fun <T> cached(cacheKey: String, serializer: KSerializer<T>, fetch: suspend (apiKey: String) -> T): DataResult<T> =
        withContext(io) {
            val apiKey = secrets.get(SecretKey.YOUTUBE_API_KEY)?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@withContext DataResult.Error(AppError.MissingApiKey(ApiService.YOUTUBE_DATA))
            val now = time.nowMillis()
            val entry = dao.cached(cacheKey)
            val stale = entry?.let { e -> runCatching { json.decodeFromString(serializer, e.payload) }.getOrNull()?.let { it to e.fetchedAt } }
            val ttl = if (runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)) TTL_LOW_DATA_MS else TTL_MS
            if (stale != null && now - stale.second in 0 until ttl) {
                return@withContext DataResult.Success(stale.first, DataProvenance(SOURCE, Instant.ofEpochMilli(stale.second), fromCache = true))
            }
            try {
                val data = fetch(apiKey)
                dao.putCache(ResponseCacheEntity(cacheKey, json.encodeToString(serializer, data), now))
                dao.pruneCache(now - CACHE_MAX_AGE_MS)
                DataResult.Success(data, DataProvenance(SOURCE, Instant.ofEpochMilli(now)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoDataException) {
                DataResult.Error(AppError.NoData)
            } catch (e: Exception) {
                DataResult.Error(
                    YouTubeErrors.map(e),
                    cached = stale?.first,
                    cachedProvenance = stale?.let { DataProvenance(SOURCE, Instant.ofEpochMilli(it.second), fromCache = true) },
                )
            }
        }

    // ------------------------------------------------------------------ mapping

    @Serializable
    internal data class CachedVideo(
        val videoId: String,
        val title: String,
        val channelTitle: String,
        val channelId: String? = null,
        val thumbnailUrl: String? = null,
        val durationSeconds: Long? = null,
        val viewCount: Long? = null,
        val publishedAt: Long? = null,
        val isLive: Boolean = false,
    ) {
        fun toModel() = YouTubeVideo(videoId, title, channelTitle, channelId, thumbnailUrl, durationSeconds, viewCount, publishedAt?.let(Instant::ofEpochMilli), isLive)
    }

    @Serializable
    internal data class VideoPage(val videos: List<CachedVideo>, val nextPageToken: String? = null)

    @Serializable
    internal data class CachedChannel(val channelId: String, val title: String, val thumbnailUrl: String? = null)

    @Serializable
    internal data class ChannelPage(val channels: List<CachedChannel>)

    private fun Video.toCached(): CachedVideo? {
        val s = snippet ?: return null
        val live = s.liveBroadcastContent == "live" ||
            (liveStreamingDetails?.actualStartTime != null && liveStreamingDetails.actualEndTime == null)
        return CachedVideo(
            videoId = id,
            title = s.title ?: return null,
            channelTitle = s.channelTitle.orEmpty(),
            channelId = s.channelId,
            thumbnailUrl = s.thumbnails?.best(),
            durationSeconds = IsoDuration.parseSeconds(contentDetails?.duration)?.takeIf { it > 0 && !live },
            viewCount = statistics?.viewCount?.toLongOrNull(),
            publishedAt = s.publishedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
            isLive = live,
        )
    }

    /** Fallback when videos.list did not return details (duration/views unknown → null, never guessed). */
    private fun Snippet.toCached(videoId: String): CachedVideo? {
        val t = title ?: return null
        return CachedVideo(
            videoId = videoId,
            title = t,
            channelTitle = channelTitle.orEmpty(),
            channelId = channelId,
            thumbnailUrl = thumbnails?.best(),
            publishedAt = publishedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
            isLive = liveBroadcastContent == "live",
        )
    }

    private fun RecentVideoEntity.toModel() = YouTubeVideo(
        videoId, title, channelTitle, channelId, thumbnailUrl, durationSeconds, viewCount, publishedAt?.let(Instant::ofEpochMilli), isLive,
    )

    private fun FavoriteVideoEntity.toModel() = YouTubeVideo(
        videoId, title, channelTitle, channelId, thumbnailUrl, durationSeconds, viewCount, publishedAt?.let(Instant::ofEpochMilli), isLive,
    )

    companion object {
        const val TTL_MS = 30L * 60 * 1000
        const val TTL_LOW_DATA_MS = 2L * 60 * 60 * 1000
        private const val CACHE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        private const val RECENTS_SHOWN = 50
        private const val RECENTS_KEPT = 200
        private const val SOURCE = "YouTube Data API"
        private val TR: Locale = Locale.forLanguageTag("tr")
    }
}
