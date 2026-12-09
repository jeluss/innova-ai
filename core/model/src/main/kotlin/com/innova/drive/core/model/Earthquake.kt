package com.innova.drive.core.model

import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.Flow

/*
 * IMPORTANT — post-event information only.
 * Everything in this file describes earthquakes that HAVE ALREADY HAPPENED and were published by a seismological
 * agency (typically minutes after the event). This is NOT an earthquake early-warning system and must never be
 * presented as one. Every UI that shows these events or alerts must say so, e.g.
 * "Bu bir erken uyarı sistemi değildir; deprem olduktan sonra yayımlanan bilgidir."
 */

/** Publishing agency. */
enum class EarthquakeSource {
    /** T.C. İçişleri Bakanlığı AFAD Deprem Dairesi Başkanlığı (official national network). */
    AFAD,

    /** Boğaziçi Üniversitesi Kandilli Rasathanesi ve Deprem Araştırma Enstitüsü (KRDAE) BDTİM. */
    KANDILLI,
}

/** One agency's solution for an event. */
data class EarthquakeReport(
    val source: EarthquakeSource,
    /** Agency's own id (AFAD eventID; Kandilli has none → synthetic). */
    val sourceEventId: String,
    val time: Instant,
    val location: GeoPoint,
    val depthKm: Double,
    val magnitude: Double,
    /** "ML", "MW", "Mw", "MD" as published. */
    val magnitudeType: String,
    /** Place text as published ("Göksun (Kahramanmaraş)", "YANTEPE-GOKSUN (KAHRAMANMARAS)"). */
    val place: String,
    /** Agency's solution status if published (Kandilli: "İlksel" or "REVIZE01"); AFAD: "güncellendi" when isEventUpdate. */
    val solutionStatus: String?,
)

/**
 * An earthquake after cross-source de-duplication. The headline fields come from [primary] (AFAD preferred,
 * being the official authority); [reports] holds every agency's own values so the UI can show both magnitudes.
 */
data class Earthquake(
    /** Stable id of the primary report, e.g. "AFAD:736719". */
    val id: String,
    val time: Instant,
    val location: GeoPoint,
    val depthKm: Double,
    val magnitude: Double,
    val magnitudeType: String,
    val place: String,
    val province: String?,
    val district: String?,
    /** Great-circle distance from the query point; null when no location was given. */
    val distanceKm: Double?,
    val primary: EarthquakeSource,
    val reports: List<EarthquakeReport>,
)

data class EarthquakeFeed(
    /** Newest first. */
    val events: List<Earthquake>,
    /** Sources that failed in this refresh (feed is still usable when at least one source succeeded). */
    val failedSources: Map<EarthquakeSource, AppError>,
    /** Sources whose events in this feed came from cache. */
    val cachedSources: Set<EarthquakeSource>,
)

/**
 * User threshold for "significant nearby event" notifications. Defaults: M ≥ 4.5 within 200 km, only events
 * that happened in the last 60 minutes (so a first poll never alerts on day-old events).
 */
data class EarthquakeAlertThreshold(
    val minMagnitude: Double = DEFAULT_MIN_MAGNITUDE,
    val maxDistanceKm: Double = DEFAULT_MAX_DISTANCE_KM,
    val maxEventAgeMinutes: Long = DEFAULT_MAX_EVENT_AGE_MINUTES,
) {
    companion object {
        const val DEFAULT_MIN_MAGNITUDE = 4.5
        const val DEFAULT_MAX_DISTANCE_KM = 200.0
        const val DEFAULT_MAX_EVENT_AGE_MINUTES = 60L

        /** Poll interval defaults (WorkManager's own minimum for periodic work is 15 min). */
        const val DEFAULT_POLL_INTERVAL_MINUTES = 10L
        const val MIN_POLL_INTERVAL_MINUTES = 5L
        const val MAX_POLL_INTERVAL_MINUTES = 15L
        val DEFAULT = EarthquakeAlertThreshold()
    }
}

/** A significant nearby event — post-event information, NOT an early warning. */
data class EarthquakeAlert(val event: Earthquake, val threshold: EarthquakeAlertThreshold, val detectedAt: Instant)

/** Outcome of one poll, shaped for a WorkManager `CoroutineWorker`: [shouldRetry] → `Result.retry()`. */
data class EarthquakePollResult(
    /** Events that crossed the threshold and were not alerted before (persisted de-duplication). */
    val newAlerts: List<EarthquakeAlert>,
    /** Null when at least one source answered. */
    val error: AppError?,
    val shouldRetry: Boolean,
)

interface EarthquakeRepository {
    /**
     * Recent events from all enabled sources, merged and de-duplicated by time/location, newest first.
     * [near] is used only locally to compute distances (it is never sent to the agencies).
     */
    suspend fun recent(
        near: GeoPoint?,
        window: Duration = Duration.ofHours(24),
        minMagnitude: Double = 0.0,
        forceRefresh: Boolean = false,
    ): DataResult<EarthquakeFeed>
}

/**
 * Periodic check for significant nearby events. Pure Kotlin: call [pollOnce] from a WorkManager worker, or collect
 * [alerts] while the app is in the foreground. Post-event information only — NOT an early-warning system.
 */
interface EarthquakeAlertPoller {
    suspend fun pollOnce(near: GeoPoint?, threshold: EarthquakeAlertThreshold = EarthquakeAlertThreshold.DEFAULT): EarthquakePollResult

    /**
     * Polls every [interval] (clamped to 5–15 min) while collected; on failure waits with exponential backoff
     * (capped at 30 min). [location] is asked before every poll and may return null (no alert then).
     */
    fun alerts(
        location: suspend () -> GeoPoint?,
        threshold: Flow<EarthquakeAlertThreshold>,
        interval: Duration = Duration.ofMinutes(EarthquakeAlertThreshold.DEFAULT_POLL_INTERVAL_MINUTES),
    ): Flow<EarthquakeAlert>
}
