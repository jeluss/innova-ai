package com.innova.drive.data.trip.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One trip. Totals are written while recording so a crash loses at most a few seconds. */
@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long?,
    val distanceMeters: Double,
    val movingMillis: Long,
    val totalMillis: Long,
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val lastAltitudeMeters: Double?,
    val lastBearingDegrees: Float?,
    /** TRY as plain decimal string; null when no fuel price was known. */
    val fuelCostTry: String?,
)

/** Sampled GPS track (on-device only). */
@Entity(
    tableName = "track_points",
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float?,
    val altitudeMeters: Double?,
    val accuracyMeters: Float?,
)

/** Single-row table (id = 1): the last saved parking spot. */
@Entity(tableName = "parked_location")
data class ParkedEntity(
    @PrimaryKey val id: Int = 1,
    val latitude: Double,
    val longitude: Double,
    val savedAt: Long,
    val note: String?,
)

@Dao
interface TripDao {
    @Insert suspend fun insert(trip: TripEntity): Long
    @Update suspend fun update(trip: TripEntity)
    @Query("SELECT * FROM trips WHERE id = :id") suspend fun byId(id: Long): TripEntity?
    @Query("SELECT * FROM trips WHERE endedAt IS NOT NULL ORDER BY startedAt DESC") fun observeFinished(): Flow<List<TripEntity>>
    @Query("SELECT * FROM trips WHERE endedAt IS NULL") suspend fun unfinished(): List<TripEntity>
    @Query("DELETE FROM trips WHERE endedAt IS NOT NULL") suspend fun deleteFinished()

    @Insert suspend fun insertPoint(point: TrackPointEntity)
    @Query("SELECT * FROM track_points WHERE tripId = :tripId ORDER BY timeMillis") suspend fun points(tripId: Long): List<TrackPointEntity>
    @Query("SELECT MAX(timeMillis) FROM track_points WHERE tripId = :tripId") suspend fun lastPointTime(tripId: Long): Long?
    @Query("SELECT COUNT(*) FROM track_points") suspend fun pointCount(): Int
}

@Dao
interface ParkedDao {
    @Upsert suspend fun save(p: ParkedEntity)
    @Query("SELECT * FROM parked_location WHERE id = 1") fun observe(): Flow<ParkedEntity?>
    @Query("DELETE FROM parked_location") suspend fun clear()
}

@Database(entities = [TripEntity::class, TrackPointEntity::class, ParkedEntity::class], version = 1, exportSchema = true)
abstract class TripDatabase : RoomDatabase() {
    abstract fun tripDao(): TripDao
    abstract fun parkedDao(): ParkedDao

    companion object {
        const val NAME = "innova_trips.db"
    }
}
