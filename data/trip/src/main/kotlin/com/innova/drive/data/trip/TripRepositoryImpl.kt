package com.innova.drive.data.trip

import android.content.Context
import androidx.room.Room
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.TrackPoint
import com.innova.drive.data.trip.db.ParkedDao
import com.innova.drive.data.trip.db.ParkedEntity
import com.innova.drive.data.trip.db.TripDao
import com.innova.drive.data.trip.db.TripDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** [TripRepository] backed by [TripRecorder] (live trip) and Room (history, parked location). On-device only. */
@Singleton
class TripRepositoryImpl @Inject constructor(
    private val recorder: TripRecorder,
    private val tripDao: TripDao,
    private val parkedDao: ParkedDao,
    private val time: TimeSource,
) : TripRepository {
    override val activeTrip: Flow<TripStats?> = recorder.active

    override val history: Flow<List<TripStats>> = tripDao.observeFinished()
        .onStart { recorder.recoverUnfinished() }
        .map { list -> list.map(TripRecorder::toStats) }

    override val lastParkedLocation: Flow<ParkedLocation?> = parkedDao.observe().map { e ->
        e?.let { ParkedLocation(GeoPoint(it.latitude, it.longitude), Instant.ofEpochMilli(it.savedAt), it.note) }
    }

    /** No-op when trip recording is disabled in settings or a trip is already running. */
    override suspend fun startTrip() {
        recorder.start()
    }

    override suspend fun stopTrip() {
        recorder.stop()
    }

    override suspend fun saveParkedLocation(location: GeoPoint, note: String?) {
        parkedDao.save(ParkedEntity(latitude = location.latitude, longitude = location.longitude, savedAt = time.nowMillis(), note = note?.trim()?.ifEmpty { null }))
    }

    /** Deletes finished trips and their track points; a running trip is kept. */
    override suspend fun deleteHistory() {
        tripDao.deleteFinished()
    }

    override suspend fun track(tripId: Long): List<TrackPoint> =
        tripDao.points(tripId).mapNotNull { p ->
            runCatching { TrackPoint(GeoPoint(p.latitude, p.longitude), p.timeMillis, p.speedKmh) }.getOrNull()
        }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TripModule {
    @Binds @Singleton abstract fun tripRepository(impl: TripRepositoryImpl): TripRepository

    companion object {
        @Provides @Singleton
        fun database(@ApplicationContext context: Context): TripDatabase =
            Room.databaseBuilder(context, TripDatabase::class.java, TripDatabase.NAME).build()

        @Provides fun tripDao(db: TripDatabase): TripDao = db.tripDao()
        @Provides fun parkedDao(db: TripDatabase): ParkedDao = db.parkedDao()
    }
}
