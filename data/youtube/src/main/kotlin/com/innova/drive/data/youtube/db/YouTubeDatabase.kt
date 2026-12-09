package com.innova.drive.data.youtube.db

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Video snapshot stored for recents/favourites (shown offline, so no network needed to list them). */
@Entity(tableName = "recent_videos", indices = [Index("watchedAt")])
data class RecentVideoEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val channelTitle: String,
    val channelId: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val publishedAt: Long?,
    val isLive: Boolean,
    val positionSeconds: Float,
    val watchedAt: Long,
)

@Entity(tableName = "favorite_videos", indices = [Index("addedAt")])
data class FavoriteVideoEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val channelTitle: String,
    val channelId: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val publishedAt: Long?,
    val isLive: Boolean,
    val addedAt: Long,
)

/** Channels followed through the public RSS feed (keyless subscriptions). */
@Entity(tableName = "subscribed_channels", indices = [Index("addedAt")])
data class SubscribedChannelEntity(@PrimaryKey val channelId: String, val title: String, val addedAt: Long)

/** Search/channel responses cached to save quota (search.list costs 100 of the 10 000 daily units). */
@Entity(tableName = "response_cache")
data class ResponseCacheEntity(@PrimaryKey val cacheKey: String, val payload: String, val fetchedAt: Long)

@Dao
interface YouTubeDao {
    @Query("SELECT * FROM recent_videos ORDER BY watchedAt DESC LIMIT :limit")
    fun observeRecents(limit: Int): Flow<List<RecentVideoEntity>>

    @Upsert
    suspend fun upsertRecent(e: RecentVideoEntity)

    @Query("SELECT positionSeconds FROM recent_videos WHERE videoId = :videoId")
    suspend fun position(videoId: String): Float?

    @Query("DELETE FROM recent_videos WHERE videoId NOT IN (SELECT videoId FROM recent_videos ORDER BY watchedAt DESC LIMIT :keep)")
    suspend fun trimRecents(keep: Int)

    @Query("SELECT * FROM favorite_videos ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteVideoEntity>>

    @Upsert
    suspend fun upsertFavorite(e: FavoriteVideoEntity)

    @Query("DELETE FROM favorite_videos WHERE videoId = :videoId")
    suspend fun deleteFavorite(videoId: String)

    @Query("SELECT * FROM response_cache WHERE cacheKey = :key")
    suspend fun cached(key: String): ResponseCacheEntity?

    @Upsert
    suspend fun putCache(e: ResponseCacheEntity)

    @Query("DELETE FROM response_cache WHERE fetchedAt < :cutoff")
    suspend fun pruneCache(cutoff: Long)

    @Query("SELECT * FROM subscribed_channels ORDER BY addedAt")
    fun observeSubscriptions(): Flow<List<SubscribedChannelEntity>>

    @Query("SELECT * FROM subscribed_channels ORDER BY addedAt")
    suspend fun subscriptions(): List<SubscribedChannelEntity>

    @Upsert
    suspend fun upsertSubscription(e: SubscribedChannelEntity)

    @Query("DELETE FROM subscribed_channels WHERE channelId = :channelId")
    suspend fun deleteSubscription(channelId: String)
}

@Database(
    entities = [RecentVideoEntity::class, FavoriteVideoEntity::class, ResponseCacheEntity::class, SubscribedChannelEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class YouTubeDatabase : RoomDatabase() {
    abstract fun dao(): YouTubeDao

    companion object {
        const val NAME = "innova_youtube.db"
    }
}
