package com.innova.drive.data.traffic.search

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.network.toAppError
import com.innova.drive.data.traffic.TomTomPlaceSearchRepository
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Place search used by phone and car: TomTom first (when the user has a key). When its answer is weak — empty, or no
 * name contains the query's distinctive word (TomTom answers "Şenser sitesi" only with "Şener …" places) — OSM
 * Nominatim (keyless) and, with the user's key, Yandex are asked in parallel and merged; duplicates (same name within
 * ~100 m) are dropped. Without a TomTom key the search is keyless. Fallbacks only run for queries of ≥ 3 letters; the
 * callers search on submit (car) or after a 700 ms debounce (phone), never per keystroke.
 */
@Singleton
class CompositePlaceSearchRepository internal constructor(
    private val primary: PlaceSearchRepository,
    private val fallbacks: List<FallbackPlaceSource>,
    private val time: TimeSource,
) : PlaceSearchRepository {

    @Inject constructor(
        tomTom: TomTomPlaceSearchRepository,
        nominatim: NominatimPlaceSource,
        yandex: YandexPlaceSource,
        time: TimeSource,
    ) : this(tomTom, listOf(nominatim, yandex), time)

    override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> {
        val q = query.trim()
        val p = primary.search(q, near)
        val primaryHits = (p as? DataResult.Success)?.data.orEmpty()
        if (SearchText.fold(q).length < NominatimPlaceSource.MIN_QUERY || !SearchText.isWeak(q, primaryHits)) return p

        val answers: List<Pair<FallbackPlaceSource, Result<List<SearchResult>?>>> = coroutineScope {
            fallbacks.map { src ->
                async {
                    src to try {
                        Result.success(src.search(q, near))
                    } catch (c: CancellationException) {
                        throw c
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                }
            }.awaitAll()
        }
        val extra = answers.mapNotNull { (src, r) -> r.getOrNull()?.takeIf { it.isNotEmpty() }?.let { src to it } }
        val merged = merge(q, primaryHits, extra.flatMap { it.second })
        val now = Instant.ofEpochMilli(time.nowMillis())
        if (merged.isNotEmpty()) {
            val sources = buildList {
                if (primaryHits.isNotEmpty()) add(TomTomPlaceSearchRepository.SOURCE)
                extra.forEach { add(it.first.sourceName) }
            }
            return DataResult.Success(merged, DataProvenance(sources.joinToString(" + "), now))
        }
        if (p is DataResult.Error && p.error !is AppError.MissingApiKey) return p
        // Keyless search failed (offline, 429 …): report the first keyless failure rather than "no results".
        answers.firstOrNull { it.second.isFailure }?.let { (_, r) ->
            return DataResult.Error(requireNotNull(r.exceptionOrNull()) { "failure has an exception" }.toAppError())
        }
        return DataResult.Success(emptyList(), DataProvenance(fallbacks.firstOrNull()?.sourceName ?: TomTomPlaceSearchRepository.SOURCE, now))
    }

    companion object {
        const val DUPLICATE_METERS = 100.0
        const val MAX_RESULTS = 15

        /**
         * Hits whose name contains the distinctive word come first (primary before fallback), then the other primary
         * hits, then the other fallback hits; a result with the same folded name as an earlier one within [DUPLICATE_METERS] is dropped. Pure.
         */
        fun merge(query: String, primary: List<SearchResult>, extra: List<SearchResult>): List<SearchResult> {
            val token = SearchText.distinctiveToken(query)
            val ordered = if (token == null) {
                primary + extra
            } else {
                val (p1, p2) = primary.partition { SearchText.matches(it, token) }
                val (e1, e2) = extra.partition { SearchText.matches(it, token) }
                p1 + e1 + p2 + e2
            }
            val out = ArrayList<SearchResult>()
            for (r in ordered) {
                val name = SearchText.fold(r.name)
                val dup = out.any { o -> o.id == r.id || (SearchText.fold(o.name) == name && o.location.distanceTo(r.location) <= DUPLICATE_METERS) }
                if (!dup) out += r
                if (out.size >= MAX_RESULTS) break
            }
            return out
        }
    }
}
