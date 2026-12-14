package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FlowSegment
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.IncidentType
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TrafficIncident
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

/** Pure TomTom → domain mapping. */
object TrafficMapper {
    /** Congestion from current/free-flow speed ratio; a reported closure is STANDSTILL. */
    fun congestion(current: Int?, freeFlow: Int?, closed: Boolean?): CongestionLevel {
        if (closed == true) return CongestionLevel.STANDSTILL
        if (current == null || freeFlow == null || freeFlow <= 0 || current < 0) return CongestionLevel.UNKNOWN
        val ratio = current.toDouble() / freeFlow
        return when {
            ratio >= 0.85 -> CongestionLevel.FREE
            ratio >= 0.65 -> CongestionLevel.LIGHT
            ratio >= 0.45 -> CongestionLevel.MODERATE
            ratio >= 0.20 -> CongestionLevel.HEAVY
            else -> CongestionLevel.STANDSTILL
        }
    }

    fun flow(d: TomTomFlowResponse.FlowSegmentData?): FlowSegment? {
        val current = d?.currentSpeed ?: return null
        val free = d.freeFlowSpeed ?: return null
        // The Flow Segment API returns no street name.
        return FlowSegment(null, current, free, congestion(current, free, d.roadClosure), d.confidence)
    }

    /** TomTom iconCategory → [IncidentType]. */
    fun type(iconCategory: Int?): IncidentType = when (iconCategory) {
        1 -> IncidentType.ACCIDENT
        6 -> IncidentType.JAM
        7 -> IncidentType.LANE_CLOSED
        8 -> IncidentType.ROAD_CLOSED
        9 -> IncidentType.ROADWORKS
        2, 4, 5, 10, 11 -> IncidentType.WEATHER
        else -> IncidentType.OTHER
    }

    fun incident(i: TomTomIncidentsResponse.Incident, center: GeoPoint): TrafficIncident? {
        val p = i.properties ?: return null
        val points = i.geometry?.points().orEmpty()
        val nearest = points.minByOrNull { center.distanceTo(it) } ?: return null
        val description = p.events.mapNotNull { it.description?.trim()?.ifEmpty { null } }.distinct().joinToString(", ").ifEmpty { null }
        val road = p.roadNumbers.filter { it.isNotBlank() }.joinToString(", ").ifEmpty { null }
            ?: listOfNotNull(p.from, p.to).filter { it.isNotBlank() }.joinToString(" → ").ifEmpty { null }
        return TrafficIncident(
            id = p.id ?: "tomtom:${nearest.latitude},${nearest.longitude}:${p.iconCategory}",
            type = type(p.iconCategory ?: p.events.firstOrNull()?.iconCategory),
            description = description,
            roadName = road,
            location = nearest,
            distanceMeters = center.distanceTo(nearest),
            delaySeconds = p.delayInSeconds ?: p.delay,
            startTime = p.startTime?.let { runCatching { Instant.parse(it) }.getOrNull() },
            endTime = p.endTime?.let { runCatching { Instant.parse(it) }.getOrNull() },
        )
    }
}

@Serializable
data class StoredTraffic(val flow: TomTomFlowResponse.FlowSegmentData?, val incidents: TomTomIncidentsResponse)

/**
 * Optional detailed traffic from TomTom with the user's own key (SecretStore). No key → [AppError.MissingApiKey]
 * without any network request; the UIs render that case as the keyless traffic view (Google Maps traffic layer,
 * Ev/İş navigation via [com.innova.drive.core.model.FavoriteLocationRepository]), never as an error.
 * 401/403 → [AppError.InvalidApiKey]. Results are cached only briefly (2 min, 5 min in low-data mode;
 * stale ≤ 15 min) in line with TomTom's caching terms. No verified keyless traffic API exists (İBB unreachable
 * for verification, KGM has no official feed — docs/API_RESEARCH.md §6–§8, §12), so TomTom is the only data source.
 */
@Singleton
class TrafficRepositoryImpl @Inject constructor(
    private val client: TomTomTrafficClient,
    private val secrets: SecretStore,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    private val quota: TomTomQuota = TomTomQuota(null, kotlinx.serialization.json.Json, time),
) : TrafficRepository {

    override suspend fun summary(center: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<TrafficSummary> {
        val key = secrets.get(SecretKey.TOMTOM_API_KEY)?.trim()?.ifEmpty { null }
            ?: return DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val radius = radiusMeters.coerceIn(1_000, 49_000)
        val box = BoundingBox.around(center, radius)
        val cell = String.format(Locale.US, "%.3f,%.3f", Math.round(center.latitude * 200) / 200.0, Math.round(center.longitude * 200) / 200.0)
        val result = cachedFetch(
            cache = cache,
            key = "traffic:v1:$cell:$radius",
            serializer = StoredTraffic.serializer(),
            nowMillis = time.nowMillis(),
            ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            maxStaleMillis = MAX_STALE_MS,
            fetch = {
                // Local monthly budget (TomTomQuota): Incidents has only 2 500 free requests a month.
                if (!quota.tryAcquire(TomTomProduct.TRAFFIC_FLOW_SEGMENT) || !quota.tryAcquire(TomTomProduct.TRAFFIC_INCIDENTS)) {
                    throw com.innova.drive.core.network.HttpStatusException(429, null)
                }
                StoredTraffic(client.flow(center, key), client.incidents(box, key))
            },
            map = { map(it, center, radius) },
        )
        return if (result is DataResult.Error && result.error.let { it is AppError.Http && (it.code == 401 || it.code == 403) }) {
            DataResult.Error(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC))
        } else {
            result
        }
    }

    private fun map(s: StoredTraffic, center: GeoPoint, radius: Int): TrafficSummary {
        val incidents = s.incidents.incidents.asSequence()
            .mapNotNull { TrafficMapper.incident(it, center) }
            .filter { (it.distanceMeters ?: 0.0) <= radius * 1.5 }
            .distinctBy { it.id }
            .sortedBy { it.distanceMeters }
            .take(MAX_INCIDENTS)
            .toList()
        return TrafficSummary(center, TrafficMapper.flow(s.flow), incidents)
    }

    companion object {
        const val SOURCE = "TomTom Traffic"
        const val TTL_MS = 2 * 60_000L
        const val TTL_LOW_DATA_MS = 5 * 60_000L
        const val MAX_STALE_MS = 15 * 60_000L
        const val MAX_INCIDENTS = 50
    }
}
