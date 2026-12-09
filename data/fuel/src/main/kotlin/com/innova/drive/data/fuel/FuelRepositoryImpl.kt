package com.innova.drive.data.fuel

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassQueryBuilder
import com.innova.drive.core.network.overpass.OverpassResponse
import com.innova.drive.core.network.overpass.TagSelector
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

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
 * Station list: cached 10 min (30 min in low-data mode), stale copy up to 7 days on failure.
 * A station gets prices only when its brand has a verified source for the query point's region; otherwise
 * `prices` is empty and the UI shows "Fiyat bilgisi yok". Price failures never fail the station list.
 */
@Singleton
class FuelRepositoryImpl @Inject constructor(
    private val overpass: OverpassClient,
    private val cache: CacheStore,
    private val prices: FuelPriceService,
    private val memory: FuelPriceMemory,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : FuelRepository {

    override suspend fun nearbyStations(query: FuelQuery, forceRefresh: Boolean): DataResult<List<FuelStation>> {
        val appSettings = runCatching { settings.settings.first() }.getOrNull()
        val lowData = appSettings?.lowDataMode ?: false
        val preferred = query.preferredBrands.ifEmpty { appSettings?.preferredBrands.orEmpty() }
        val radius = query.radiusMeters.coerceIn(MIN_RADIUS, MAX_RADIUS)
        val center = query.center
        val cell = String.format(Locale.US, "%.3f,%.3f", Math.round(center.latitude * 200) / 200.0, Math.round(center.longitude * 200) / 200.0)
        val stations = cachedFetch(
            cache = cache,
            key = "fuel:stations:v1:$cell:$radius",
            serializer = OverpassResponse.serializer(),
            nowMillis = time.nowMillis(),
            ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            maxStaleMillis = MAX_STALE_MS,
            fetch = { overpass.query(OverpassQueryBuilder.around(center, radius, listOf(TagSelector("amenity", "fuel")))) },
            map = { it },
        )
        return when (stations) {
            is DataResult.Success -> DataResult.Success(build(stations.data, query, preferred, lowData, forceRefresh), stations.provenance)
            is DataResult.Error -> DataResult.Error(
                stations.error,
                stations.cached?.let { build(it, query, preferred, lowData, forceRefresh = false) },
                stations.cachedProvenance,
            )
        }
    }

    private suspend fun build(
        response: OverpassResponse,
        query: FuelQuery,
        preferred: Set<String>,
        lowData: Boolean,
        forceRefresh: Boolean,
    ): List<FuelStation> {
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
            prices.pricesFor(query.center, brands, query.fuelType, lowData, forceRefresh)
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
        withPrices.firstNotNullOfOrNull { it.priceFor(query.fuelType) }?.let { runCatching { memory.record(it) } }
        return FuelSorter.sort(withPrices, query.fuelType, query.sort, preferred)
    }

    companion object {
        const val SOURCE = "OpenStreetMap (Overpass)"
        const val TTL_MS = 10 * 60_000L
        const val TTL_LOW_DATA_MS = 30 * 60_000L
        const val MAX_STALE_MS = 7 * 24 * 60 * 60_000L
        const val MAX_RESULTS = 60
        const val MIN_RADIUS = 500
        const val MAX_RADIUS = 25_000
    }
}
