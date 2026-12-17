package com.innova.drive.data.speedlimit.camera

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteCamera
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpeedCameraRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.outcome
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.toAppError
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Speed cameras from OpenStreetMap via the shared [OverpassClient] (failover, hedging, identical requests shared,
 * User-Agent from `:core:network`).
 *
 * The route's bounding area is split into 0.2° tiles ([CameraTiles], ≈ 22 × 17 km); each tile is one small Overpass
 * query (cameras + enforcement relations + their member nodes, ~5–15 KB) cached on disk for 7 days (30 days in
 * low-data mode), so a route is fetched once and later routes through the same area cost nothing. At most
 * [MAX_PARALLEL] tile downloads run at once (overpass-api.de allows 2 slots per IP); tiles are fetched in route order.
 * A failed tile is not retried before its backoff (30 s … 10 min) expires; an expired tile (≤ 90 days) is used when
 * the refresh fails. Privacy: only tile boxes are sent, never the route or the position.
 */
@Singleton
class SpeedCameraRepositoryImpl @Inject constructor(
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : SpeedCameraRepository {
    internal var tileBackoff = Backoff(baseDelayMs = 30_000, maxDelayMs = 10 * 60_000L)

    private class Failure(val count: Int, val retryAt: Long, val error: AppError)
    private class TileLoad(val response: CameraTileResponse?, val savedAt: Long?, val fromCache: Boolean, val error: AppError?)

    private val mutex = Mutex()
    private val failures = HashMap<String, Failure>()
    private val parallel = Semaphore(MAX_PARALLEL)

    override suspend fun camerasAlong(path: List<GeoPoint>, corridorMeters: Double): DataResult<List<RouteCamera>> {
        if (path.size < 2) return DataResult.Error(AppError.NoData)
        val corridor = corridorMeters.coerceIn(10.0, 500.0)
        val tiles = CameraTiles.forPath(path, corridor)
        if (tiles.size > MAX_TILES) return DataResult.Error(AppError.Unsupported("route too long: ${tiles.size} tiles"))
        return load(tiles) { CameraCorridor.along(path, it, corridor) }
    }

    override suspend fun camerasNear(center: GeoPoint, radiusMeters: Double): DataResult<List<RouteCamera>> {
        val radius = radiusMeters.coerceIn(1.0, MAX_RADIUS_M)
        return load(CameraTiles.forCircle(center, radius)) { CameraCorridor.near(center, radius, it) }
    }

    private suspend fun load(tiles: List<CameraTiles.Tile>, select: (CameraFeatures) -> List<RouteCamera>): DataResult<List<RouteCamera>> {
        val ttl = ttl()
        val loads = coroutineScope { tiles.map { t -> async { loadTile(t, ttl) } }.awaitAll() }
        val available = loads.filter { it.response != null }
        val features = CameraFeatures.from(available.mapNotNull { it.response })
        val cameras = select(features)
        val oldest = available.mapNotNull { it.savedAt }.minOrNull()
        val provenance = oldest?.let { DataProvenance(SOURCE, Instant.ofEpochMilli(it), fromCache = available.any { l -> l.fromCache }) }
        val error = loads.firstNotNullOfOrNull { it.error }
        return when {
            error == null && provenance != null -> DataResult.Success(cameras, provenance)
            provenance != null -> DataResult.Error(error ?: AppError.NoData, cameras, provenance.copy(fromCache = true))
            else -> DataResult.Error(error ?: AppError.NoData)
        }
    }

    private suspend fun ttl(): Long {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        return if (lowData) TTL_LOW_DATA_MS else TTL_MS
    }

    private suspend fun loadTile(tile: CameraTiles.Tile, ttl: Long): TileLoad {
        val now = time.nowMillis()
        val key = cacheKey(tile)
        val known = cache.read(key, CameraTileResponse.serializer())
        if (known != null && known.isFresh(now, ttl)) return TileLoad(known.value, known.savedAtMillis, fromCache = true, error = null)
        val stale = known?.takeIf { now - it.savedAtMillis <= MAX_STALE_MS }
        fun staleOr(error: AppError) = TileLoad(stale?.value, stale?.savedAtMillis, fromCache = true, error = error)
        mutex.withLock { failures[tile.key] }?.let { f -> if (now < f.retryAt) return staleOr(f.error) }
        // CacheStore.refresh shares a running download of the same tile between concurrent callers.
        val outcome = cache.refresh(key) { parallel.withPermit { fetch(tile) } }.outcome()
        return outcome.fold(
            onSuccess = { (response, savedAt) -> TileLoad(response, savedAt, fromCache = false, error = null) },
            onFailure = { t -> staleOr(mutex.withLock { failures[tile.key]?.error } ?: t.toAppError()) },
        )
    }

    private suspend fun fetch(tile: CameraTiles.Tile): Pair<CameraTileResponse, Long> {
        val now = time.nowMillis()
        try {
            val response = overpass.query(tileQuery(tile), CameraTileResponse.serializer(), tile.center)
            response.remark?.takeIf { it.contains("error", ignoreCase = true) }?.let { throw UnexpectedResponseException("overpass remark") }
            cache.write(cacheKey(tile), response, CameraTileResponse.serializer(), now)
            mutex.withLock { failures.remove(tile.key) }
            return response to now
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            val error = t.toAppError()
            mutex.withLock {
                val count = (failures[tile.key]?.count ?: 0) + 1
                failures[tile.key] = Failure(count, now + tileBackoff.delayFor(count - 1), error)
            }
            throw t
        }
    }

    companion object {
        const val SOURCE = "OpenStreetMap (Overpass)"
        const val TTL_MS = 7L * 24 * 60 * 60_000L
        const val TTL_LOW_DATA_MS = 30L * 24 * 60 * 60_000L
        const val MAX_STALE_MS = 90L * 24 * 60 * 60_000L
        const val MAX_PARALLEL = 2

        /** ≈ 1 500 km of route; longer requests should pass the remaining path in parts. */
        const val MAX_TILES = 120
        const val MAX_RADIUS_M = 25_000.0

        private fun cacheKey(tile: CameraTiles.Tile) = "speedcam:tile:v1:${tile.key}"

        /**
         * Overpass QL for one tile: camera nodes, enforcement relations (fixed / average speed / red light) and their
         * member nodes. `node(r)` is not limited by the global bbox, so sections crossing the tile edge stay whole.
         */
        fun tileQuery(tile: CameraTiles.Tile): String {
            val bbox = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", tile.south, tile.west, tile.north, tile.east)
            return "[out:json][timeout:25][bbox:$bbox];" +
                "node[\"highway\"=\"speed_camera\"];out qt;" +
                "rel[\"type\"=\"enforcement\"][\"enforcement\"~\"^(maxspeed|average_speed|traffic_signals)$\"];out body qt;" +
                "node(r);out qt;"
        }
    }
}
