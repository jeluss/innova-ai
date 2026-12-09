package com.innova.drive.data.youtube.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * YouTube Data API v3 (https://developers.google.com/youtube/v3/docs). Quota cost per call:
 * search.list 100 units, videos.list / channels.list / playlistItems.list 1 unit each.
 */
interface YouTubeApi {
    @GET("search")
    suspend fun search(
        @Query("key") key: String,
        @Query("q") query: String,
        @Query("type") type: String,
        @Query("eventType") eventType: String? = null,
        @Query("pageToken") pageToken: String? = null,
        @Query("maxResults") maxResults: Int = 25,
        @Query("part") part: String = "snippet",
        @Query("regionCode") regionCode: String = "TR",
        @Query("relevanceLanguage") relevanceLanguage: String = "tr",
        @Query("safeSearch") safeSearch: String = "moderate",
    ): SearchListResponse

    @GET("videos")
    suspend fun videos(
        @Query("key") key: String,
        /** Comma separated, max 50. */
        @Query("id") ids: String,
        @Query("part") part: String = "snippet,contentDetails,statistics,liveStreamingDetails",
        @Query("maxResults") maxResults: Int = 50,
    ): VideoListResponse

    @GET("channels")
    suspend fun channels(
        @Query("key") key: String,
        @Query("id") id: String,
        @Query("part") part: String = "contentDetails",
    ): ChannelListResponse

    /** Resolves an @handle to a channel id (1 unit). Used only when the user stored the optional key. */
    @GET("channels")
    suspend fun channelsByHandle(
        @Query("key") key: String,
        @Query("forHandle") handle: String,
        @Query("part") part: String = "id,snippet",
    ): ChannelListResponse

    @GET("playlistItems")
    suspend fun playlistItems(
        @Query("key") key: String,
        @Query("playlistId") playlistId: String,
        @Query("maxResults") maxResults: Int = 25,
        @Query("part") part: String = "snippet,contentDetails",
    ): PlaylistItemListResponse

    companion object {
        const val BASE_URL = "https://www.googleapis.com/youtube/v3/"
    }
}

@Serializable
data class SearchListResponse(val nextPageToken: String? = null, val items: List<SearchResult> = emptyList())

@Serializable
data class SearchResult(val id: ResourceId? = null, val snippet: Snippet? = null)

@Serializable
data class ResourceId(val kind: String? = null, val videoId: String? = null, val channelId: String? = null, val playlistId: String? = null)

@Serializable
data class Snippet(
    val publishedAt: String? = null,
    val channelId: String? = null,
    val title: String? = null,
    val description: String? = null,
    val thumbnails: Thumbnails? = null,
    val channelTitle: String? = null,
    /** "live", "upcoming" or "none". */
    val liveBroadcastContent: String? = null,
    val resourceId: ResourceId? = null,
    val videoOwnerChannelTitle: String? = null,
    val videoOwnerChannelId: String? = null,
)

@Serializable
data class Thumbnails(
    @SerialName("default") val default: Thumbnail? = null,
    val medium: Thumbnail? = null,
    val high: Thumbnail? = null,
) {
    fun best(): String? = (medium ?: high ?: default)?.url
}

@Serializable
data class Thumbnail(val url: String, val width: Int? = null, val height: Int? = null)

@Serializable
data class VideoListResponse(val items: List<Video> = emptyList())

@Serializable
data class Video(
    val id: String,
    val snippet: Snippet? = null,
    val contentDetails: VideoContentDetails? = null,
    val statistics: Statistics? = null,
    val liveStreamingDetails: LiveStreamingDetails? = null,
)

@Serializable
data class VideoContentDetails(val duration: String? = null)

/** Counts are JSON strings in the API. */
@Serializable
data class Statistics(val viewCount: String? = null, val likeCount: String? = null)

@Serializable
data class LiveStreamingDetails(
    val actualStartTime: String? = null,
    val actualEndTime: String? = null,
    val scheduledStartTime: String? = null,
    val concurrentViewers: String? = null,
)

@Serializable
data class ChannelListResponse(val items: List<ChannelResource> = emptyList())

@Serializable
data class ChannelResource(val id: String, val contentDetails: ChannelContentDetails? = null, val snippet: Snippet? = null)

@Serializable
data class ChannelContentDetails(val relatedPlaylists: RelatedPlaylists? = null)

@Serializable
data class RelatedPlaylists(val uploads: String? = null)

@Serializable
data class PlaylistItemListResponse(val nextPageToken: String? = null, val items: List<PlaylistItem> = emptyList())

@Serializable
data class PlaylistItem(val snippet: Snippet? = null, val contentDetails: PlaylistItemContentDetails? = null)

@Serializable
data class PlaylistItemContentDetails(val videoId: String? = null, val videoPublishedAt: String? = null)

@Serializable
data class ErrorEnvelope(val error: ErrorBody? = null)

@Serializable
data class ErrorBody(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null,
    val errors: List<ErrorItem> = emptyList(),
    val details: List<ErrorDetail> = emptyList(),
)

@Serializable
data class ErrorItem(val reason: String? = null, val domain: String? = null, val message: String? = null)

@Serializable
data class ErrorDetail(@SerialName("@type") val type: String? = null, val reason: String? = null)
