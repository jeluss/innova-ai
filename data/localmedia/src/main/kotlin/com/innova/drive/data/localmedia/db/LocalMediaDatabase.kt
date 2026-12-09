package com.innova.drive.data.localmedia.db

import androidx.room.Dao
import androidx.room.Database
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

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val treeUri: String,
    val name: String,
    /** False when the persisted SAF permission was revoked or the tree disappeared. */
    val available: Boolean,
    val itemCount: Int,
    val lastScanAt: Long?,
    val addedAt: Long,
)

object MetadataState {
    const val PENDING = 0
    const val DONE = 1
    const val FAILED = 2
}

@Entity(
    tableName = "media_items",
    foreignKeys = [ForeignKey(entity = FolderEntity::class, parentColumns = ["treeUri"], childColumns = ["folderUri"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["folderUri", "sortKey"]), Index(value = ["folderUri", "metadataState"])],
)
data class MediaItemEntity(
    @PrimaryKey val uri: String,
    val folderUri: String,
    val displayName: String,
    val sortKey: String,
    /** File name without extension until tags were read (or when the file has no title tag). */
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val kind: String,
    val mimeType: String?,
    val subtitleUri: String?,
    val size: Long?,
    val lastModified: Long?,
    val metadataState: Int,
)

@Entity(tableName = "positions")
data class PositionEntity(@PrimaryKey val uri: String, val positionMs: Long, val updatedAt: Long)

@Dao
interface LocalMediaDao {
    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    suspend fun folders(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE treeUri = :uri")
    suspend fun folder(uri: String): FolderEntity?

    @Upsert
    suspend fun upsertFolder(f: FolderEntity)

    @Query("UPDATE folders SET available = :available WHERE treeUri = :uri")
    suspend fun setAvailable(uri: String, available: Boolean)

    @Query("UPDATE folders SET itemCount = :count, lastScanAt = :at, available = 1 WHERE treeUri = :uri")
    suspend fun finishScan(uri: String, count: Int, at: Long)

    @Query("DELETE FROM folders WHERE treeUri = :uri")
    suspend fun deleteFolder(uri: String)

    @Query("SELECT * FROM media_items WHERE folderUri = :folderUri AND (:kind IS NULL OR kind = :kind) ORDER BY sortKey")
    suspend fun items(folderUri: String, kind: String?): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE folderUri = :folderUri")
    suspend fun allItems(folderUri: String): List<MediaItemEntity>

    @Query("SELECT folderUri FROM media_items WHERE uri = :uri")
    suspend fun folderOfItem(uri: String): String?

    @Query("DELETE FROM media_items WHERE folderUri = :folderUri")
    suspend fun deleteItems(folderUri: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<MediaItemEntity>)

    @Query("SELECT * FROM media_items WHERE folderUri = :folderUri AND metadataState = 0 ORDER BY sortKey LIMIT :limit")
    suspend fun pendingMetadata(folderUri: String, limit: Int): List<MediaItemEntity>

    @Query("UPDATE media_items SET title = :title, artist = :artist, album = :album, durationMs = :durationMs, metadataState = :state WHERE uri = :uri")
    suspend fun setMetadata(uri: String, title: String, artist: String?, album: String?, durationMs: Long?, state: Int)

    @Upsert
    suspend fun upsertPosition(p: PositionEntity)

    @Query("SELECT positionMs FROM positions WHERE uri = :uri")
    suspend fun position(uri: String): Long?

    @Query("DELETE FROM positions WHERE uri IN (SELECT uri FROM media_items WHERE folderUri = :folderUri)")
    suspend fun deletePositionsOf(folderUri: String)
}

@Database(entities = [FolderEntity::class, MediaItemEntity::class, PositionEntity::class], version = 1, exportSchema = true)
abstract class LocalMediaDatabase : RoomDatabase() {
    abstract fun dao(): LocalMediaDao

    companion object {
        const val NAME = "innova_localmedia.db"
    }
}
