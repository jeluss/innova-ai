package com.innova.drive.data.earthquake

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EarthquakeAlert
import com.innova.drive.core.model.EarthquakeAlertPoller
import com.innova.drive.core.model.EarthquakeAlertThreshold
import com.innova.drive.core.model.EarthquakePollResult
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.CacheStore
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** An event we already alerted for (persisted so a process/worker restart does not alert twice). */
@Serializable
data class AlertedEvent(val timeMillis: Long, val lat: Double, val lon: Double, val magnitude: Double)

/**
 * "Significant nearby earthquake" checker. POST-EVENT information only — NOT an early-warning system: AFAD and
 * Kandilli publish solutions minutes after an event, and we poll every 5–15 minutes on top of that.
 *
 * WorkManager wiring (app module): a `CoroutineWorker` gets this via Hilt, reads the last known location and the
 * user's threshold, calls [pollOnce], posts one notification per [EarthquakePollResult.newAlerts] entry and returns
 * `Result.retry()` when [EarthquakePollResult.shouldRetry] (WorkManager then applies its own backoff).
 * Foreground alternative: collect [alerts].
 *
 * De-duplication: an event is alerted once even when the second agency publishes it later (fuzzy match by time,
 * epicentre and magnitude, see [EarthquakeMerger.sameEvent]); the alerted set is kept for 7 days in [CacheStore].
 */
@Singleton
class EarthquakeAlertPollerImpl @Inject constructor(
    private val repository: EarthquakeRepository,
    private val cache: CacheStore,
    private val time: TimeSource,
) : EarthquakeAlertPoller {
    /** Failure backoff for [alerts]: 1, 2, 4 … minutes (jittered), capped at 30 min. */
    internal var backoff = Backoff(baseDelayMs = 60_000, maxDelayMs = 30 * 60_000L)
    private val mutex = Mutex()

    override suspend fun pollOnce(near: GeoPoint?, threshold: EarthquakeAlertThreshold): EarthquakePollResult = mutex.withLock {
        if (near == null) return@withLock EarthquakePollResult(emptyList(), AppError.LocationUnavailable, shouldRetry = false)
        val now = time.nowMillis()
        val maxAge = Duration.ofMinutes(threshold.maxEventAgeMinutes.coerceIn(5, 24 * 60))
        // Query a bit more than maxAge so late-published events (agency delay) are still inside the window.
        val result = repository.recent(near, maxAge.plusMinutes(30), threshold.minMagnitude, forceRefresh = true)
        val feed = when (result) {
            is DataResult.Success -> result.data
            is DataResult.Error -> result.cached
        }
        val error = (result as? DataResult.Error)?.error
        if (feed == null) {
            return@withLock EarthquakePollResult(emptyList(), error ?: AppError.NoData, shouldRetry = error?.isTransient() ?: true)
        }
        val cutoff = now - maxAge.toMillis()
        val candidates = feed.events.filter { e ->
            e.magnitude >= threshold.minMagnitude &&
                e.distanceKm != null && e.distanceKm!! <= threshold.maxDistanceKm &&
                e.time.toEpochMilli() >= cutoff
        }
        val stored = cache.read(SEEN_KEY, SEEN_SERIALIZER)?.value.orEmpty()
        val seen = stored.filter { it.timeMillis >= now - SEEN_RETENTION_MS }
        val fresh = candidates.filter { e ->
            seen.none { s ->
                EarthquakeMerger.sameEvent(
                    s.timeMillis, GeoPoint(s.lat, s.lon), s.magnitude,
                    e.time.toEpochMilli(), e.location, e.magnitude,
                ) || e.reports.any { r ->
                    EarthquakeMerger.sameEvent(s.timeMillis, GeoPoint(s.lat, s.lon), s.magnitude, r.time.toEpochMilli(), r.location, r.magnitude)
                }
            }
        }
        if (fresh.isNotEmpty() || seen.size != stored.size) {
            val updated = seen + fresh.map { AlertedEvent(it.time.toEpochMilli(), it.location.latitude, it.location.longitude, it.magnitude) }
            cache.write(SEEN_KEY, updated.takeLast(MAX_SEEN), SEEN_SERIALIZER, now)
        }
        EarthquakePollResult(
            newAlerts = fresh.sortedBy { it.time }.map { EarthquakeAlert(it, threshold, Instant.ofEpochMilli(now)) },
            error = error,
            // Stale cache was used → the refresh itself failed; ask for a retry so a new event is not missed.
            shouldRetry = error != null && error.isTransient(),
        )
    }

    override fun alerts(
        location: suspend () -> GeoPoint?,
        threshold: Flow<EarthquakeAlertThreshold>,
        interval: Duration,
    ): Flow<EarthquakeAlert> = flow {
        val period = interval.toMillis().coerceIn(
            Duration.ofMinutes(EarthquakeAlertThreshold.MIN_POLL_INTERVAL_MINUTES).toMillis(),
            Duration.ofMinutes(EarthquakeAlertThreshold.MAX_POLL_INTERVAL_MINUTES).toMillis(),
        )
        var failures = 0
        while (true) {
            val result = pollOnce(runCatching { location() }.getOrNull(), threshold.first())
            result.newAlerts.forEach { emit(it) }
            val wait = if (result.shouldRetry) {
                backoff.delayFor(failures++).coerceAtMost(MAX_BACKOFF_MS)
            } else {
                failures = 0
                period
            }
            delay(wait)
        }
    }

    companion object {
        private const val SEEN_KEY = "earthquake:alerted:v1"
        private val SEEN_SERIALIZER = ListSerializer(AlertedEvent.serializer())
        private const val SEEN_RETENTION_MS = 7 * 24 * 60 * 60_000L
        private const val MAX_SEEN = 500
        private const val MAX_BACKOFF_MS = 30 * 60_000L
    }
}

/** Whether retrying later may succeed. */
internal fun AppError.isTransient(): Boolean = when (this) {
    AppError.NoNetwork, AppError.Timeout, is AppError.RateLimited, is AppError.Parse -> true
    is AppError.Http -> code == 408 || code >= 500
    else -> false
}
