package com.innova.drive.data.earthquake

import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import java.time.Duration
import kotlin.math.abs

/**
 * Cross-source de-duplication. AFAD and Kandilli locate the same event independently; on 2026-12-09 the same
 * Göksun event was AFAD 16:38:05Z 37.9885/36.5477 M3.2 vs Kandilli 16:38:04Z 38.0148/36.5522 M3.1 (≈ 3 km apart).
 * Two reports are the same event when origin times differ ≤ [MAX_TIME_DIFF], epicentres ≤ [MAX_DISTANCE_KM] and
 * magnitudes ≤ [MAX_MAGNITUDE_DIFF]. AFAD (official national authority) is primary when both report it.
 */
object EarthquakeMerger {
    val MAX_TIME_DIFF: Duration = Duration.ofSeconds(60)
    const val MAX_DISTANCE_KM = 50.0
    const val MAX_MAGNITUDE_DIFF = 1.0

    fun sameEvent(a: EarthquakeReport, b: EarthquakeReport): Boolean =
        sameEvent(a.time.toEpochMilli(), a.location, a.magnitude, b.time.toEpochMilli(), b.location, b.magnitude)

    fun sameEvent(aTimeMs: Long, aPoint: GeoPoint, aMag: Double, bTimeMs: Long, bPoint: GeoPoint, bMag: Double): Boolean =
        abs(aTimeMs - bTimeMs) <= MAX_TIME_DIFF.toMillis() &&
            abs(aMag - bMag) <= MAX_MAGNITUDE_DIFF &&
            aPoint.distanceTo(bPoint) <= MAX_DISTANCE_KM * 1000.0

    private class Cluster(val primary: EarthquakeReport, val province: String?, val district: String?) {
        val reports = mutableListOf(primary)
        fun has(source: EarthquakeSource) = reports.any { it.source == source }
    }

    /** Merges per-source lists into events, newest first. [near] only feeds [Earthquake.distanceKm]. */
    fun merge(afad: List<AfadEvent>, kandilli: List<EarthquakeReport>, near: GeoPoint?): List<Earthquake> {
        val clusters = afad.distinctBy { it.report.sourceEventId }
            .map { Cluster(it.report, it.province, it.district) }
            .toMutableList()
        for (k in kandilli.distinctBy { it.sourceEventId }) {
            val match = clusters
                .filter { !it.has(EarthquakeSource.KANDILLI) && sameEvent(it.primary, k) }
                .minByOrNull { abs(it.primary.time.toEpochMilli() - k.time.toEpochMilli()) }
            if (match != null) match.reports += k else clusters += Cluster(k, null, null)
        }
        return clusters.map { c ->
            val p = c.primary
            Earthquake(
                id = "${p.source.name}:${p.sourceEventId}",
                time = p.time,
                location = p.location,
                depthKm = p.depthKm,
                magnitude = p.magnitude,
                magnitudeType = p.magnitudeType,
                place = p.place,
                province = c.province,
                district = c.district,
                distanceKm = near?.let { it.distanceTo(p.location) / 1000.0 },
                primary = p.source,
                reports = c.reports.toList(),
            )
        }.sortedByDescending { it.time }
    }
}
