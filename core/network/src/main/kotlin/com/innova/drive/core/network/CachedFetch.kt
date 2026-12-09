package com.innova.drive.core.network

import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer

/**
 * Standard read-through policy for network repositories:
 * 1. a cache entry younger than [ttlMillis] is returned as Success (provenance.fromCache = true) unless [forceRefresh];
 * 2. otherwise [fetch] runs; the raw payload is stored and mapped;
 * 3. on any failure the last good payload (if not older than [maxStaleMillis]) is returned inside
 *    [DataResult.Error.cached] so the UI can show it labelled as stale.
 * [map] may throw (e.g. missing fields) → treated like a fetch failure.
 */
suspend fun <T, R> cachedFetch(
    cache: CacheStore,
    key: String,
    serializer: KSerializer<T>,
    nowMillis: Long,
    ttlMillis: Long,
    forceRefresh: Boolean,
    sourceName: String,
    maxStaleMillis: Long = Long.MAX_VALUE,
    fetch: suspend () -> T,
    map: (T) -> R,
): DataResult<R> {
    val cached = cache.read(key, serializer)
    if (!forceRefresh && cached != null && cached.isFresh(nowMillis, ttlMillis)) {
        val mapped = runCatching { map(cached.value) }.getOrNull()
        if (mapped != null) {
            return DataResult.Success(mapped, DataProvenance(sourceName, Instant.ofEpochMilli(cached.savedAtMillis), fromCache = true))
        }
    }
    return try {
        val fresh = fetch()
        val mapped = map(fresh)
        cache.write(key, fresh, serializer, nowMillis)
        DataResult.Success(mapped, DataProvenance(sourceName, Instant.ofEpochMilli(nowMillis), fromCache = false))
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        val usable = cached?.takeIf { it.ageMillis(nowMillis) <= maxStaleMillis }
        val stale = usable?.let { e -> runCatching { map(e.value) }.getOrNull()?.let { it to e } }
        DataResult.Error(
            error = t.toAppError(),
            cached = stale?.first,
            cachedProvenance = stale?.second?.let { DataProvenance(sourceName, Instant.ofEpochMilli(it.savedAtMillis), fromCache = true) },
        )
    }
}
