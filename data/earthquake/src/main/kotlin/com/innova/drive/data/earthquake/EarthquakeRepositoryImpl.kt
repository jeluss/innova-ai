package com.innova.drive.data.earthquake

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.core.network.retryTransient
import java.time.Duration
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer

/** Which agencies are queried. Both are keyless; Kandilli's terms forbid commercial use (see KandilliClient). */
data class EarthquakeSourcesConfig(val afadEnabled: Boolean = true, val kandilliEnabled: Boolean = true)

/**
 * Recent earthquakes from AFAD (primary, official) and Kandilli (secondary), merged by [EarthquakeMerger].
 * POST-EVENT information only — not an early-warning system (see core/model Earthquake.kt).
 *
 * Each source has its own "last good result" cache: TTL 2 min (5 min in low-data mode); a failed source falls back
 * to its cached list (≤ 6 h) and is reported in [EarthquakeFeed.failedSources].
 */
@Singleton
class EarthquakeRepositoryImpl @Inject constructor(
    private val afad: AfadClient,
    private val kandilli: KandilliClient,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    private val config: EarthquakeSourcesConfig,
) : EarthquakeRepository {

    override suspend fun recent(near: GeoPoint?, window: Duration, minMagnitude: Double, forceRefresh: Boolean): DataResult<EarthquakeFeed> {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val now = time.nowMillis()
        val ttl = if (lowData) TTL_LOW_DATA_MS else TTL_MS
        val win = window.coerceIn(Duration.ofMinutes(15), Duration.ofDays(7))
        val minMag = minMagnitude.coerceAtLeast(0.0)
        val since = Instant.ofEpochMilli(now).minus(win)

        val (afadResult, kandilliResult) = coroutineScope {
            val a = async { if (config.afadEnabled) fetchAfad(now, win, minMag, ttl, forceRefresh) else null }
            val k = async { if (config.kandilliEnabled) fetchKandilli(now, ttl, forceRefresh) else null }
            a.await() to k.await()
        }
        if (afadResult == null && kandilliResult == null) return DataResult.Error(AppError.Unsupported("earthquake:no-source-enabled"))

        val failed = linkedMapOf<EarthquakeSource, AppError>()
        val fromCache = mutableSetOf<EarthquakeSource>()
        val provenances = mutableListOf<DataProvenance>()
        fun <T> unpack(source: EarthquakeSource, r: DataResult<List<T>>?): List<T>? = when (r) {
            null -> emptyList()
            is DataResult.Success -> {
                provenances += r.provenance
                if (r.provenance.fromCache) fromCache += source
                r.data
            }
            is DataResult.Error -> {
                failed[source] = r.error
                r.cached?.also { fromCache += source; r.cachedProvenance?.let(provenances::add) }
            }
        }
        val afadEvents = unpack(EarthquakeSource.AFAD, afadResult)
        val kandilliEvents = unpack(EarthquakeSource.KANDILLI, kandilliResult)

        fun keep(r: EarthquakeReport) = !r.time.isBefore(since) && r.magnitude >= minMag
        val events = EarthquakeMerger.merge(
            afad = afadEvents.orEmpty().filter { keep(it.report) },
            kandilli = kandilliEvents.orEmpty().filter(::keep),
            near = near,
        )
        val feed = EarthquakeFeed(events, failed, fromCache)
        val results = listOfNotNull(afadResult, kandilliResult)
        val anyFresh = results.any { it is DataResult.Success }
        val queried = listOfNotNull(afadResult?.let { EarthquakeSource.AFAD }, kandilliResult?.let { EarthquakeSource.KANDILLI })
        val provenance = DataProvenance(
            sourceName = queried.joinToString(" + ") { SOURCE_NAMES.getValue(it) },
            fetchedAt = provenances.minOfOrNull { it.fetchedAt } ?: Instant.ofEpochMilli(now),
            fromCache = provenances.isNotEmpty() && provenances.all { it.fromCache },
        )
        return if (anyFresh) {
            DataResult.Success(feed, provenance)
        } else {
            val hasCache = results.any { it is DataResult.Error && it.cached != null }
            DataResult.Error(
                error = failed[EarthquakeSource.AFAD] ?: failed.values.first(),
                cached = if (hasCache) feed else null,
                cachedProvenance = if (hasCache) provenance.copy(fromCache = true) else null,
            )
        }
    }

    private suspend fun fetchAfad(now: Long, window: Duration, minMag: Double, ttl: Long, force: Boolean): DataResult<List<AfadEvent>> =
        cachedFetch(
            cache = cache,
            key = String.format(Locale.US, "earthquake:afad:v1:%d:%.1f", window.toMinutes(), minMag),
            serializer = ListSerializer(AfadEventDto.serializer()),
            nowMillis = now,
            ttlMillis = ttl,
            forceRefresh = force,
            sourceName = SOURCE_NAMES.getValue(EarthquakeSource.AFAD),
            maxStaleMillis = MAX_STALE_MS,
            fetch = {
                val start = Instant.ofEpochMilli(now).minus(window)
                // End a little in the future: tolerates device clock skew (AFAD requires end > start).
                val end = Instant.ofEpochMilli(now).plus(Duration.ofMinutes(10))
                retryTransient(maxAttempts = 2) { afad.fetch(start, end, minMag) }
            },
            map = { rows -> rows.mapNotNull(AfadClient::map) },
        )

    private suspend fun fetchKandilli(now: Long, ttl: Long, force: Boolean): DataResult<List<EarthquakeReport>> =
        cachedFetch(
            cache = cache,
            key = "earthquake:kandilli:v1",
            serializer = ListSerializer(KandilliRow.serializer()),
            nowMillis = now,
            ttlMillis = ttl,
            forceRefresh = force,
            sourceName = SOURCE_NAMES.getValue(EarthquakeSource.KANDILLI),
            maxStaleMillis = MAX_STALE_MS,
            fetch = { retryTransient(maxAttempts = 2) { kandilli.fetch() } },
            map = { rows -> rows.mapNotNull(KandilliClient::map) },
        )

    companion object {
        const val TTL_MS = 2 * 60_000L
        const val TTL_LOW_DATA_MS = 5 * 60_000L
        const val MAX_STALE_MS = 6 * 60 * 60_000L

        /** Attribution names (both sources require citing them). */
        val SOURCE_NAMES = mapOf(
            EarthquakeSource.AFAD to "AFAD Deprem Dairesi Başkanlığı",
            EarthquakeSource.KANDILLI to "Boğaziçi Ü. Kandilli Rasathanesi ve DAE",
        )
    }
}
