package com.innova.drive.core.network

import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.GeoPoint
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A data source that can warm its cache for an area. Contributed by each data module with `@IntoSet`.
 * Must be cheap when the cache is already fresh (no request), never throw, and respect the source's etiquette.
 */
fun interface Prefetcher {
    suspend fun prefetch(near: GeoPoint)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PrefetchBindings {
    /** Declares the set so it is valid (empty) even when no data module contributes. */
    @Multibinds abstract fun prefetchers(): Set<Prefetcher>
}

/**
 * Warms places / pharmacy / speed limit / weather / fuel caches around a position, all sources in parallel, in the
 * application scope (fire-and-forget). Call it when Android Auto connects and when the app comes to the foreground,
 * so the first screen the driver opens is served from cache. Repeated calls for the same ~1 km cell within
 * [minIntervalMs] do nothing; each source is bounded by [perSourceTimeoutMs].
 */
@Singleton
class NearbyPrefetcher internal constructor(
    private val prefetchers: Set<Prefetcher>,
    private val scope: CoroutineScope,
    private val time: TimeSource,
    private val minIntervalMs: Long,
    private val perSourceTimeoutMs: Long,
) {
    @Inject constructor(
        prefetchers: Set<@JvmSuppressWildcards Prefetcher>,
        @ApplicationScope scope: CoroutineScope,
        time: TimeSource,
    ) : this(prefetchers, scope, time, MIN_INTERVAL_MS, PER_SOURCE_TIMEOUT_MS)

    private var lastCell: String? = null
    private var lastAt = 0L
    private var running: Job? = null

    /** Returns the background job, or null when skipped (same cell recently, or a prefetch still running). */
    fun prefetch(near: GeoPoint): Job? {
        val cell = String.format(Locale.US, "%.2f,%.2f", near.latitude, near.longitude)
        val now = time.nowMillis()
        synchronized(this) {
            if (running?.isActive == true) return null
            if (cell == lastCell && now - lastAt in 0 until minIntervalMs) return null
            lastCell = cell
            lastAt = now
            val job = scope.launch {
                prefetchers.forEach { p ->
                    launch {
                        try {
                            withTimeoutOrNull(perSourceTimeoutMs) { p.prefetch(near) }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (_: Throwable) {
                            // Warming is best effort; the screen will ask again.
                        }
                    }
                }
            }
            running = job
            return job
        }
    }

    /** Same as [prefetch] once [location] (e.g. a last-known fix) is available; nothing when it returns null. */
    fun prefetch(location: suspend () -> GeoPoint?): Job = scope.launch {
        val here = try {
            location()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            null
        } ?: return@launch
        prefetch(here)?.join()
    }

    companion object {
        const val MIN_INTERVAL_MS = 5 * 60_000L
        const val PER_SOURCE_TIMEOUT_MS = 45_000L
    }
}
