package com.innova.drive.data.fuel

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.network.CacheFirstRequest
import com.innova.drive.core.network.CachePolicy
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cacheFirst
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.source.FuelPriceSource
import java.io.InterruptedIOException
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    /** Sources that failed (for diagnostics; their cached copy, if any, is still in [byBrand]). */
    val failures: Map<String, AppError>,
    /** True when every relevant source answered from fresh data (no stale copy, no failure). */
    val complete: Boolean = true,
)

/**
 * Resolves the region of a point (Nominatim, cached per ~1 km cell) and collects brand prices from the verified sources.
 * Distributor (BRAND_DISTRICT) sources win over EPDK (REGIONAL_AVERAGE), which only fills brand/fuel pairs still
 * missing. All relevant sources are asked in parallel, each with its own deadline ([DISTRIBUTOR_TIMEOUT_MS],
 * [FALLBACK_TIMEOUT_MS]), and the list waits at most [PRICE_WAIT_MS] for any of them; EPDK starts at once for brands no distributor covers and afterwards only for pairs a failed
 * distributor left open. Each source+region result is cached (6 h, 12 h in low-data mode); a copy up to 12 h old is used
 * at once while it is refreshed in the background, and a failed refresh falls back to the last copy younger than 48 h.
 * Every price keeps its own `updatedAt`. Nothing is ever estimated.
 */
@Singleton
class FuelPriceService @Inject constructor(
    private val geocoder: ReverseGeocoder,
    private val cache: CacheStore,
    private val sources: List<@JvmSuppressWildcards FuelPriceSource>,
    private val time: TimeSource,
) {
    internal var graceMs: Long = CachePolicy.DEFAULT_GRACE_MS
    /** Longest the station list waits for one price publisher (see [load]). */
    internal var waitMs: Long = PRICE_WAIT_MS

    private fun regionKey(point: GeoPoint) = String.format(Locale.US, "fuel:region:v1:%.2f,%.2f", point.latitude, point.longitude)

    /**
     * Region of [point]; resolved regions are kept per ~1 km cell so prices still attach offline.
     * Null when the region cannot be resolved (geocoder unreachable and never cached, outside Turkey).
     */
    suspend fun regionFor(point: GeoPoint): FuelRegion? {
        val key = regionKey(point)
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

    /** Region of [point] from cache only (no network). */
    suspend fun cachedRegionFor(point: GeoPoint): FuelRegion? = cache.read(regionKey(point), FuelRegion.serializer())?.value

    /**
     * Prices for [brands] in the region of [point]. [cacheOnly]: no network at all — only cached source results up to
     * [SERVE_STALE_MS] old (used for the instant first emission of a screen); [RegionPrices.complete] tells whether
     * every relevant source was fresh.
     */
    suspend fun pricesFor(
        point: GeoPoint,
        brands: Set<String>,
        wanted: FuelType,
        lowData: Boolean,
        forceRefresh: Boolean,
        cacheOnly: Boolean = false,
    ): RegionPrices? {
        if (brands.isEmpty()) return null
        val region = (if (cacheOnly) cachedRegionFor(point) else regionFor(point)) ?: return null
        val merged = linkedMapOf<String, MutableMap<FuelType, FuelPrice>>()
        val failures = linkedMapOf<String, AppError>()
        var complete = true

        fun absorb(loaded: Loaded) {
            loaded.error?.let { failures[loaded.source.id] = it }
            if (!loaded.fresh) complete = false
            for ((brand, prices) in loaded.prices.orEmpty()) {
                if (brand !in brands) continue
                val slot = merged.getOrPut(brand) { linkedMapOf() }
                for (p in prices) {
                    val old = slot[p.fuelType]
                    if (old == null || rank(p.kind) < rank(old.kind)) slot[p.fuelType] = p
                }
            }
        }

        val (distributors, fallbacks) = sources.partition { it.kind != PriceKind.REGIONAL_AVERAGE }
        val relevant = distributors.filter { d -> d.brands.any { it in brands } }
        // Brands no distributor can price for the wanted fuel: their EPDK request need not wait for the distributors.
        val uncovered = brands.filter { b -> relevant.none { b in it.brands && wanted in it.fuelTypes } }.toSet()
        val early = fallbacks.filter { f -> wanted in f.fuelTypes && f.brands.any { it in uncovered } }
        coroutineScope {
            val first = (relevant + early).map { source -> async { load(source, region, lowData, forceRefresh, cacheOnly) } }
            first.awaitAll().forEach(::absorb)
        }
        val late = fallbacks.filter { f ->
            f !in early && wanted in f.fuelTypes && brands.any { it in f.brands && merged[it]?.containsKey(wanted) != true }
        }
        if (late.isNotEmpty()) {
            coroutineScope { late.map { source -> async { load(source, region, lowData, forceRefresh, cacheOnly) } }.awaitAll() }.forEach(::absorb)
        }
        return RegionPrices(region, merged.mapValues { it.value.values.toList() }, failures, complete)
    }

    private class Loaded(val source: FuelPriceSource, val prices: Map<String, List<FuelPrice>>?, val error: AppError?, val fresh: Boolean)

    private suspend fun load(
        source: FuelPriceSource,
        region: FuelRegion,
        lowData: Boolean,
        forceRefresh: Boolean,
        cacheOnly: Boolean,
    ): Loaded {
        val now = time.nowMillis()
        val ttl = if (lowData) TTL_LOW_DATA_MS else TTL_MS
        val key = "fuel:prices:v1:${source.id}:${region.key}"
        if (cacheOnly) {
            val entry = cache.read(key, StoredSourcePrices.serializer())?.takeIf { it.ageMillis(now) in 0 until SERVE_STALE_MS }
            return Loaded(source, entry?.let { decode(it.value) }, null, fresh = entry?.isFresh(now, ttl) == true)
        }
        val timeout = if (source.kind == PriceKind.REGIONAL_AVERAGE) FALLBACK_TIMEOUT_MS else DISTRIBUTOR_TIMEOUT_MS
        // The list does not wait longer than waitMs for one publisher: a slower answer still lands in the cache (the
        // refresh runs in the cache's scope) and is used next time; meanwhile its last copy (≤ 48 h) or nothing.
        val result = withContext(Dispatchers.Default) { withTimeoutOrNull(waitMs) { cacheFirst(request(source, region, key, now, ttl, forceRefresh, timeout)) } }
            ?: run {
                val last = cache.read(key, StoredSourcePrices.serializer())?.takeIf { it.ageMillis(now) in 0..MAX_STALE_MS }
                return Loaded(source, last?.let { decode(it.value) }, AppError.Timeout, fresh = false)
            }
        return when (result) {
            is DataResult.Success -> Loaded(source, result.data, null, fresh = true)
            is DataResult.Error -> Loaded(source, result.cached, result.error, fresh = false)
        }
    }

    private fun decode(stored: StoredSourcePrices) = stored.brands.mapValues { (_, l) -> l.mapNotNull(StoredPrice::toModel) }

    private fun request(
        source: FuelPriceSource,
        region: FuelRegion,
        key: String,
        now: Long,
        ttl: Long,
        forceRefresh: Boolean,
        timeout: Long,
    ): CacheFirstRequest<StoredSourcePrices, Map<String, List<FuelPrice>>> =
            CacheFirstRequest(
                cache = cache,
                key = key,
                serializer = StoredSourcePrices.serializer(),
                nowMillis = now,
                policy = CachePolicy(ttl, serveStaleMillis = SERVE_STALE_MS, maxStaleMillis = MAX_STALE_MS, graceMillis = graceMs),
                forceRefresh = forceRefresh,
                sourceName = source.displayName,
                fetch = {
                    // Runs in the cache's background scope (real time): a slow publisher cannot hold the screen.
                    withTimeoutOrNull(timeout) {
                        StoredSourcePrices(source.fetch(region, now).mapValues { (_, l) -> l.map(StoredPrice::of) })
                    } ?: throw InterruptedIOException("${source.id} timeout")
                },
                map = ::decode,
            )

    companion object {
        const val TTL_MS = 6 * 60 * 60_000L
        const val TTL_LOW_DATA_MS = 12 * 60 * 60_000L
        /** A source result up to this old is used at once (each price shows its own `updatedAt`) while it is refreshed. */
        const val SERVE_STALE_MS = 12 * 60 * 60_000L
        const val MAX_STALE_MS = 48 * 60 * 60_000L
        const val PRICE_WAIT_MS = 6_000L
        const val DISTRIBUTOR_TIMEOUT_MS = 10_000L
        /** EPDK's SOAP service is slow; measured > 45 s without answer on 2026-12-10. */
        const val FALLBACK_TIMEOUT_MS = 20_000L

        fun rank(kind: PriceKind): Int = when (kind) {
            PriceKind.STATION -> 0
            PriceKind.BRAND_DISTRICT -> 1
            PriceKind.REGIONAL_AVERAGE -> 2
        }
    }
}
