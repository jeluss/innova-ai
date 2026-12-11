package com.innova.drive.core.network

import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import java.io.InterruptedIOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer

/**
 * Freshness rules of one cached source.
 * - age < [ttlMillis]: served without touching the network (`provenance.fromCache = true`).
 * - age < [serveStaleMillis]: served at once with its real `fetchedAt` while a background refresh runs
 *   (stale-while-revalidate). 0 disables this: the network is asked first.
 * - age ≤ [maxStaleMillis]: returned only inside [DataResult.Error.cached] when the network fails.
 * [graceMillis]: single-shot reads give the network this long to beat a stale copy before returning the copy.
 */
data class CachePolicy(
    val ttlMillis: Long,
    val serveStaleMillis: Long = 0,
    val maxStaleMillis: Long = Long.MAX_VALUE,
    val graceMillis: Long = DEFAULT_GRACE_MS,
) {
    companion object {
        const val DEFAULT_GRACE_MS = 1_000L
    }
}

/** Everything [cacheFirst]/[cacheFirstFlow] need to read, refresh and map one cache entry. */
class CacheFirstRequest<T, R>(
    val cache: CacheStore,
    val key: String,
    val serializer: KSerializer<T>,
    val nowMillis: Long,
    val policy: CachePolicy,
    val forceRefresh: Boolean,
    val sourceName: String,
    val fetch: suspend () -> T,
    /** May throw (missing fields, …) → treated like a fetch failure; a payload that cannot be mapped is never stored. */
    val map: (T) -> R,
)

/**
 * Single-shot cache-first read: fresh cache → immediately; stale-but-recent cache → the network gets
 * [CachePolicy.graceMillis], otherwise the stale copy is returned (labelled by its own `fetchedAt`) and the refresh keeps
 * running in the background so the next read is fresh; no usable cache → waits for the network. Identical refreshes
 * already in flight are shared ([CacheStore.refresh]).
 */
suspend fun <T, R> cacheFirst(request: CacheFirstRequest<T, R>): DataResult<R> = with(request) {
    val cached = cache.read(key, serializer)
    if (!forceRefresh && cached != null && cached.isFresh(nowMillis, policy.ttlMillis)) {
        mapOrNull(cached.value)?.let { return DataResult.Success(it, provenance(cached.savedAtMillis, fromCache = true)) }
    }
    val refresh = startRefresh()
    val stale = staleToServe(cached)
    if (stale != null) {
        // Real time on purpose: this waits for a real network call.
        val outcome = withContext(Dispatchers.Default) { withTimeoutOrNull(policy.graceMillis) { refresh.outcome() } }
            ?: return DataResult.Success(stale, provenance(cached!!.savedAtMillis, fromCache = true))
        return result(outcome, cached)
    }
    return result(refresh.outcome(), cached)
}

/**
 * Streaming variant for screens: emits a fresh cache entry and completes; otherwise emits a recent stale copy at
 * once (if any) and then the network result — [DataResult.Success], or [DataResult.Error] carrying the last good copy
 * (≤ [CachePolicy.maxStaleMillis]) so the UI can show it with "Son güncelleme".
 */
fun <T, R> cacheFirstFlow(request: CacheFirstRequest<T, R>): Flow<DataResult<R>> = flow {
    with(request) {
        val cached = cache.read(key, serializer)
        if (!forceRefresh && cached != null && cached.isFresh(nowMillis, policy.ttlMillis)) {
            val fresh = mapOrNull(cached.value)
            if (fresh != null) {
                emit(DataResult.Success(fresh, provenance(cached.savedAtMillis, fromCache = true)))
                return@flow
            }
        }
        val refresh = startRefresh()
        staleToServe(cached)?.let { emit(DataResult.Success(it, provenance(cached!!.savedAtMillis, fromCache = true))) }
        emit(result(refresh.outcome(), cached))
    }
}

/** Starts (or joins) the background refresh of [CacheFirstRequest.key]; resolves to the raw payload. */
fun <T, R> CacheFirstRequest<T, R>.startRefresh(): Deferred<T> = cache.refresh(key) {
    val fresh = fetch()
    map(fresh) // validate before storing
    cache.write(key, fresh, serializer, nowMillis)
    fresh
}

private fun <T, R> CacheFirstRequest<T, R>.mapOrNull(value: T): R? = try {
    map(value)
} catch (c: CancellationException) {
    throw c
} catch (_: Throwable) {
    null
}

private fun <T, R> CacheFirstRequest<T, R>.staleToServe(cached: CacheEntry<T>?): R? {
    if (forceRefresh || cached == null) return null
    val age = cached.ageMillis(nowMillis)
    if (age < 0 || age >= policy.serveStaleMillis) return null
    return mapOrNull(cached.value)
}

private fun <T, R> CacheFirstRequest<T, R>.provenance(savedAt: Long, fromCache: Boolean) =
    DataProvenance(sourceName, Instant.ofEpochMilli(savedAt), fromCache)

private fun <T, R> CacheFirstRequest<T, R>.result(outcome: Result<T>, cached: CacheEntry<T>?): DataResult<R> {
    val failure = outcome.exceptionOrNull() ?: run {
        val mapped = try {
            map(outcome.getOrThrow())
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            return failed(t, cached)
        }
        return DataResult.Success(mapped, provenance(nowMillis, fromCache = false))
    }
    return failed(failure, cached)
}

private fun <T, R> CacheFirstRequest<T, R>.failed(t: Throwable, cached: CacheEntry<T>?): DataResult<R> {
    val usable = cached?.takeIf { it.ageMillis(nowMillis) <= policy.maxStaleMillis }
    val stale = usable?.let { e -> mapOrNull(e.value)?.let { it to e } }
    return DataResult.Error(
        error = t.toAppError(),
        cached = stale?.first,
        cachedProvenance = stale?.second?.let { provenance(it.savedAtMillis, fromCache = true) },
    )
}

/** Awaits a shared refresh; its failure becomes a value, the caller's own cancellation still propagates. */
suspend fun <T> Deferred<T>.outcome(): Result<T> = try {
    Result.success(await())
} catch (c: CancellationException) {
    // Either the caller was cancelled (rethrow) or the shared job itself was cancelled (store shut down) → failure.
    if (currentCoroutineContext()[Job]?.isActive == false) throw c
    Result.failure(InterruptedIOException("refresh cancelled"))
} catch (t: Throwable) {
    Result.failure(t)
}
