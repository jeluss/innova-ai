package com.innova.drive.data.trip

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationPermission
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.data.fuel.FuelPriceMemory
import com.innova.drive.data.trip.db.TripDatabase
import com.innova.drive.data.trip.db.TripEntity
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TripRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: TripDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var memory: FuelPriceMemory
    private var now = T0
    private val GPS = DataProvenance("GPS", Instant.ofEpochMilli(T0))

    private val settings = object : SettingsRepository {
        val state = MutableStateFlow(AppSettings(consumptionLPer100Km = 6.5))
        override val settings = state
        override suspend fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }

    private val fixes = MutableSharedFlow<DataResult<LocationFix>>(extraBufferCapacity = 64)
    private var subscriptions = 0
    private val location = object : LocationProvider {
        override val permission: StateFlow<LocationPermission> = MutableStateFlow(LocationPermission.PRECISE)
        override fun refreshPermission() = Unit
        override suspend fun currentLocation(maxAgeMs: Long, timeoutMs: Long) = error("unused")
        override fun locationUpdates(intervalMs: Long, highAccuracy: Boolean): Flow<DataResult<LocationFix>> {
            assertTrue(highAccuracy)
            subscriptions++
            return fixes
        }
    }

    private lateinit var recorder: TripRecorder
    private lateinit var repo: TripRepositoryImpl

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TripDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        memory = FuelPriceMemory(CacheStore(tmp.root, Json))
        val time = TimeSource { now }
        recorder = TripRecorder(db.tripDao(), location, settings, memory, time, scope)
        repo = TripRepositoryImpl(recorder, db.tripDao(), db.parkedDao(), time)
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun drive(fromSecond: Int, toSecond: Int) = runBlocking {
        for (i in fromSecond..toSecond) {
            now = T0 + i * 10_000L
            recorder.onFix(fix(i * 10L, 39.9 + i * 0.0009, speedMs = 10f, altitude = 900.0, bearing = 90f))
        }
    }

    @Test fun recordsTripWithFuelCostAndStoresHistory() = runBlocking {
        memory.record(FuelPrice(FuelType.GASOLINE, BigDecimal("72.50"), PriceKind.BRAND_DISTRICT, Instant.ofEpochMilli(T0), "Shell"))
        repo.startTrip()
        val live = repo.activeTrip.first()!!
        assertEquals(0.0, live.distanceMeters, 0.0)
        drive(0, 10) // 10 × ~100 m at 36 km/h
        val active = repo.activeTrip.first()!!
        assertEquals(1000.8, active.distanceMeters, 1.0)
        assertEquals(36.0, active.maxSpeedKmh, 0.01)
        assertEquals(900.0, active.currentAltitudeMeters!!, 0.0)
        assertEquals(90f, active.currentBearingDegrees!!, 0f)
        assertEquals(36f, active.currentSpeedKmh!!, 0.01f)
        // 1.0008 km × 6.5 L/100 km × 72.50 TRY/L
        assertEquals(BigDecimal("4.72"), active.estimatedFuelCostTry)
        now = T0 + 120_000
        repo.stopTrip()
        assertNull(repo.activeTrip.first())
        val history = repo.history.first()
        assertEquals(1, history.size)
        val t = history.single()
        assertEquals(Instant.ofEpochMilli(T0), t.startedAt)
        assertEquals(Instant.ofEpochMilli(T0 + 120_000), t.endedAt)
        assertEquals(120L, t.totalDuration.seconds)
        assertEquals(100L, t.movingDuration.seconds)
        assertEquals(BigDecimal("4.72"), t.estimatedFuelCostTry)
        // Track sampled: every 10 s / ≥ 25 m → all 11 fixes kept.
        assertEquals(11, db.tripDao().points(t.id).size)
        // Finished trips carry no live speed; their path comes back in order for the map.
        assertNull(t.currentSpeedKmh)
        val track = repo.track(t.id)
        assertEquals(11, track.size)
        assertEquals(39.9, track.first().point.latitude, 1e-9)
        assertTrue(track.zipWithNext().all { (a, b) -> a.timeMillis < b.timeMillis })
        assertEquals(36f, track.first().speedKmh!!, 0.01f)
        assertTrue(repo.track(9_999).isEmpty())
    }

    @Test fun noFuelPriceMeansNoCost() = runBlocking {
        repo.startTrip()
        drive(0, 3)
        assertNull(repo.activeTrip.first()!!.estimatedFuelCostTry)
        repo.stopTrip()
        assertNull(repo.history.first().single().estimatedFuelCostTry)
    }

    @Test fun disabledSettingPreventsRecording() = runBlocking {
        settings.state.value = AppSettings(tripRecordingEnabled = false)
        repo.startTrip()
        assertNull(repo.activeTrip.first())
        assertEquals(0, subscriptions)
    }

    @Test fun disablingWhileActiveStopsTrip() = runBlocking {
        repo.startTrip()
        withTimeout(5_000) { while (subscriptions == 0) kotlinx.coroutines.delay(10) }
        settings.state.value = settings.state.value.copy(tripRecordingEnabled = false)
        withTimeout(5_000) { repo.activeTrip.first { it == null } }
        assertEquals(1, repo.history.first().size)
    }

    @Test fun consumesLocationUpdatesWhileActive() = runBlocking {
        repo.startTrip()
        withTimeout(5_000) { while (subscriptions == 0) kotlinx.coroutines.delay(10) }
        fixes.emit(DataResult.Success(fix(0, 39.9, speedMs = 10f), GPS))
        fixes.emit(DataResult.Error(com.innova.drive.core.model.AppError.LocationUnavailable))
        fixes.emit(DataResult.Success(fix(10, 39.9 + 0.0009, speedMs = 10f), GPS))
        val t = withTimeout(5_000) { repo.activeTrip.first { (it?.distanceMeters ?: 0.0) > 0 } }!!
        assertEquals(100.0, t.distanceMeters, 1.0)
        repo.stopTrip()
    }

    @Test fun startTwiceKeepsOneTripAndStopWithoutTripIsNoop() = runBlocking {
        repo.stopTrip()
        repo.startTrip()
        val id = repo.activeTrip.first()!!.id
        repo.startTrip()
        assertEquals(id, repo.activeTrip.first()!!.id)
        repo.stopTrip()
        assertEquals(1, repo.history.first().size)
    }

    @Test fun unfinishedTripFromCrashIsClosed() = runBlocking {
        val id = db.tripDao().insert(TripEntity(0, T0 - 3_600_000, null, 5_000.0, 600_000, 0, 30.0, 80.0, null, null, null))
        db.tripDao().insertPoint(com.innova.drive.data.trip.db.TrackPointEntity(tripId = id, timeMillis = T0 - 3_000_000, latitude = 39.9, longitude = 32.8, speedKmh = null, altitudeMeters = null, accuracyMeters = 5f))
        val h = repo.history.first { it.isNotEmpty() }
        assertEquals(Instant.ofEpochMilli(T0 - 3_000_000), h.single().endedAt)
        assertEquals(5_000.0, h.single().distanceMeters, 0.0)
    }

    @Test fun deleteHistoryKeepsActiveTrip() = runBlocking {
        repo.startTrip(); repo.stopTrip()
        repo.startTrip(); repo.stopTrip()
        repo.startTrip()
        assertEquals(2, repo.history.first().size)
        repo.deleteHistory()
        assertTrue(repo.history.first().isEmpty())
        assertNotNull(repo.activeTrip.first())
        repo.stopTrip()
        assertEquals(1, repo.history.first().size)
    }

    @Test fun parkedLocationSavedAndReplaced() = runBlocking {
        assertNull(repo.lastParkedLocation.first())
        repo.saveParkedLocation(GeoPoint(39.91, 32.85), "  B2 kat, 14  ")
        now += 1_000
        repo.saveParkedLocation(GeoPoint(39.92, 32.86))
        val p = repo.lastParkedLocation.first()!!
        assertEquals(GeoPoint(39.92, 32.86), p.location)
        assertNull(p.note)
        assertEquals(Instant.ofEpochMilli(T0 + 1_000), p.savedAt)
    }
}
