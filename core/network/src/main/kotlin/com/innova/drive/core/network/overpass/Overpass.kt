package com.innova.drive.core.network.overpass

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.decodeJsonText
import com.innova.drive.core.network.fetchText
import com.innova.drive.core.network.isTransient
import java.io.InterruptedIOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class OverpassCenter(val lat: Double, val lon: Double)

/** One OSM element from `out center tags;`. Nodes carry lat/lon, ways/relations carry [center]. */
@Serializable
data class OverpassElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassCenter? = null,
    val tags: Map<String, String> = emptyMap(),
) {
    /** Stable id like "node/123". */
    val key: String get() = "$type/$id"

    fun point(): GeoPoint? {
        val la = lat ?: center?.lat ?: return null
        val lo = lon ?: center?.lon ?: return null
        return runCatching { GeoPoint(la, lo) }.getOrNull()
    }
}

@Serializable
data class OverpassResponse(val elements: List<OverpassElement> = emptyList())

/** OSM tag selector, e.g. `amenity=fuel`. */
data class TagSelector(val key: String, val value: String) {
    override fun toString(): String = "[\"${escape(key)}\"=\"${escape(value)}\"]"

    /** True when [tags] carry exactly this key/value. */
    fun matches(tags: Map<String, String>): Boolean = tags[key] == value

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}

/** Builds Overpass QL `around:` queries. */
object OverpassQueryBuilder {
    /**
     * Server-side limit. Small POI queries finish in well under a second; a small `[timeout:]` also gets a slot
     * sooner on a busy instance (the dispatcher admits requests by declared time/memory).
     */
    const val DEFAULT_TIMEOUT_SECONDS = 10

    /**
     * `out center tags qt`: only tags + one coordinate per element, in quadtile order (cheapest for the server).
     * No output limit by default: with `qt` a limit returns an arbitrary spatial subset, not the nearest elements.
     */
    fun around(
        center: GeoPoint,
        radiusMeters: Int,
        selectors: List<TagSelector>,
        timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
        limit: Int? = null,
    ): String {
        require(selectors.isNotEmpty()) { "at least one selector" }
        val r = radiusMeters.coerceIn(100, 50_000)
        val lat = String.format(Locale.US, "%.6f", center.latitude)
        val lon = String.format(Locale.US, "%.6f", center.longitude)
        val body = selectors.joinToString("") { "nwr$it(around:$r,$lat,$lon);" }
        val out = if (limit != null) "out center tags qt $limit;" else "out center tags qt;"
        return "[out:json][timeout:$timeoutSeconds];($body);$out"
    }
}

/** Lat/lon box used to declare where a regional instance has data. */
data class GeoBox(val south: Double, val west: Double, val north: Double, val east: Double) {
    fun contains(p: GeoPoint): Boolean = p.latitude in south..north && p.longitude in west..east
}

/**
 * One public Overpass instance.
 * [maxConcurrent]: requests this app keeps open to the host at once (overpass-api.de allows 2 slots per IP).
 * [coverage]: regional instances (a Geofabrik extract) answer HTTP 200 with an *empty* result outside their area,
 * so they are used only for queries whose [OverpassClient.query] `near` point lies in [coverage], and an empty answer
 * from them is not trusted while another instance can still be asked.
 */
data class OverpassEndpoint(val url: HttpUrl, val maxConcurrent: Int = 2, val coverage: GeoBox? = null) {
    val host: String get() = url.host
}

/**
 * Public Overpass instances in preference order plus the client's timing policy (see docs/API_RESEARCH.md §4).
 * [hedgeDelayMs]: when the current instance has not answered after this long, the same query is also sent to the
 * next instance and the first valid answer wins (the slower call is cancelled). [attemptTimeoutMs]: one instance
 * gets at most this long (incl. waiting for a free slot) before it counts as failed — a busy instance can otherwise
 * hold the connection for 25+ s before answering 504. [cooldownMs]: a failed instance is moved to the back of the
 * order for this long (doubling per consecutive failure, max 8×).
 */
data class OverpassConfig(
    val instances: List<OverpassEndpoint>,
    val hedgeDelayMs: Long = 2_000,
    val attemptTimeoutMs: Long = 12_000,
    val cooldownMs: Long = 60_000,
) {
    /** Legacy view used by diagnostics/tests. */
    val endpoints: List<HttpUrl> get() = instances.map { it.url }

    companion object {
        /** Türkiye/Europe as far as the Geofabrik "Europe" extract of ovp.dresel.systems reaches (verified 2026-12-10). */
        val EUROPE_EXTRACT = GeoBox(south = 34.0, west = -25.0, north = 72.0, east = 45.0)

        val DEFAULT = OverpassConfig(
            listOf(
                OverpassEndpoint("https://overpass-api.de/api/interpreter".toHttpUrl(), maxConcurrent = 2),
                OverpassEndpoint("https://ovp.dresel.systems/api/interpreter".toHttpUrl(), maxConcurrent = 2, coverage = EUROPE_EXTRACT),
                OverpassEndpoint("https://maps.mail.ru/osm/tools/overpass/api/interpreter".toHttpUrl(), maxConcurrent = 2),
            ),
        )

        /** Global instances only, in the given order (tests). */
        fun of(urls: List<HttpUrl>, hedgeDelayMs: Long = 2_000, attemptTimeoutMs: Long = 12_000, cooldownMs: Long = 60_000) =
            OverpassConfig(urls.map { OverpassEndpoint(it) }, hedgeDelayMs, attemptTimeoutMs, cooldownMs)
    }
}

/**
 * Overpass client with the etiquette public instances ask for and the latency an in-car screen needs:
 * - identical queries already in flight are shared, never sent twice (Overpass also rejects them as `duplicate_query`);
 * - at most [OverpassEndpoint.maxConcurrent] open requests per instance;
 * - failover across instances with a hedge: a slow instance gets a parallel second chance on the next one after
 *   [OverpassConfig.hedgeDelayMs]; failed instances cool down (exponential, Retry-After honoured) and move to the back;
 * - HTML error pages served with HTTP 200 and JSON carrying `"remark": "runtime error…"` count as failures;
 * - exponential backoff between rounds.
 * Timing runs on real time ([Dispatchers.IO]) because it measures a real network.
 */
class OverpassClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: OverpassConfig = OverpassConfig.DEFAULT,
    private val backoff: Backoff = Backoff(baseDelayMs = 1_000, maxDelayMs = 10_000),
    private val maxRounds: Int = 2,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Health(var cooldownUntil: Long = 0, var failures: Int = 0, var ewmaMs: Double? = null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inflight = HashMap<String, Deferred<String>>()
    private val health = HashMap<String, Health>()
    private val slots: Map<String, Semaphore> = config.instances.associate { it.url.toString() to Semaphore(it.maxConcurrent.coerceAtLeast(1)) }

    private val attemptCounter = AtomicInteger()

    /** Number of HTTP attempts started (diagnostics/tests). */
    val attempts: Int get() = attemptCounter.get()

    suspend fun query(ql: String, near: GeoPoint? = null): OverpassResponse = query(ql, OverpassResponse.serializer(), near)

    /**
     * Same etiquette as [query], but decodes the body with [deserializer] — for outputs [OverpassElement] does not
     * model, e.g. `out geom` way geometries. [near] (any point inside the queried area) enables regional instances.
     */
    suspend fun <T> query(ql: String, deserializer: DeserializationStrategy<T>, near: GeoPoint? = null): T {
        val text = shared(ql, near)
        return withContext(Dispatchers.Default) { decodeJsonText(text, json, deserializer) }
    }

    /** Instances in the order they would be tried now for a query around [near]. */
    fun ranked(near: GeoPoint?): List<OverpassEndpoint> {
        val now = clock()
        val eligible = config.instances.filter { it.coverage == null || (near != null && it.coverage.contains(near)) }
        // Healthy instances first: proven fast (answers within the hedge delay) → not yet measured (configured
        // order) → slow; instances cooling down after a failure go last. The sort is stable.
        return synchronized(health) {
            eligible.sortedWith(
                compareBy<OverpassEndpoint> { (health[it.url.toString()]?.cooldownUntil ?: 0) > now }
                    .thenBy { e ->
                        val ewma = health[e.url.toString()]?.ewmaMs
                        when {
                            ewma == null -> 1
                            ewma <= config.hedgeDelayMs -> 0
                            else -> 2
                        }
                    },
            )
        }
    }

    private suspend fun shared(ql: String, near: GeoPoint?): String {
        val regional = near != null && config.instances.any { it.coverage?.contains(near) == true }
        val key = if (regional) "R|$ql" else ql
        val deferred = synchronized(inflight) {
            inflight[key] ?: scope.async(start = CoroutineStart.LAZY) { withRounds(ql, near) }.also { d ->
                inflight[key] = d
                d.invokeOnCompletion { synchronized(inflight) { if (inflight[key] === d) inflight.remove(key) } }
                d.start()
            }
        }
        return deferred.await()
    }

    private suspend fun withRounds(ql: String, near: GeoPoint?): String {
        var last: Throwable? = null
        for (round in 0 until maxRounds) {
            try {
                return race(ql, near)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                last = t
                if (!t.retryable()) throw t
                if (round < maxRounds - 1) {
                    val retryAfterMs = (t as? HttpStatusException)?.retryAfterSeconds?.times(1000)?.coerceAtMost(15_000)
                    delay(retryAfterMs ?: backoff.delayFor(round))
                }
            }
        }
        throw last ?: UnexpectedResponseException("no overpass endpoint")
    }

    private class Outcome(val endpoint: OverpassEndpoint, val result: Result<String>)
    private class Hedge(val generation: Int)

    /** Tries the ranked instances, hedging to the next one when the current one is slow. First valid answer wins. */
    private suspend fun race(ql: String, near: GeoPoint?): String = coroutineScope {
        val candidates = ranked(near)
        if (candidates.isEmpty()) throw UnexpectedResponseException("no overpass endpoint")
        // Attempt results and hedge ticks share one channel; receive() is never cancelled, so no answer can be lost.
        val events = Channel<Any>(Channel.UNLIMITED)
        val jobs = mutableListOf<Job>()
        var next = 0
        var running = 0
        var generation = 0
        var timer: Job? = null
        var regionalEmpty: String? = null

        fun launchNext() {
            val endpoint = candidates[next++]
            running++
            jobs += launch { events.send(Outcome(endpoint, runCatchingNonCancel { attempt(endpoint, ql) })) }
            timer?.cancel()
            if (next < candidates.size) {
                val g = ++generation
                timer = launch {
                    delay(config.hedgeDelayMs)
                    events.send(Hedge(g))
                }
            }
        }

        fun finish(value: String): String {
            timer?.cancel()
            jobs.forEach { it.cancel() }
            return value
        }

        launchNext()
        while (true) {
            val event = events.receive()
            if (event is Hedge) {
                if (event.generation == generation && next < candidates.size) launchNext()
                continue
            }
            event as Outcome
            running--
            val text = event.result.getOrNull()
            if (text != null) {
                if (event.endpoint.coverage != null && isEmptyResult(text) && (next < candidates.size || running > 0)) {
                    // A regional extract answers "nothing here" outside its area: ask a global instance as well.
                    regionalEmpty = text
                    if (next < candidates.size && running == 0) launchNext()
                    continue
                }
                return@coroutineScope finish(text)
            }
            val error = event.result.exceptionOrNull()!!
            if (!error.retryable()) {
                finish("")
                throw error
            }
            when {
                next < candidates.size -> launchNext()
                running == 0 -> {
                    regionalEmpty?.let { return@coroutineScope finish(it) }
                    timer?.cancel()
                    throw error
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw UnexpectedResponseException("no overpass endpoint")
    }

    private suspend fun attempt(endpoint: OverpassEndpoint, ql: String): String {
        val slot = slots.getValue(endpoint.url.toString())
        val started = clock()
        return try {
            val text = withTimeoutOrNull(config.attemptTimeoutMs) {
                slot.withPermit {
                    attemptCounter.incrementAndGet()
                    val request = Request.Builder()
                        .url(endpoint.url)
                        .post(FormBody.Builder().add("data", ql).build())
                        .header("Accept", "application/json")
                        .build()
                    okHttp.fetchText(request).also(::checkBody)
                }
            } ?: throw InterruptedIOException("overpass attempt timeout (${endpoint.host})")
            recordSuccess(endpoint, clock() - started)
            text
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            recordFailure(endpoint, t)
            throw t
        }
    }

    private fun recordSuccess(endpoint: OverpassEndpoint, elapsedMs: Long) = synchronized(health) {
        val h = health.getOrPut(endpoint.url.toString()) { Health() }
        h.failures = 0
        h.cooldownUntil = 0
        h.ewmaMs = h.ewmaMs?.let { it * 0.7 + elapsedMs * 0.3 } ?: elapsedMs.toDouble()
    }

    private fun recordFailure(endpoint: OverpassEndpoint, t: Throwable) = synchronized(health) {
        if (!t.retryable()) return@synchronized
        val h = health.getOrPut(endpoint.url.toString()) { Health() }
        h.failures++
        val retryAfterMs = (t as? HttpStatusException)?.retryAfterSeconds?.times(1000)
        val backoffMs = config.cooldownMs * (1L shl (h.failures - 1).coerceIn(0, 3))
        h.cooldownUntil = clock() + maxOf(retryAfterMs ?: 0, backoffMs)
    }

    private fun Throwable.retryable(): Boolean = isTransient() || this is kotlinx.serialization.SerializationException

    companion object {
        private val EMPTY_ELEMENTS = Regex("\"elements\"\\s*:\\s*\\[\\s*]")
        private val RUNTIME_ERROR = Regex("\"remark\"\\s*:\\s*\"[^\"]*runtime error")

        internal fun isEmptyResult(text: String): Boolean = EMPTY_ELEMENTS.containsMatchIn(text)

        /** Rejects bodies that are not Overpass JSON or that report a server-side runtime error (partial data). */
        internal fun checkBody(text: String) {
            val trimmed = text.trimStart()
            if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) {
                throw UnexpectedResponseException("expected JSON, got: " + trimmed.take(40).replace(Regex("\\s+"), " "))
            }
            if (RUNTIME_ERROR.containsMatchIn(text.takeLast(4_096))) throw UnexpectedResponseException("overpass runtime error")
        }

        private inline fun <T> runCatchingNonCancel(block: () -> T): Result<T> = try {
            Result.success(block())
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
