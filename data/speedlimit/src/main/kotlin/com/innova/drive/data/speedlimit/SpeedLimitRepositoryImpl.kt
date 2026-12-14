package com.innova.drive.data.speedlimit

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.CachePolicy
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.Prefetcher
import com.innova.drive.core.network.outcome
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.toAppError
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Speed limits and mapped speed cameras from OpenStreetMap via the shared [OverpassClient] (mirror failover, hedging,
 * backoff on 429/504, identical requests shared).
 *
 * Tiles: 0.01° × 0.01° (≈ 1.1 × 0.85 km in Türkiye) queried with a ~55 m margin, so ways just across the edge are
 * still candidates. A tile is fetched only when the position enters a tile that is neither in memory nor on disk
 * (CacheStore, TTL 7 days / 30 days low-data — road data changes rarely). An expired tile is used at once if the
 * network does not answer within [graceMs], while the refresh completes in the background. While moving, the tile
 * ~45 s ahead (from bearing and speed) is loaded in the background before the car gets there. A tile that failed is
 * not retried before its backoff (30 s, 60 s, … ≤ 10 min) expires, so a dead network does not hammer Overpass.
 * Lookups never wait behind another tile's download.
 * Privacy: only the tile bounding box is sent, never the precise position; nothing is logged.
 */
@Singleton
class SpeedLimitRepositoryImpl @Inject constructor(
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val locationProvider: LocationProvider,
    private val time: TimeSource,
) : SpeedLimitRepository, Prefetcher {
    /** Minimum time between two lookups in [observe]. */
    internal var minIntervalMs: Long = 3_000
    internal var tileBackoff = Backoff(baseDelayMs = 30_000, maxDelayMs = 10 * 60_000L)
    internal var graceMs: Long = CachePolicy.DEFAULT_GRACE_MS
    internal var prefetchAhead: Boolean = true

    private class Loaded(val tile: RoadTile, val savedAt: Long)
    private class Failure(val count: Int, val retryAt: Long, val error: AppError)

    private val mutex = Mutex()
    private val memory = object : LinkedHashMap<String, Loaded>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Loaded>?) = size > MAX_TILES_IN_MEMORY
    }
    private val failures = HashMap<String, Failure>()

    override suspend fun lookup(query: SpeedLimitQuery, forceRefresh: Boolean): DataResult<SpeedLimitReading> {
        val key = tileKey(query.point.latitude, query.point.longitude)
        val loaded = loadTile(key, forceRefresh)
        if (prefetchAhead) aheadKey(query)?.takeIf { it != key }?.let(::warm)
        val now = time.nowMillis()
        val reading = loaded.tile?.let { tile ->
            val m = RoadMatcher.match(tile.tile, query)
            SpeedLimitReading(m.status, m.limit, m.road, m.cameras, Instant.ofEpochMilli(now))
        }
        val provenance = loaded.tile?.let { DataProvenance(SOURCE, Instant.ofEpochMilli(it.savedAt), fromCache = loaded.fromCache) }
        return when {
            loaded.error == null && reading != null -> DataResult.Success(reading, provenance!!)
            else -> DataResult.Error(loaded.error ?: AppError.NoData, reading, provenance?.copy(fromCache = true))
        }
    }

    /** Loads the tile around [near] into the cache (no-op while it is fresh or backing off). */
    override suspend fun prefetch(near: GeoPoint) {
        warm(tileKey(near.latitude, near.longitude)).outcome()
    }

    private class TileLoad(val tile: Loaded?, val fromCache: Boolean, val error: AppError?)

    private suspend fun ttl(): Long {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        return if (lowData) TTL_LOW_DATA_MS else TTL_MS
    }

    /** Memory, then disk. */
    private suspend fun cached(key: String): Loaded? =
        mutex.withLock { memory[key] } ?: cache.read(cacheKey(key), RoadTileResponse.serializer())
            ?.let { Loaded(RoadTile.from(it.value), it.savedAtMillis) }
            ?.also { loaded -> mutex.withLock { memory.putIfAbsent(key, loaded) } }

    private suspend fun loadTile(key: String, force: Boolean): TileLoad {
        val now = time.nowMillis()
        val ttl = ttl()
        val known = cached(key)
        if (known != null && !force && now - known.savedAt in 0 until ttl) return TileLoad(known, fromCache = true, error = null)
        val stale = known?.takeIf { now - it.savedAt <= MAX_STALE_MS }
        mutex.withLock { failures[key] }?.let { f -> if (now < f.retryAt) return TileLoad(stale, fromCache = true, error = f.error) }
        val job = cache.refresh(cacheKey(key)) { fetch(key) }
        val outcome = if (stale != null && !force) {
            // Real time: an expired tile (roads rarely change) is good enough while the refresh runs.
            withContext(Dispatchers.Default) { withTimeoutOrNull(graceMs) { job.outcome() } }
                ?: return TileLoad(stale, fromCache = true, error = null)
        } else {
            job.outcome()
        }
        return outcome.fold(
            onSuccess = { TileLoad(it, fromCache = false, error = null) },
            onFailure = { t -> TileLoad(stale, fromCache = true, error = mutex.withLock { failures[key]?.error } ?: t.toAppError()) },
        )
    }

    /** Downloads [key]; runs in the cache's background scope, so it completes even when the caller moves on. */
    private suspend fun fetch(key: String): Loaded {
        val now = time.nowMillis()
        try {
            val (ty, tx) = key.split(':').map { it.toLong() }
            val near = GeoPoint(((ty + 0.5) * TILE_DEG).coerceIn(-90.0, 90.0), ((tx + 0.5) * TILE_DEG).coerceIn(-180.0, 180.0))
            val response = overpass.query(tileQuery(key), RoadTileResponse.serializer(), near)
            response.remark?.takeIf { it.contains("error", ignoreCase = true) }?.let { throw UnexpectedResponseException("overpass remark") }
            cache.write(cacheKey(key), response, RoadTileResponse.serializer(), now)
            val fresh = Loaded(RoadTile.from(response), now)
            mutex.withLock {
                memory[key] = fresh
                failures.remove(key)
            }
            return fresh
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            val error = t.toAppError()
            mutex.withLock {
                val count = (failures[key]?.count ?: 0) + 1
                failures[key] = Failure(count, now + tileBackoff.delayFor(count - 1), error)
            }
            throw t
        }
    }

    /** Starts a background load of [key] unless it is fresh or backing off; returns the running job, if any. */
    private fun warm(key: String) = cache.refresh("${cacheKey(key)}:warm") {
        val now = time.nowMillis()
        val known = cached(key)
        val fresh = known != null && now - known.savedAt in 0 until ttl()
        val backingOff = mutex.withLock { failures[key] }?.let { now < it.retryAt } == true
        if (!fresh && !backingOff) cache.refresh(cacheKey(key)) { fetch(key) }.outcome()
    }

    /** Tile the car reaches in ~45 s at its current speed and heading (300 m … 1.5 km ahead); null when not moving. */
    private fun aheadKey(query: SpeedLimitQuery): String? {
        val bearing = query.bearingDegrees ?: return null
        val speedMs = (query.speedKmh ?: return null) / 3.6
        if (speedMs < 2.0) return null
        val distance = (speedMs * AHEAD_SECONDS).coerceIn(300.0, 1_500.0)
        val rad = Math.toRadians(bearing.toDouble())
        val dLat = distance * cos(rad) / 111_320.0
        val dLon = distance * sin(rad) / (111_320.0 * cos(Math.toRadians(query.point.latitude)).coerceAtLeast(0.01))
        return tileKey(query.point.latitude + dLat, query.point.longitude + dLon)
    }

    override fun observe(positions: Flow<SpeedLimitQuery>): Flow<DataResult<SpeedLimitReading>> =
        throttled(positions.map { Input.Position(it) })

    override fun observeCurrentLocation(): Flow<DataResult<SpeedLimitReading>> =
        throttled(
            locationProvider.locationUpdates(intervalMs = 2_000, highAccuracy = true).map { r ->
                when (r) {
                    is DataResult.Success -> Input.Position(
                        SpeedLimitQuery(r.data.point, r.data.bearingDegrees, r.data.speedKmh, r.data.accuracyMeters, r.data.timeMillis),
                    )
                    is DataResult.Error -> Input.Failed(r.error)
                }
            },
        )

    private sealed interface Input {
        data class Position(val query: SpeedLimitQuery) : Input
        data class Failed(val error: AppError) : Input
    }

    /**
     * At most one lookup per [minIntervalMs], always for the newest sample (a conflated channel drops samples that
     * arrive while a lookup or the pause runs). A running lookup is never cancelled by newer samples, so a slow
     * Overpass request still completes. Results pass through [SpeedLimitStabilizer]. Cold: starts on collect, stops on cancel.
     */
    private fun throttled(inputs: Flow<Input>): Flow<DataResult<SpeedLimitReading>> = channelFlow {
        // One stabiliser per collection: a short GPS/network hiccup keeps the confirmed value (see SpeedLimitStabilizer).
        val stabilizer = SpeedLimitStabilizer()
        val latest = Channel<Input>(Channel.CONFLATED)
        launch {
            try {
                inputs.collect { latest.send(it) }
            } finally {
                latest.close()
            }
        }
        for (input in latest) {
            val started = time.nowMillis()
            when (input) {
                // Fix age is judged when the lookup starts: a slow tile download must not make the fix look stale.
                is Input.Position -> send(stabilizer.accept(lookup(input.query), input.query, started))
                is Input.Failed -> send(stabilizer.accept(DataResult.Error(input.error), null, started))
            }
            val wait = started + minIntervalMs - time.nowMillis()
            delay(wait.coerceIn(0, minIntervalMs))
        }
    }

    companion object {
        const val SOURCE = "OpenStreetMap (Overpass)"
        const val TILE_DEG = 0.01
        const val MARGIN_DEG = 0.0005
        const val TTL_MS = 7L * 24 * 60 * 60_000L
        const val TTL_LOW_DATA_MS = 30L * 24 * 60 * 60_000L
        const val MAX_STALE_MS = 90L * 24 * 60 * 60_000L
        private const val MAX_TILES_IN_MEMORY = 9
        private const val AHEAD_SECONDS = 45.0

        fun tileKey(lat: Double, lon: Double): String = "${floor(lat / TILE_DEG).toLong()}:${floor(lon / TILE_DEG).toLong()}"

        private fun cacheKey(tileKey: String) = "speedlimit:tile:v1:$tileKey"

        /** Overpass QL for a tile: drivable ways with full geometry, then speed cameras / enforcement relations. */
        fun tileQuery(tileKey: String): String {
            val (ty, tx) = tileKey.split(':').map { it.toLong() }
            val s = ty * TILE_DEG - MARGIN_DEG
            val w = tx * TILE_DEG - MARGIN_DEG
            val n = (ty + 1) * TILE_DEG + MARGIN_DEG
            val e = (tx + 1) * TILE_DEG + MARGIN_DEG
            val bbox = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", s, w, n, e)
            val highways = RoadMatcher.DRIVABLE.sorted().joinToString("|")
            return "[out:json][timeout:15][bbox:$bbox];" +
                "way[\"highway\"~\"^($highways)$\"];out tags geom qt;" +
                "(node[\"highway\"=\"speed_camera\"];relation[\"type\"=\"enforcement\"][\"enforcement\"~\"^(maxspeed|average_speed)$\"];);" +
                "out tags center qt;"
        }
    }
}
