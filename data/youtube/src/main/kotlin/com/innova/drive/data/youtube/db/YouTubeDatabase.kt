package com.innova.drive.data.youtube.db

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
}

@Database(entities = [RecentVideoEntity::class, FavoriteVideoEntity::class, ResponseCacheEntity::class], version = 1, exportSchema = true)
abstract class YouTubeDatabase : RoomDatabase() {
    abstract fun dao(): YouTubeDao

    companion object {
        const val NAME = "innova_youtube.db"
    }
}
