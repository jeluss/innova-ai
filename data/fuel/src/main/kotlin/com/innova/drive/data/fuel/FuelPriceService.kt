package com.innova.drive.data.fuel

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.source.FuelPriceSource
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** Serializable form of [FuelPrice] for the file cache. */
@Serializable
data class StoredPrice(val fuelType: String, val price: String, val kind: String, val updatedAtMillis: Long, val source: String) {
    fun toModel(): FuelPrice? = runCatching {
        FuelPrice(FuelType.valueOf(fuelType), BigDecimal(price), PriceKind.valueOf(kind), Instant.ofEpochMilli(updatedAtMillis), source)
    }.getOrNull()

    companion object {
        fun of(p: FuelPrice) = StoredPrice(p.fuelType.name, p.pricePerLiter.toPlainString(), p.kind.name, p.updatedAt.toEpochMilli(), p.sourceName)
    }
}

@Serializable
data class StoredSourcePrices(val brands: Map<String, List<StoredPrice>>)

/** Prices found for one region: brand key → prices (at most one per fuel type, best kind first). */
data class RegionPrices(
    val region: FuelRegion,
    val byBrand: Map<String, List<FuelPrice>>,
    /** Sources that failed and had no usable cached copy (for diagnostics; prices of other sources still apply). */
    val failures: Map<String, AppError>,
)

/**
 * Resolves the region of a point (Nominatim) and collects brand prices from the verified sources.
 * Distributor (BRAND_DISTRICT) sources are asked first; EPDK (REGIONAL_AVERAGE) only fills brand/fuel pairs that
 * are still missing. Requests run sequentially; each source+region result is cached (6 h, 12 h in low-data mode)
 * and a failed refresh falls back to the last copy younger than 48 h. Nothing is ever estimated.
 */
@Singleton
class FuelPriceService @Inject constructor(
    private val geocoder: ReverseGeocoder,
    private val cache: CacheStore,
    private val sources: List<@JvmSuppressWildcards FuelPriceSource>,
    private val time: TimeSource,
) {
    /**
     * Region of [point]; resolved regions are kept per ~1 km cell so prices still attach offline.
     * Null when the region cannot be resolved (geocoder unreachable and never cached, outside Turkey).
     */
    suspend fun regionFor(point: GeoPoint): FuelRegion? {
        val key = String.format(Locale.US, "fuel:region:v1:%.2f,%.2f", point.latitude, point.longitude)
        cache.read(key, FuelRegion.serializer())?.let { return it.value }
        val region = try {
            geocoder.reverse(point)?.let(FuelRegion::from)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            null
        } ?: return null
        cache.write(key, region, FuelRegion.serializer(), time.nowMillis())
        return region
    }

    suspend fun pricesFor(
        point: GeoPoint,
        brands: Set<String>,
        wanted: FuelType,
        lowData: Boolean,
        forceRefresh: Boolean,
    ): RegionPrices? {
        if (brands.isEmpty()) return null
        val region = regionFor(point) ?: return null
        val merged = linkedMapOf<String, MutableMap<FuelType, FuelPrice>>()
        val failures = linkedMapOf<String, AppError>()

        fun absorb(found: Map<String, List<FuelPrice>>) {
            for ((brand, prices) in found) {
                if (brand !in brands) continue
                val slot = merged.getOrPut(brand) { linkedMapOf() }
                for (p in prices) {
                    val old = slot[p.fuelType]
                    if (old == null || rank(p.kind) < rank(old.kind)) slot[p.fuelType] = p
                }
            }
        }

        val (distributors, fallbacks) = sources.partition { it.kind != PriceKind.REGIONAL_AVERAGE }
        for (source in distributors) {
            if (source.brands.none { it in brands }) continue
            load(source, region, lowData, forceRefresh, failures)?.let(::absorb)
        }
        for (source in fallbacks) {
            if (wanted !in source.fuelTypes) continue
            val missing = brands.filter { it in source.brands && merged[it]?.containsKey(wanted) != true }
            if (missing.isEmpty()) continue
            load(source, region, lowData, forceRefresh, failures)?.let(::absorb)
        }
        return RegionPrices(region, merged.mapValues { it.value.values.toList() }, failures)
    }

    private suspend fun load(
        source: FuelPriceSource,
        region: FuelRegion,
        lowData: Boolean,
        forceRefresh: Boolean,
        failures: MutableMap<String, AppError>,
    ): Map<String, List<FuelPrice>>? {
        val now = time.nowMillis()
        val result = cachedFetch(
            cache = cache,
            key = "fuel:prices:v1:${source.id}:${region.key}",
            serializer = StoredSourcePrices.serializer(),
            nowMillis = now,
            ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = source.displayName,
            maxStaleMillis = MAX_STALE_MS,
            fetch = { StoredSourcePrices(source.fetch(region, now).mapValues { (_, l) -> l.map(StoredPrice::of) }) },
            map = { stored -> stored.brands.mapValues { (_, l) -> l.mapNotNull(StoredPrice::toModel) } },
        )
        return when (result) {
            is DataResult.Success -> result.data
            is DataResult.Error -> {
                failures[source.id] = result.error
                result.cached
            }
        }
    }

    companion object {
        const val TTL_MS = 6 * 60 * 60_000L
        const val TTL_LOW_DATA_MS = 12 * 60 * 60_000L
        const val MAX_STALE_MS = 48 * 60 * 60_000L

        fun rank(kind: PriceKind): Int = when (kind) {
            PriceKind.STATION -> 0
            PriceKind.BRAND_DISTRICT -> 1
            PriceKind.REGIONAL_AVERAGE -> 2
        }
    }
}
