package com.innova.drive.data.trip

import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelMath
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.data.fuel.FuelPriceMemory
import com.innova.drive.data.trip.db.TrackPointEntity
import com.innova.drive.data.trip.db.TripDao
import com.innova.drive.data.trip.db.TripEntity
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Records the active trip from high-accuracy location updates while a trip is running. Runs in the
 * application scope, so it records while the app process is alive (the media/car services keep it alive while
 * driving); it does NOT start a foreground service of its own. History stays on the device (Room).
 */
@Singleton
class TripRecorder @Inject constructor(
    private val dao: TripDao,
    private val location: LocationProvider,
    private val settings: SettingsRepository,
    private val fuelPrices: FuelPriceMemory,
    private val time: TimeSource,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val _active = MutableStateFlow<TripStats?>(null)
    val active: StateFlow<TripStats?> = _active.asStateFlow()

    private var job: Job? = null
    private var tripId: Long = 0
    private var acc: TripAccumulator? = null
    private var pricePerLiter: BigDecimal? = null
    private var consumption: Double = 6.5
    private var lastPersistMillis = 0L
    private var lastPoint: TrackPointEntity? = null
    private var recovered = false

    /** Closes trips left open by a process death (end = last track point, or start). Idempotent. */
    suspend fun recoverUnfinished() = mutex.withLock { recoverLocked() }

    private suspend fun recoverLocked() {
        if (recovered) return
        recovered = true
        for (t in dao.unfinished()) {
            if (t.id == tripId && acc != null) continue
            val end = maxOf(dao.lastPointTime(t.id) ?: t.startedAt, t.startedAt)
            dao.update(t.copy(endedAt = end, totalMillis = end - t.startedAt))
        }
    }

    /** Starts a trip unless one is active or trip recording is disabled in settings. Returns the trip id or null. */
    suspend fun start(): Long? = mutex.withLock {
        recoverLocked()
        if (acc != null) return@withLock tripId
        val s = settings.settings.first()
        if (!s.tripRecordingEnabled) return@withLock null
        consumption = s.consumptionLPer100Km
        pricePerLiter = runCatching { fuelPrices.latest(s.defaultFuelType)?.pricePerLiter }.getOrNull()
        val now = time.nowMillis()
        val a = TripAccumulator(now)
        tripId = dao.insert(entity(0, a, now, endedAt = null))
        acc = a
        lastPersistMillis = now
        lastPoint = null
        _active.value = stats(tripId, a, now, endedAt = null)
        job = scope.launch {
            launch {
                // Recording switched off in settings while a trip is running → stop.
                settings.settings.collect { if (!it.tripRecordingEnabled) stop() }
            }
            location.locationUpdates(intervalMs = UPDATE_INTERVAL_MS, highAccuracy = true).collect { r ->
                if (r is DataResult.Success) onFix(r.data)
            }
        }
        tripId
    }

    /** Stops and stores the active trip. No-op when none is active. */
    suspend fun stop(): TripStats? {
        var running: Job? = null
        val stats = mutex.withLock {
            val a = acc ?: return null
            running = job
            job = null
            val now = time.nowMillis()
            val s = settings.settings.first()
            runCatching { fuelPrices.latest(s.defaultFuelType)?.pricePerLiter }.getOrNull()?.let { pricePerLiter = it }
            val end = maxOf(now, a.startedAtMillis)
            dao.update(entity(tripId, a, now, endedAt = end))
            acc = null
            _active.value = null
            stats(tripId, a, now, end)
        }
        running?.cancel()
        return stats
    }

    internal suspend fun onFix(fix: LocationFix) = mutex.withLock {
        val a = acc ?: return@withLock
        if (!a.add(fix)) return@withLock
        val now = time.nowMillis()
        val prev = lastPoint
        if (prev == null || fix.timeMillis - prev.timeMillis >= SAMPLE_MIN_MS ||
            GeoPoint(prev.latitude, prev.longitude).distanceTo(fix.point) >= SAMPLE_MIN_METERS
        ) {
            val p = TrackPointEntity(
                tripId = tripId, timeMillis = fix.timeMillis, latitude = fix.point.latitude, longitude = fix.point.longitude,
                speedKmh = fix.speedKmh, altitudeMeters = fix.altitudeMeters, accuracyMeters = fix.accuracyMeters,
            )
            dao.insertPoint(p)
            lastPoint = p
        }
        if (now - lastPersistMillis >= PERSIST_EVERY_MS) {
            dao.update(entity(tripId, a, now, endedAt = null))
            lastPersistMillis = now
        }
        lastSpeedKmh = fix.speedKmh
        _active.value = stats(tripId, a, now, endedAt = null)
    }

    private var lastSpeedKmh: Float? = null

    private fun cost(distanceMeters: Double): BigDecimal? =
        pricePerLiter?.let { FuelMath.tripCost(distanceMeters / 1000.0, consumption, it) }

    private fun entity(id: Long, a: TripAccumulator, now: Long, endedAt: Long?) = TripEntity(
        id = id,
        startedAt = a.startedAtMillis,
        endedAt = endedAt,
        distanceMeters = a.distanceMeters,
        movingMillis = a.movingMillis,
        totalMillis = a.totalMillis(endedAt ?: now),
        averageSpeedKmh = a.averageSpeedKmh,
        maxSpeedKmh = a.maxSpeedKmh,
        lastAltitudeMeters = a.altitudeMeters,
        lastBearingDegrees = a.bearingDegrees,
        fuelCostTry = cost(a.distanceMeters)?.toPlainString(),
    )

    private fun stats(id: Long, a: TripAccumulator, now: Long, endedAt: Long?) = TripStats(
        id = id,
        startedAt = Instant.ofEpochMilli(a.startedAtMillis),
        endedAt = endedAt?.let(Instant::ofEpochMilli),
        distanceMeters = a.distanceMeters,
        movingDuration = Duration.ofMillis(a.movingMillis),
        totalDuration = Duration.ofMillis(a.totalMillis(endedAt ?: now)),
        averageSpeedKmh = a.averageSpeedKmh,
        maxSpeedKmh = a.maxSpeedKmh,
        currentAltitudeMeters = a.altitudeMeters,
        currentBearingDegrees = a.bearingDegrees,
        estimatedFuelCostTry = cost(a.distanceMeters),
        currentSpeedKmh = if (endedAt == null) lastSpeedKmh else null,
    )

    companion object {
        const val UPDATE_INTERVAL_MS = 2_000L
        const val SAMPLE_MIN_MS = 10_000L
        const val SAMPLE_MIN_METERS = 25.0
        const val PERSIST_EVERY_MS = 15_000L

        fun toStats(e: TripEntity) = TripStats(
            id = e.id,
            startedAt = Instant.ofEpochMilli(e.startedAt),
            endedAt = e.endedAt?.let(Instant::ofEpochMilli),
            distanceMeters = e.distanceMeters,
            movingDuration = Duration.ofMillis(e.movingMillis),
            totalDuration = Duration.ofMillis(e.totalMillis),
            averageSpeedKmh = e.averageSpeedKmh,
            maxSpeedKmh = e.maxSpeedKmh,
            currentAltitudeMeters = e.lastAltitudeMeters,
            currentBearingDegrees = e.lastBearingDegrees,
            estimatedFuelCostTry = e.fuelCostTry?.toBigDecimalOrNull(),
        )
    }
}
