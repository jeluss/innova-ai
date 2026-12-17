package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.QuotaStatus
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** TomTom products INNOVA calls, with the free monthly amount (docs.tomtom.com/pricing, checked 2026-12-14). */
enum class TomTomProduct(val freeMonthly: Int) {
    ROUTING(20_000),
    MAP_VECTOR_TILES(200_000),
    TRAFFIC_TILES(200_000),
    TRAFFIC_INCIDENTS(2_500),
    TRAFFIC_FLOW_SEGMENT(20_000),
    /** Fuzzy search; no free amount found on the pricing page for Orbis Search, budgeted conservatively. */
    SEARCH(2_500),
    /** Styles, sprites, fonts: no free amount published; counted, budgeted like non-tile map requests. */
    MAP_ASSETS(20_000),
}

/**
 * Local monthly request counter per TomTom product. INNOVA stops calling a product at [SHARE] of its free monthly amount
 * so it never generates paid requests silently (TomTom's own dashboard stays the source of truth; this is a guard,
 * not billing). Counts reset with the UTC month. Stored in an app-private file; no key, no location.
 */
class TomTomQuota(
    private val file: File?,
    private val json: Json,
    private val time: TimeSource,
) {
    @Serializable
    private data class Stored(val month: String = "", val counts: Map<String, Int> = emptyMap())

    private val lock = Any()
    private var state: Stored? = null
    private var dirty = 0

    private fun month(): String = Instant.ofEpochMilli(time.nowMillis()).atZone(ZoneOffset.UTC).let { "%04d-%02d".format(it.year, it.monthValue) }

    private fun loadLocked(): Stored {
        val m = month()
        val s = state ?: runCatching { file?.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(Stored.serializer(), it) } }.getOrNull() ?: Stored(m)
        return (if (s.month != m) Stored(m) else s).also { state = it }
    }

    private fun saveLocked(force: Boolean) {
        val s = state ?: return
        dirty++
        // Tiles come in bursts: write at most every 25 counts (and always for non-tile products).
        if (!force && dirty < 25) return
        dirty = 0
        runCatching { file?.let { f -> f.parentFile?.mkdirs(); f.writeText(json.encodeToString(Stored.serializer(), s)) } }
    }

    fun limit(p: TomTomProduct): Int = (p.freeMonthly * SHARE).toInt()

    /** Reserves one request; false (nothing counted) when the budget is used up. Thread-safe, cheap (OkHttp threads). */
    fun tryAcquire(p: TomTomProduct): Boolean = synchronized(lock) { acquireLocked(p) }

    private fun acquireLocked(p: TomTomProduct): Boolean {
        val s = loadLocked()
        val used = s.counts[p.name] ?: 0
        if (used >= limit(p)) return false
        state = s.copy(counts = s.counts + (p.name to used + 1))
        saveLocked(force = p != TomTomProduct.MAP_VECTOR_TILES && p != TomTomProduct.TRAFFIC_TILES)
        return true
    }

    /**
     * Gives back one reserved request that never reached TomTom (no connection, DNS, timeout before a response),
     * so offline attempts (MapLibre tile retries in a tunnel, reroute attempts) don't use up the monthly budget.
     */
    fun refund(p: TomTomProduct): Unit = synchronized(lock) {
        val s = loadLocked()
        val used = s.counts[p.name] ?: 0
        if (used <= 0) return
        state = s.copy(counts = s.counts + (p.name to used - 1))
        saveLocked(force = p != TomTomProduct.MAP_VECTOR_TILES && p != TomTomProduct.TRAFFIC_TILES)
    }

    fun status(): List<QuotaStatus> = synchronized(lock) {
        val s = loadLocked()
        TomTomProduct.entries.map { QuotaStatus(it.name, s.counts[it.name] ?: 0, limit(it)) }
    }

    companion object {
        const val FILE_NAME = "innova-tomtom-quota.json"
        /** Stop at 90 % of the free monthly amount. */
        const val SHARE = 0.9
    }
}
