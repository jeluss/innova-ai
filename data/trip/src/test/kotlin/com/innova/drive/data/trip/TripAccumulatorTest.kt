package com.innova.drive.data.trip

import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun fix(
    seconds: Long,
    lat: Double,
    lon: Double = 32.85,
    speedMs: Float? = null,
    accuracy: Float? = 5f,
    altitude: Double? = null,
    bearing: Float? = null,
) = LocationFix(GeoPoint(lat, lon), accuracy, speedMs, bearing, altitude, T0 + seconds * 1000, seconds * 1_000_000_000L, "gps")

const val T0 = 1_796_700_000_000L

/** 0.0009° of latitude ≈ 100.08 m. */
private const val STEP = 0.0009
private val STEP_M = GeoPoint(39.9, 32.85).distanceTo(GeoPoint(39.9 + STEP, 32.85))

class TripAccumulatorTest {
    @Test fun inaccurateAndUnknownAccuracyFixesIgnored() {
        val a = TripAccumulator(T0)
        assertFalse(a.add(fix(0, 39.9, accuracy = 45f)))
        assertFalse(a.add(fix(1, 39.9, accuracy = null)))
        assertNull(a.lastFixMillis)
        assertTrue(a.add(fix(2, 39.9, accuracy = 30f)))
    }

    @Test fun jitterWhileStandingAddsNothing() {
        val a = TripAccumulator(T0)
        a.add(fix(0, 39.9, speedMs = 0f))
        // ±2 m wobble for a minute
        for (i in 1..60) a.add(fix(i.toLong(), 39.9 + (if (i % 2 == 0) 0.00002 else -0.00002), speedMs = 0.2f))
        assertEquals(0.0, a.distanceMeters, 0.0)
        assertEquals(0L, a.movingMillis)
        assertEquals(0.0, a.averageSpeedKmh, 0.0)
    }

    @Test fun steadyDriveDistanceMovingTimeAverage() {
        val a = TripAccumulator(T0)
        for (i in 0..10) a.add(fix(i * 10L, 39.9 + i * STEP, speedMs = 10f, altitude = 850.0 + i, bearing = 0f))
        assertEquals(10 * STEP_M, a.distanceMeters, 0.5)
        assertEquals(100_000L, a.movingMillis)
        assertEquals(10 * STEP_M / 100.0 * 3.6, a.averageSpeedKmh, 0.01)
        assertEquals(36.0, a.maxSpeedKmh, 0.01)
        assertEquals(860.0, a.altitudeMeters!!, 0.0)
        assertEquals(0f, a.bearingDegrees!!, 0f)
        assertEquals(200_000L, a.totalMillis(T0 + 200_000))
    }

    @Test fun slowMovesAccumulateOnceOverFiveMeters() {
        val a = TripAccumulator(T0)
        a.add(fix(0, 39.9))
        a.add(fix(1, 39.9 + 0.00003)) // ~3.3 m: not yet
        assertEquals(0.0, a.distanceMeters, 0.0)
        a.add(fix(2, 39.9 + 0.00006)) // ~6.7 m from anchor
        assertEquals(6.7, a.distanceMeters, 0.2)
    }

    @Test fun implausibleJumpRejected() {
        val a = TripAccumulator(T0)
        a.add(fix(0, 39.9, speedMs = 10f))
        assertFalse(a.add(fix(1, 40.0, speedMs = 10f))) // 11 km in 1 s
        assertEquals(0.0, a.distanceMeters, 0.0)
        assertTrue(a.add(fix(2, 39.9 + STEP / 5, speedMs = 10f)))
    }

    @Test fun gapsAreCappedAndOutOfOrderFixesIgnored() {
        val a = TripAccumulator(T0)
        a.add(fix(0, 39.9, speedMs = 15f))
        a.add(fix(300, 39.9 + 40 * STEP, speedMs = 15f)) // 5 min tunnel gap
        assertEquals(30_000L, a.movingMillis)
        assertFalse(a.add(fix(200, 39.9 + 41 * STEP, speedMs = 15f)))
    }

    @Test fun speedFromPositionsWhenFixHasNoSpeed() {
        val a = TripAccumulator(T0)
        a.add(fix(0, 39.9))
        a.add(fix(10, 39.9 + STEP)) // ~36 km/h
        assertEquals(36.0, a.maxSpeedKmh, 0.1)
        assertEquals(10_000L, a.movingMillis)
    }
}
