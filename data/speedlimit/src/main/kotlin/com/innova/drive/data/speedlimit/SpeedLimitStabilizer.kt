package com.innova.drive.data.speedlimit

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SpeedLimitConfidence
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitStatus
import java.time.Instant

/**
 * Turns the raw per-sample lookups into a value that does not flicker.
 *
 * Root cause of "82 → boş → 82" on one road: every throttled sample was shown as is, so one failed tile request,
 * one AMBIGUOUS match (at low speed the heading is ignored and a parallel way / the other carriageway ties), one
 * sample with poor accuracy (no way within the matching distance) or the first lookup in a tile that was still
 * loading replaced a valid limit with nothing.
 *
 * Rules (pure; [now] is injected):
 * - Same confirmed road (OSM way) and same limit → CONFIRMED.
 * - Error, AMBIGUOUS, NO_ROAD_NEARBY, a stale or inaccurate fix, or NO_LIMIT_DATA on the confirmed way itself →
 *   the last confirmed value is kept as REFRESHING, but only for [holdMs] and [holdMeters] since it was last confirmed.
 * - Another way with the same limit → value kept, road updated (no visible change).
 * - Another way with another limit (or no limit) → becomes the shown value only after [confirmSamples] consecutive
 *   agreeing good samples (hysteresis against parallel roads / opposite carriageway) → CHANGED. "No limit" on a
 *   confirmed new road clears the sign (—); nothing is ever invented.
 * - The very first value is shown at once when the match is clean (heading used, accuracy ≤ [goodAccuracyM]),
 *   otherwise it also needs [confirmSamples] samples.
 */
class SpeedLimitStabilizer(
    private val holdMs: Long = 60_000,
    private val holdMeters: Double = 1_000.0,
    private val confirmSamples: Int = 2,
    private val staleFixMs: Long = 10_000,
    private val goodAccuracyM: Float = 25f,
    private val poorAccuracyM: Float = 50f,
) {
    private class Confirmed(val reading: SpeedLimitReading, val provenance: DataProvenance?, val at: Long, val point: GeoPoint?)
    private class Candidate(val wayId: Long?, val kmh: Int?, val count: Int)

    private var confirmed: Confirmed? = null
    private var candidate: Candidate? = null

    /** Forget everything (e.g. after a long pause); the next clean sample is shown at once. */
    fun reset() {
        confirmed = null
        candidate = null
    }

    fun accept(result: DataResult<SpeedLimitReading>, query: SpeedLimitQuery?, now: Long): DataResult<SpeedLimitReading> {
        val c = confirmed
        val fresh = query?.fixTimeMillis?.let { now - it <= staleFixMs } ?: true
        val accurate = query?.accuracyMeters?.let { it <= poorAccuracyM } ?: true
        val reading = (result as? DataResult.Success)?.data
        val provenance = (result as? DataResult.Success)?.provenance

        // Inconclusive samples never change what is shown.
        val conclusive = reading != null && fresh && accurate &&
            reading.status != SpeedLimitStatus.AMBIGUOUS && reading.status != SpeedLimitStatus.NO_ROAD_NEARBY
        if (!conclusive) {
            candidate = null
            return hold(c, query, now) ?: run {
                // Hold expired (or nothing was confirmed): an inconclusive sample never shows a value of its own.
                confirmed = null
                if (reading != null && provenance != null) {
                    DataResult.Success(reading.copy(limit = null, status = pending(reading.status), confidence = SpeedLimitConfidence.UNKNOWN), provenance)
                } else {
                    result
                }
            }
        }
        reading!!
        val wayId = reading.road?.osmWayId
        val kmh = reading.limit?.kmh.takeIf { reading.status == SpeedLimitStatus.OK }
        val shownKmh = c?.reading?.limit?.kmh.takeIf { c?.reading?.status == SpeedLimitStatus.OK }

        if (c != null) {
            val sameWay = wayId != null && wayId == c.reading.road?.osmWayId
            when {
                // Agreement (same value on this or a connected way) → refresh confirmation.
                kmh != null && kmh == shownKmh -> {
                    candidate = null
                    return confirm(reading, provenance, query, now, SpeedLimitConfidence.CONFIRMED)
                }
                // Same way but its limit missing for this sample (e.g. heading flipped at low speed) → keep.
                sameWay && kmh == null -> {
                    candidate = null
                    return hold(c, query, now) ?: confirm(reading, provenance, query, now, SpeedLimitConfidence.UNKNOWN)
                }
            }
        }

        // A different value: count consecutive agreeing samples.
        val cand = candidate?.takeIf { it.wayId == wayId && it.kmh == kmh }
        val count = (cand?.count ?: 0) + 1
        candidate = Candidate(wayId, kmh, count)
        val clean = reading.road?.headingUsed == true && (query?.accuracyMeters ?: 0f) <= goodAccuracyM
        val needed = if (c == null && clean && kmh != null) 1 else confirmSamples
        if (count >= needed) {
            candidate = null
            val confidence = when {
                kmh == null -> SpeedLimitConfidence.UNKNOWN
                c == null -> SpeedLimitConfidence.CONFIRMED
                else -> SpeedLimitConfidence.CHANGED
            }
            return confirm(reading, provenance, query, now, confidence)
        }
        return hold(c, query, now) ?: DataResult.Success(reading.copy(limit = null, status = pending(reading.status), confidence = SpeedLimitConfidence.UNKNOWN), provenance!!)
    }

    /** While a candidate is unconfirmed and nothing was shown before, report "no value yet" — never the candidate. */
    private fun pending(status: SpeedLimitStatus) = if (status == SpeedLimitStatus.OK) SpeedLimitStatus.NO_LIMIT_DATA else status

    private fun confirm(
        reading: SpeedLimitReading,
        provenance: DataProvenance?,
        query: SpeedLimitQuery?,
        now: Long,
        confidence: SpeedLimitConfidence,
    ): DataResult<SpeedLimitReading> {
        val out = reading.copy(confidence = confidence)
        confirmed = if (reading.status == SpeedLimitStatus.OK && reading.limit != null) Confirmed(out, provenance, now, query?.point) else null
        return if (provenance != null) DataResult.Success(out, provenance) else DataResult.Error(AppError.NoData, out)
    }

    /** The last confirmed value as REFRESHING, if it is still young and near enough; null otherwise. */
    private fun hold(c: Confirmed?, query: SpeedLimitQuery?, now: Long): DataResult<SpeedLimitReading>? {
        c ?: return null
        if (now - c.at > holdMs) return null
        val p = query?.point
        if (p != null && c.point != null && p.distanceTo(c.point) > holdMeters) return null
        val out = c.reading.copy(confidence = SpeedLimitConfidence.REFRESHING, at = Instant.ofEpochMilli(now))
        val prov = c.provenance ?: return DataResult.Error(AppError.NoData, out)
        return DataResult.Success(out, prov.copy(fromCache = true))
    }
}
