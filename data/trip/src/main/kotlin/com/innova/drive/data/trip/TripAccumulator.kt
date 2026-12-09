package com.innova.drive.data.trip

import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.model.GeoPoint

/**
 * Pure trip math from GPS fixes (no OBD; everything comes from the phone's GPS).
 * - fixes with accuracy worse than [maxAccuracyMeters] (or unknown accuracy) are ignored;
 * - distance grows only once the position moved at least [minMoveMeters] from the last anchor (GPS jitter
 *   while standing still adds nothing);
 * - moving time counts intervals whose speed is above [movingSpeedKmh] (gaps are capped at [maxGapMs]);
 * - jumps implying more than [maxPlausibleKmh] are discarded;
 * - average speed = distance / moving time.
 */
class TripAccumulator(
    val startedAtMillis: Long,
    private val maxAccuracyMeters: Float = 30f,
    private val minMoveMeters: Double = 5.0,
    private val movingSpeedKmh: Double = 3.0,
    private val maxGapMs: Long = 30_000,
    private val maxPlausibleKmh: Double = 300.0,
) {
    var distanceMeters: Double = 0.0
        private set
    var movingMillis: Long = 0
        private set
    var maxSpeedKmh: Double = 0.0
        private set
    var altitudeMeters: Double? = null
        private set
    var bearingDegrees: Float? = null
        private set
    var lastFixMillis: Long? = null
        private set

    private var anchor: GeoPoint? = null
    private var anchorTime: Long = 0
    private var lastTime: Long? = null

    val averageSpeedKmh: Double
        get() = if (movingMillis <= 0) 0.0 else distanceMeters / (movingMillis / 1000.0) * 3.6

    fun totalMillis(nowMillis: Long): Long = (nowMillis - startedAtMillis).coerceAtLeast(0)

    /** Restores totals of a trip that was persisted earlier (e.g. after the recorder restarted). */
    fun restore(distance: Double, moving: Long, maxSpeed: Double) {
        distanceMeters = distance
        movingMillis = moving
        maxSpeedKmh = maxSpeed
    }

    /** Returns true when the fix was accepted (it changed the trip state). */
    fun add(fix: LocationFix): Boolean {
        val acc = fix.accuracyMeters ?: return false
        if (acc > maxAccuracyMeters) return false
        val prevTime = lastTime
        if (prevTime != null && fix.timeMillis <= prevTime) return false
        val a = anchor
        if (a == null || prevTime == null) {
            anchor = fix.point
            anchorTime = fix.timeMillis
            lastTime = fix.timeMillis
            lastFixMillis = fix.timeMillis
            fix.altitudeMeters?.let { altitudeMeters = it }
            fix.bearingDegrees?.let { bearingDegrees = it }
            fix.speedKmh?.toDouble()?.takeIf { it <= maxPlausibleKmh }?.let { maxSpeedKmh = maxOf(maxSpeedKmh, it) }
            return true
        }
        val moved = a.distanceTo(fix.point)
        val sinceAnchorS = (fix.timeMillis - anchorTime) / 1000.0
        val impliedKmh = if (sinceAnchorS > 0) moved / sinceAnchorS * 3.6 else Double.MAX_VALUE
        if (impliedKmh > maxPlausibleKmh) return false

        val dt = fix.timeMillis - prevTime
        val speedKmh = fix.speedKmh?.toDouble()?.takeIf { it in 0.0..maxPlausibleKmh } ?: impliedKmh
        if (speedKmh > movingSpeedKmh) movingMillis += dt.coerceAtMost(maxGapMs)
        maxSpeedKmh = maxOf(maxSpeedKmh, speedKmh)
        if (moved >= minMoveMeters) {
            distanceMeters += moved
            anchor = fix.point
            anchorTime = fix.timeMillis
        }
        lastTime = fix.timeMillis
        lastFixMillis = fix.timeMillis
        fix.altitudeMeters?.let { altitudeMeters = it }
        fix.bearingDegrees?.let { bearingDegrees = it }
        return true
    }
}
