package com.innova.drive.data.tv.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sourceUri: String,
    val epgUrl: String?,
    val channelCount: Int,
    val updatedAt: Long,
    /** Generation of the last successful import; channel rows of older generations are removed. */
    val generation: Long,
    val epgUpdatedAt: Long? = null,
)

@Entity(
    tableName = "channels",
    foreignKeys = [ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("playlistId"), Index("groupName"), Index("epgId"), Index("resolvedEpgId")],
)
data class ChannelEntity(
    /** Stable across refreshes: `<playlistId>:<hash(url|name)>` so favourites survive re-imports. */
    @PrimaryKey val id: String,
    val playlistId: Long,
    val name: String,
    val streamUrl: String,
    val logoUrl: String?,
    val groupName: String,
    val groupTitle: String?,
    /** tvg-id from the playlist. */
    val epgId: String?,
    /** tvg-name from the playlist (used for EPG name matching). */
    val tvgName: String?,
    /** XMLTV channel id actually matched during the last EPG refresh (tvg-id or display-name match). */
    val resolvedEpgId: String?,
    val headersJson: String?,
    /** [com.innova.drive.data.tv.TurkishText.fold] of name + group, used for search. */
    val searchKey: String,
    val sortIndex: Int,
    val generation: Long,
)

@Entity(tableName = "favorite_channels")
data class FavoriteChannelEntity(@PrimaryKey val channelId: String, val addedAt: Long)

@Entity(
    tableName = "epg_programs",
    foreignKeys = [ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE)],
    indices = [
        Index(value = ["playlistId", "channelEpgId", "start"], unique = true),
        Index(value = ["channelEpgId", "start"]),
        Index("end"),
    ],
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val playlistId: Long,
    val channelEpgId: String,
    val title: String,
    val start: Long,
    val end: Long,
    val description: String?,
    val generation: Long,
)

data class ChannelWithFavorite(
    @Embedded val channel: ChannelEntity,
    @ColumnInfo(name = "isFavorite") val isFavorite: Boolean,
)

@Dao
interface TvDao {
    // ---- playlists ----
    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun playlist(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE sourceUri = :uri ORDER BY id")
    suspend fun playlistsByUri(uri: String): List<PlaylistEntity>

    @Insert
    suspend fun insertPlaylist(p: PlaylistEntity): Long

    @Query("UPDATE playlists SET channelCount = :count, updatedAt = :updatedAt, generation = :generation, epgUrl = :epgUrl WHERE id = :id")
    suspend fun finishImport(id: Long, count: Int, updatedAt: Long, generation: Long, epgUrl: String?)

    @Query("UPDATE playlists SET epgUpdatedAt = :at WHERE id = :id")
    suspend fun setEpgUpdated(id: Long, at: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    // ---- channels ----
    @Upsert
    suspend fun upsertChannels(list: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId AND generation != :generation")
    suspend fun deleteStaleChannels(playlistId: Long, generation: Long)

    @Query("SELECT COUNT(*) FROM channels WHERE playlistId = :playlistId")
    suspend fun channelCount(playlistId: Long): Int

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun channel(id: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId")
    suspend fun channelsOf(playlistId: Long): List<ChannelEntity>

    @Query("UPDATE channels SET resolvedEpgId = :resolved WHERE id = :id")
    suspend fun setResolvedEpgId(id: String, resolved: String?)

    @Query(
        """
        SELECT c.*, (f.channelId IS NOT NULL) AS isFavorite FROM channels c
        LEFT JOIN favorite_channels f ON f.channelId = c.id
        WHERE (:group IS NULL OR c.groupName = :group)
          AND (:query IS NULL OR c.searchKey LIKE '%' || :query || '%' ESCAPE '\')
        ORDER BY c.playlistId, c.sortIndex
        """,
    )
    fun observeChannels(group: String?, query: String?): Flow<List<ChannelWithFavorite>>

    @Query(
        """
        SELECT c.*, 1 AS isFavorite FROM channels c
        INNER JOIN favorite_channels f ON f.channelId = c.id
        ORDER BY f.addedAt
        """,
    )
    fun observeFavorites(): Flow<List<ChannelWithFavorite>>

    // ---- favourites ----
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(f: FavoriteChannelEntity)

    @Query("DELETE FROM favorite_channels WHERE channelId = :channelId")
    suspend fun removeFavorite(channelId: String)

    @Query("DELETE FROM favorite_channels WHERE channelId LIKE :prefix || '%'")
    suspend fun removeFavoritesWithPrefix(prefix: String)

    // ---- EPG ----
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrograms(list: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE playlistId = :playlistId")
    suspend fun deleteProgramsOf(playlistId: Long)

    @Query("DELETE FROM epg_programs WHERE `end` < :cutoff")
    suspend fun deleteProgramsEndedBefore(cutoff: Long): Int

    @Query(
        """
        SELECT * FROM epg_programs
        WHERE playlistId = :playlistId AND channelEpgId = :epgId AND `end` > :now
        ORDER BY start LIMIT 2
        """,
    )
    suspend fun upcoming(playlistId: Long, epgId: String, now: Long): List<EpgProgramEntity>

    @Query("SELECT COUNT(*) FROM epg_programs WHERE playlistId = :playlistId")
    suspend fun programCount(playlistId: Long): Int

    @Query("DELETE FROM epg_programs WHERE playlistId = :playlistId AND generation != :generation")
    suspend fun deleteStalePrograms(playlistId: Long, generation: Long)
}

@Database(
    entities = [PlaylistEntity::class, ChannelEntity::class, FavoriteChannelEntity::class, EpgProgramEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class TvDatabase : RoomDatabase() {
    abstract fun dao(): TvDao

    companion object {
        const val NAME = "innova_tv.db"
    }
}
