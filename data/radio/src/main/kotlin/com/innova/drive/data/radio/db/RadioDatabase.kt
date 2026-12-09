package com.innova.drive.data.radio.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Station snapshot stored for favorites/recents so they work offline. */
@Entity(tableName = "radio_favorites")
data class FavoriteStationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val streamUrl: String,
    val homepage: String?,
    val faviconUrl: String?,
    val countryCode: String?,
    val language: String?,
    /** Comma separated. */
    val tags: String,
    val codec: String?,
    val bitrateKbps: Int?,
    val lastCheckOk: Boolean,
    /** e.g. "application/x-mpegURL" for HLS streams (Radio Browser `hls` flag). */
    val mimeTypeHint: String?,
    val addedAt: Long,
)

@Entity(tableName = "radio_recents")
data class RecentStationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val streamUrl: String,
    val homepage: String?,
    val faviconUrl: String?,
    val countryCode: String?,
    val language: String?,
    val tags: String,
    val codec: String?,
    val bitrateKbps: Int?,
    val lastCheckOk: Boolean,
    val mimeTypeHint: String?,
    val playedAt: Long,
)

@Dao
interface RadioDao {
    @Query("SELECT * FROM radio_favorites ORDER BY addedAt DESC") fun observeFavorites(): Flow<List<FavoriteStationEntity>>
    @Upsert suspend fun saveFavorite(e: FavoriteStationEntity)
    @Query("DELETE FROM radio_favorites WHERE id = :id") suspend fun deleteFavorite(id: String)
    @Query("SELECT addedAt FROM radio_favorites WHERE id = :id") suspend fun favoriteAddedAt(id: String): Long?

    @Query("SELECT * FROM radio_recents ORDER BY playedAt DESC LIMIT :limit") fun observeRecents(limit: Int): Flow<List<RecentStationEntity>>
    @Upsert suspend fun saveRecent(e: RecentStationEntity)
    @Query("DELETE FROM radio_recents WHERE id NOT IN (SELECT id FROM radio_recents ORDER BY playedAt DESC LIMIT :keep)")
    suspend fun trimRecents(keep: Int)
}

@Database(entities = [FavoriteStationEntity::class, RecentStationEntity::class], version = 1, exportSchema = true)
abstract class RadioDatabase : RoomDatabase() {
    abstract fun radioDao(): RadioDao

    companion object {
        const val NAME = "innova_radio.db"
    }
}
