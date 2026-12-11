package com.innova.drive.data.fuel

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheFirstRequest
import com.innova.drive.core.network.CachePolicy
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.Prefetcher
import com.innova.drive.core.network.cacheFirst
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassQueryBuilder
import com.innova.drive.core.network.overpass.OverpassResponse
import com.innova.drive.core.network.overpass.TagSelector
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/**
 * Last known price per fuel type, persisted so the trip recorder can estimate a trip's fuel cost offline.
 * Records the price of the nearest priced station of each fuel-station lookup.
 */
@Singleton
class FuelPriceMemory @Inject constructor(private val cache: CacheStore) {
    suspend fun latest(type: FuelType): FuelPrice? = cache.read(key(type), StoredPrice.serializer())?.value?.toModel()

    suspend fun record(price: FuelPrice) {
        cache.write(key(price.fuelType), StoredPrice.of(price), StoredPrice.serializer(), price.updatedAt.toEpochMilli())
    }

    private fun key(type: FuelType) = "fuel:latest:v1:${type.name}"
}

/**
 * Nearby fuel stations from OpenStreetMap (Overpass) with brand prices from [FuelPriceService].
 * Station list: cache-first per ~500 m cell — fresh 10 min (30 min in low-data mode), a copy ≤ 24 h old is shown at once
 * while it is refreshed, stale copy up to 7 days on failure. The station query and the region lookup run in parallel.
 * A station gets prices only when its brand has a verified source for the query point's region; otherwise `prices` is
 * empty and the UI shows "Fiyat bilgisi yok". Price failures never fail the station list.
 */
@Singleton
class FuelRepositoryImpl @Inject constructor(
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val prices: FuelPriceService,
    private val memory: FuelPriceMemory,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : FuelRepository, Prefetcher {
    internal var graceMs: Long = CachePolicy.DEFAULT_GRACE_MS

    override suspend fun nearbyStations(query: FuelQuery, forceRefresh: Boolean): DataResult<List<FuelStation>> = coroutineScope {
        val ctx = context(query)
        // Region (Nominatim, cached per ~1 km cell) resolves while Overpass answers.
        val region = async { prices.regionFor(query.center) }
        val stations = cacheFirst(stationsRequest(query, ctx, forceRefresh))
        region.await()
        withPrices(stations, query, ctx, forceRefresh, cacheOnly = false)
    }

    /**
     * First emission from cache only (stations ≤ 24 h, prices ≤ 12 h, each with its own timestamps) when a cached station
     * list exists; then — unless everything was fresh — the full result as [nearbyStations] computes it.
     */
    override fun observeNearbyStations(query: FuelQuery, forceRefresh: Boolean): Flow<DataResult<List<FuelStation>>> = flow {
        val ctx = context(query)
        if (!forceRefresh) {
            val request = stationsRequest(query, ctx, forceRefresh = false)
            val entry = cache.read(request.key, request.serializer)
            val age = entry?.ageMillis(request.nowMillis)
            if (entry != null && age != null && age in 0 until request.policy.serveStaleMillis) {
                val stationsFresh = age < request.policy.ttlMillis
                val provenance = DataProvenance(SOURCE, Instant.ofEpochMilli(entry.savedAtMillis), fromCache = true)
                val built = build(entry.value, query, ctx, forceRefresh = false, cacheOnly = true)
                emit(DataResult.Success(built.stations, provenance))
                if (stationsFresh && built.complete) return@flow
            }
        }
        emit(nearbyStations(query, forceRefresh))
    }

    /** Warms the station list and prices around [near] for the default fuel type and radius. */
    override suspend fun prefetch(near: GeoPoint) {
        val type = runCatching { settings.settings.first().defaultFuelType }.getOrNull() ?: FuelType.GASOLINE
        nearbyStations(FuelQuery(center = near, fuelType = type), forceRefresh = false)
    }

    private class Context(val lowData: Boolean, val preferred: Set<String>)

    private suspend fun context(query: FuelQuery): Context {
        val appSettings = runCatching { settings.settings.first() }.getOrNull()
        return Context(appSettings?.lowDataMode ?: false, query.preferredBrands.ifEmpty { appSettings?.preferredBrands.orEmpty() })
    }

    private fun stationsRequest(query: FuelQuery, ctx: Context, forceRefresh: Boolean): CacheFirstRequest<OverpassResponse, OverpassResponse> {
        val radius = query.radiusMeters.coerceIn(MIN_RADIUS, MAX_RADIUS)
        val center = query.center
        val cell = String.format(Locale.US, "%.3f,%.3f", Math.round(center.latitude * 200) / 200.0, Math.round(center.longitude * 200) / 200.0)
        return CacheFirstRequest(
            cache = cache,
            key = "fuel:stations:v1:$cell:$radius",
            serializer = OverpassResponse.serializer(),
            nowMillis = time.nowMillis(),
            policy = CachePolicy(
                ttlMillis = if (ctx.lowData) TTL_LOW_DATA_MS else TTL_MS,
                serveStaleMillis = SERVE_STALE_MS,
                maxStaleMillis = MAX_STALE_MS,
                graceMillis = graceMs,
            ),
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            fetch = { overpass.query(OverpassQueryBuilder.around(center, radius, listOf(TagSelector("amenity", "fuel"))), near = center) },
            map = { it },
        )
    }

    private suspend fun withPrices(
        stations: DataResult<OverpassResponse>,
        query: FuelQuery,
        ctx: Context,
        forceRefresh: Boolean,
        cacheOnly: Boolean,
    ): DataResult<List<FuelStation>> = when (stations) {
        is DataResult.Success -> DataResult.Success(build(stations.data, query, ctx, forceRefresh, cacheOnly).stations, stations.provenance)
        is DataResult.Error -> DataResult.Error(
            stations.error,
            stations.cached?.let { build(it, query, ctx, forceRefresh = false, cacheOnly).stations },
            stations.cachedProvenance,
        )
    }

    private class Built(val stations: List<FuelStation>, val complete: Boolean)

    private suspend fun build(
        response: OverpassResponse,
        query: FuelQuery,
        ctx: Context,
        forceRefresh: Boolean,
        cacheOnly: Boolean,
    ): Built {
        val radius = query.radiusMeters.coerceIn(MIN_RADIUS, MAX_RADIUS)
        val candidates = response.elements.asSequence()
            .filter { FuelStationMapper.sells(it.tags, query.fuelType) }
            .mapNotNull { e -> FuelStationMapper.toStation(e, query.center)?.let { it to e.tags } }
            .filter { it.first.distanceMeters <= radius * 1.05 }
            .distinctBy { it.first.id }
            .sortedBy { it.first.distanceMeters }
            .take(MAX_RESULTS)
            .toList()
        val brands = candidates.mapNotNull { it.first.brand }.toSet()
        val regionPrices = try {
            prices.pricesFor(query.center, brands, query.fuelType, ctx.lowData, forceRefresh, cacheOnly)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            null
        }
        val withPrices = candidates.map { (station, tags) ->
            val brand = station.brand
            if (brand == null || regionPrices == null || FuelStationMapper.outsideRegion(tags, regionPrices.region)) {
                station
            } else {
                station.copy(prices = regionPrices.byBrand[brand].orEmpty().sortedBy { it.fuelType.ordinal })
            }
        }
        if (!cacheOnly) withPrices.firstNotNullOfOrNull { it.priceFor(query.fuelType) }?.let { runCatching { memory.record(it) } }
        val complete = brands.isEmpty() || regionPrices?.complete == true
        return Built(FuelSorter.sort(withPrices, query.fuelType, query.sort, ctx.preferred), complete)
    }

    companion object {
        const val SOURCE = "OpenStreetMap (Overpass)"
        const val TTL_MS = 10 * 60_000L
        const val TTL_LOW_DATA_MS = 30 * 60_000L
        const val SERVE_STALE_MS = 24 * 60 * 60_000L
        const val MAX_STALE_MS = 7 * 24 * 60 * 60_000L
        const val MAX_RESULTS = 60
        const val MIN_RADIUS = 500
        const val MAX_RADIUS = 25_000
    }
}
