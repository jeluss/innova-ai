package com.innova.drive.core.safety

import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.safety.SafetyControllerImpl.Companion.CAR_SPEED_STALE_MS
import com.innova.drive.core.safety.SafetyControllerImpl.Companion.STATIONARY_HOLD_MS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyControllerImplTest {

    private class FakeGps : GpsSpeedSource {
        val fixes = MutableSharedFlow<GpsSpeedFix>(extraBufferCapacity = 16)
        override fun speedFixes(): Flow<GpsSpeedFix> = fixes
    }

    private fun kmh(v: Float): Float = v / 3.6f

    private fun TestScope.controller(gps: FakeGps = FakeGps()): SafetyControllerImpl =
        SafetyControllerImpl({ testScheduler.currentTime }, gps, backgroundScope)

    private fun TestScope.waitMs(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    private fun TestScope.connect(c: SafetyControllerImpl) {
        c.onCarConnectionChanged(true)
        runCurrent()
    }

    /** The host keeps reporting 0 km/h once a second for [ms] (a sample at the start of every second). */
    private fun TestScope.zeroFor(c: SafetyControllerImpl, ms: Long) {
        var left = ms
        while (left > 0) {
            c.onCarSpeed(0f)
            val step = minOf(1_000L, left)
            waitMs(step)
            left -= step
        }
    }

    /** Car connected, then reports 0 km/h once a second for [ms]. */
    private fun TestScope.stoppedFor(c: SafetyControllerImpl, ms: Long) {
        connect(c)
        c.onCarSpeed(0f)
        zeroFor(c, ms)
    }

    private fun SafetyControllerImpl.assertCarVideoBlocked() =
        assertFalse(state.value.videoAllowedOn(DisplayTarget.CAR_SCREEN))

    private fun SafetyControllerImpl.assertParked() {
        assertEquals(MotionState.PARKED, state.value.motion)
        assertTrue(state.value.videoAllowedOn(DisplayTarget.CAR_SCREEN))
    }

    @Test
    fun initialStateIsUnknownAndDisconnected() = runTest {
        val c = controller()
        val s = c.state.value
        assertEquals(MotionState.UNKNOWN, s.motion)
        assertFalse(s.carConnected)
        assertFalse(s.carSpeedAvailable)
        assertFalse(s.videoAllowedOn(DisplayTarget.CAR_SCREEN))
        assertTrue(s.videoAllowedOn(DisplayTarget.PHONE))
    }

    @Test
    fun holdIsThirtySeconds() {
        assertEquals(30_000L, STATIONARY_HOLD_MS)
    }

    @Test
    fun zeroSpeedIsStoppedImmediatelyButNotParked() = runTest {
        val c = controller()
        stoppedFor(c, 0)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun zeroSpeedShorterThanHoldIsStoppedNotParked() = runTest {
        val c = controller()
        stoppedFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun thirtySecondsOfZeroIsParkedWithoutAnyTap() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        assertTrue(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
    }

    @Test
    fun holdElapsesBetweenSpeedSamples() = runTest {
        val c = controller()
        connect(c)
        // Samples every 10 s (inside the staleness window); the hold must still end exactly at 30 s.
        c.onCarSpeed(0f)
        waitMs(10_000)
        c.onCarSpeed(0f)
        waitMs(10_000)
        c.onCarSpeed(0f)
        waitMs(9_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun trafficStopShorterThanHoldIsNeverParked() = runTest {
        val c = controller()
        connect(c)
        repeat(5) {
            c.onCarSpeed(0f)
            repeat(25) {
                c.onCarSpeed(0f)
                waitMs(1_000)
                assertNotEquals(MotionState.PARKED, c.state.value.motion)
                c.assertCarVideoBlocked()
            }
            c.onCarSpeed(kmh(20f))
            assertEquals(MotionState.MOVING, c.state.value.motion)
            waitMs(5_000)
        }
    }

    @Test
    fun carMovementBlocksImmediatelyAndRequiresNewFullHold() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        c.onCarSpeed(kmh(10f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
        c.assertCarVideoBlocked()
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.PHONE))

        c.onCarSpeed(0f)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        c.assertCarVideoBlocked()
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun speedJustAboveMovingThresholdIsMoving() = runTest {
        val c = controller()
        stoppedFor(c, 0)
        c.onCarSpeed(kmh(2.5f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
    }

    @Test
    fun creepingEndsTheStationaryEpisodeEvenBelowMovingThreshold() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        c.onCarSpeed(kmh(1f))
        assertNotEquals(MotionState.PARKED, c.state.value.motion)
        c.assertCarVideoBlocked()
        c.onCarSpeed(0f)
        zeroFor(c, 29_000)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        zeroFor(c, 1_000)
        c.assertParked()
    }

    @Test
    fun creepingWhileDeceleratingStaysMoving() = runTest {
        val c = controller()
        connect(c)
        c.onCarSpeed(kmh(30f))
        c.onCarSpeed(kmh(1f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
    }

    @Test
    fun reversingCountsAsMovement() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        c.onCarSpeed(-kmh(5f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun unavailableCarSpeedIsNeverParked() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        connect(c)
        c.onCarSpeedUnavailable()
        repeat(120) {
            gps.fixes.tryEmit(GpsSpeedFix(0f, 0L))
            waitMs(1_000)
            assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        }
        assertFalse(c.state.value.carSpeedAvailable)
        c.assertCarVideoBlocked()
    }

    @Test
    fun losingSpeedSignalWhileParkedRevokesParked() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        c.onCarSpeed(null)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        c.assertCarVideoBlocked()
        // Signal comes back: a fresh full hold period is required.
        c.onCarSpeed(0f)
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun nanSpeedIsTreatedAsUnavailable() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.onCarSpeed(Float.NaN)
        assertFalse(c.state.value.carSpeedAvailable)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun gpsFastOverridesZeroCarSpeedAndRequiresNewFullHold() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 30_000)
        c.assertParked()
        gps.fixes.emit(GpsSpeedFix(speedKmh = 20f, ageMillis = 0))
        runCurrent()
        assertEquals(MotionState.MOVING, c.state.value.motion)
        c.assertCarVideoBlocked()
        gps.fixes.emit(GpsSpeedFix(speedKmh = 0f, ageMillis = 0))
        runCurrent()
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun gpsSlowMovementBlocksParkedAndRestartsHold() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 30_000)
        c.assertParked()
        gps.fixes.emit(GpsSpeedFix(speedKmh = 5f, ageMillis = 0))
        runCurrent()
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        c.assertCarVideoBlocked()
        // The fix becomes stale after 10 s → GPS no longer participates, but the hold restarted.
        zeroFor(c, 10_000)
        assertNull(c.state.value.lastGpsSpeedKmh)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        c.assertCarVideoBlocked()
        zeroFor(c, 28_000)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        zeroFor(c, 2_000)
        c.assertParked()
    }

    @Test
    fun gpsSlowMovementDuringHoldNeverParks() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        connect(c)
        repeat(60) {
            c.onCarSpeed(0f)
            gps.fixes.tryEmit(GpsSpeedFix(4f, 0L))
            waitMs(1_000)
            assertNotEquals(MotionState.PARKED, c.state.value.motion)
            c.assertCarVideoBlocked()
        }
    }

    @Test
    fun gpsAgreeingAllowsParked() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        connect(c)
        repeat(30) {
            c.onCarSpeed(0f)
            gps.fixes.tryEmit(GpsSpeedFix(speedKmh = 1.5f, ageMillis = 500))
            waitMs(1_000)
        }
        assertEquals(1.5f, c.state.value.lastGpsSpeedKmh)
        c.assertParked()
    }

    @Test
    fun staleGpsFixIsIgnored() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 30_000)
        gps.fixes.emit(GpsSpeedFix(speedKmh = 50f, ageMillis = 15_000))
        runCurrent()
        assertNull(c.state.value.lastGpsSpeedKmh)
        c.assertParked()
    }

    @Test
    fun gpsAloneIsNeverEnoughForParked() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        connect(c)
        repeat(90) {
            gps.fixes.emit(GpsSpeedFix(speedKmh = 0f, ageMillis = 0))
            waitMs(1_000)
            assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        }
        c.assertCarVideoBlocked()
    }

    @Test
    fun disconnectResetsEverythingAndStopsGps() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 30_000)
        c.assertParked()
        assertEquals(1, gps.fixes.subscriptionCount.value)
        c.onCarConnectionChanged(false)
        runCurrent()
        val s = c.state.value
        assertEquals(MotionState.UNKNOWN, s.motion)
        assertFalse(s.carConnected)
        assertFalse(s.carSpeedAvailable)
        assertNull(s.lastCarSpeedKmh)
        assertEquals(0, gps.fixes.subscriptionCount.value)
        assertTrue(s.videoAllowedOn(DisplayTarget.PHONE))
        assertFalse(s.videoAllowedOn(DisplayTarget.CAR_SCREEN))
        // Reconnect: nothing carries over, a new full hold is required.
        stoppedFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun speedWhileDisconnectedNeverYieldsParked() = runTest {
        val c = controller()
        zeroFor(c, 60_000)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun zeroSamplesBeforeConnectionDoNotCountTowardsHold() = runTest {
        val c = controller()
        zeroFor(c, 60_000)
        connect(c)
        assertNotEquals(MotionState.PARKED, c.state.value.motion)
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        c.assertCarVideoBlocked()
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun parkedPersistsWhileTheCarStaysStill() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        repeat(10) {
            zeroFor(c, 30_000)
            c.assertParked()
        }
    }

    @Test
    fun staleCarSpeedWithoutGpsDropsParked() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        // Last sample was at 29 s; the host stops delivering.
        waitMs(CAR_SPEED_STALE_MS)
        val s = c.state.value
        assertEquals(MotionState.UNKNOWN, s.motion)
        c.assertCarVideoBlocked()
        // Samples resume: a new full hold period is required.
        c.onCarSpeed(0f)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun staleZeroWithoutGpsNeverReachesParked() = runTest {
        val c = controller()
        connect(c)
        c.onCarSpeed(0f) // one sample, then silence
        waitMs(CAR_SPEED_STALE_MS)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        waitMs(60_000)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun staleCarSpeedIsTrustedWhileFreshGpsAgrees() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        connect(c)
        c.onCarSpeed(0f) // one sample, then GPS alone keeps confirming
        repeat(6) {
            gps.fixes.tryEmit(GpsSpeedFix(0.5f, 0L))
            waitMs(5_000)
        }
        c.assertParked()
        repeat(6) {
            gps.fixes.tryEmit(GpsSpeedFix(0.5f, 0L))
            waitMs(5_000)
            c.assertParked()
        }
    }

    @Test
    fun staleNonZeroCarSpeedStillCountsAsMoving() = runTest {
        val c = controller()
        connect(c)
        c.onCarSpeed(kmh(50f))
        waitMs(CAR_SPEED_STALE_MS + 5_000)
        assertEquals(MotionState.MOVING, c.state.value.motion)
    }

    @Test
    fun gpsJitterBreaksStationaryAndRequiresNewFullHold() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 30_000)
        c.assertParked()
        gps.fixes.tryEmit(GpsSpeedFix(5f, 0L)) // between parked (<3) and moving (>8) thresholds
        runCurrent()
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        c.assertCarVideoBlocked()
        gps.fixes.tryEmit(GpsSpeedFix(0f, 0L))
        runCurrent()
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        c.assertCarVideoBlocked()
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun phoneVideoBlockedWhileConnectedWithoutAnyMotionSignal() = runTest {
        val c = controller()
        connect(c)
        c.onCarSpeedUnavailable()
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
        c.onCarConnectionChanged(false)
        assertTrue(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
    }

    @Test
    fun phoneVideoFollowsMotionWhileConnected() = runTest {
        val c = controller()
        connect(c)
        c.onCarSpeed(kmh(40f))
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
        c.onCarSpeed(0f)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        assertTrue(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
        c.assertCarVideoBlocked()
    }

    // ---------------- 2026-12-14: "video stays locked after the car stopped"

    @Test
    fun zeroSampleJustBeforeConnectionStartsHoldAtConnection() = runTest {
        // Host calls the listener right after registration; CarConnection reports "connected" a moment later and
        // the host only reports changes afterwards (no more samples while parked).
        val gps = FakeGps()
        val c = controller(gps)
        c.onCarSpeed(0f)
        waitMs(500)
        connect(c)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        // Fresh GPS (outdoors) keeps the silent 0 trusted, as before.
        repeat(6) {
            gps.fixes.tryEmit(GpsSpeedFix(0.4f, 0L))
            waitMs(5_000)
        }
        c.assertParked()
    }

    @Test
    fun zeroBeforeConnectionDoesNotShortenTheHold() = runTest {
        val c = controller()
        c.onCarSpeed(0f)
        waitMs(10_000)
        connect(c)
        zeroFor(c, 29_999)
        assertEquals(MotionState.STOPPED, c.state.value.motion)
        waitMs(1)
        c.assertParked()
    }

    @Test
    fun noisyParkedGpsWithinItsAccuracyDoesNotRestartTheHold() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        connect(c)
        c.onCarSpeed(0f)
        repeat(30) {
            // Parked phone in a city canyon: 4–5 km/h with ±3 km/h accuracy.
            gps.fixes.tryEmit(GpsSpeedFix(if (it % 2 == 0) 4.5f else 1f, 0L, speedAccuracyKmh = 3f))
            c.onCarSpeed(0f)
            waitMs(1_000)
        }
        c.assertParked()
    }

    @Test
    fun accurateSlowGpsStillBlocksAndFastGpsStillMoves() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 30_000)
        c.assertParked()
        gps.fixes.tryEmit(GpsSpeedFix(5f, 0L, speedAccuracyKmh = 0.5f))
        runCurrent()
        c.assertCarVideoBlocked()
        // Accuracy is never credited towards "moving": 12 ± 10 km/h is MOVING immediately.
        gps.fixes.tryEmit(GpsSpeedFix(12f, 0L, speedAccuracyKmh = 10f))
        runCurrent()
        assertEquals(MotionState.MOVING, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun movementRelocksImmediatelyAfterParked() = runTest {
        val c = controller()
        stoppedFor(c, 30_000)
        c.assertParked()
        c.onCarSpeed(kmh(5f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
        c.assertCarVideoBlocked()
    }

    @Test
    fun diagnosticsExplainTheLock() = runTest {
        val c = controller()
        assertEquals("not_connected", c.state.value.diagnostics.reason)
        connect(c)
        assertEquals("no_car_speed", c.state.value.diagnostics.reason)
        c.onSpeedListenerCountChanged(+1)
        c.onCarSpeed(0f)
        waitMs(10_000)
        c.onCarSpeed(0f) // diagnostics are a snapshot taken at each evaluation
        val d = c.state.value.diagnostics
        assertEquals("hold_running", d.reason)
        assertEquals(20_000L, d.holdRemainingMs)
        assertEquals(1, d.activeSpeedListeners)
        assertEquals(0L, d.carSpeedSampleAgeMs)
        zeroFor(c, 20_000)
        assertNull(c.state.value.diagnostics.reason)
        c.onCarSpeed(kmh(40f))
        assertEquals("car_moving", c.state.value.diagnostics.reason)
    }
}
