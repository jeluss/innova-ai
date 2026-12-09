package com.innova.drive.core.safety

import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.MotionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** Car connected, car reports 0 km/h and we waited [ms]. */
    private fun TestScope.stoppedFor(c: SafetyControllerImpl, ms: Long) {
        c.onCarConnectionChanged(true)
        runCurrent()
        c.onCarSpeed(0f)
        waitMs(ms)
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
    fun zeroSpeedShorterThanHoldPeriodIsNotStopped() = runTest {
        val c = controller()
        stoppedFor(c, 4_999)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        assertFalse("confirmation must be rejected before 5 s", c.confirmParked())
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
    }

    @Test
    fun holdPeriodElapsesWithoutNewSpeedEvents() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun parkedRequiresConfirmation() = runTest {
        val c = controller()
        stoppedFor(c, 6_000)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
        assertTrue(c.confirmParked())
        val s = c.state.value
        assertEquals(MotionState.PARKED, s.motion)
        assertTrue(s.userConfirmedParked)
        assertTrue(s.videoAllowedOn(DisplayTarget.CAR_SCREEN))
    }

    @Test
    fun redLightWithoutConfirmationIsNeverParked() = runTest {
        val c = controller()
        stoppedFor(c, 0)
        repeat(60) {
            c.onCarSpeed(0f)
            waitMs(1_000)
            assertTrue(c.state.value.motion != MotionState.PARKED)
            assertFalse(c.state.value.videoAllowedOn(DisplayTarget.CAR_SCREEN))
        }
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun movementClearsConfirmationAndRequiresNewOne() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        c.onCarSpeed(kmh(10f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
        assertFalse(c.state.value.userConfirmedParked)
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.CAR_SCREEN))
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.PHONE))

        c.onCarSpeed(0f)
        waitMs(5_000)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
        assertFalse(c.state.value.userConfirmedParked)
    }

    @Test
    fun speedJustAboveMovingThresholdIsMoving() = runTest {
        val c = controller()
        stoppedFor(c, 0)
        c.onCarSpeed(kmh(2.5f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
    }

    @Test
    fun creepingClearsConfirmationEvenBelowMovingThreshold() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        c.onCarSpeed(kmh(1f))
        assertTrue(c.state.value.motion != MotionState.PARKED)
        c.onCarSpeed(0f)
        waitMs(5_000)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun reversingCountsAsMovement() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        c.onCarSpeed(-kmh(5f))
        assertEquals(MotionState.MOVING, c.state.value.motion)
        assertFalse(c.state.value.userConfirmedParked)
    }

    @Test
    fun unavailableCarSpeedIsNeverParked() = runTest {
        val c = controller()
        c.onCarConnectionChanged(true)
        c.onCarSpeedUnavailable()
        waitMs(60_000)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        assertFalse(c.state.value.carSpeedAvailable)
        assertFalse(c.confirmParked())
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.CAR_SCREEN))
    }

    @Test
    fun losingSpeedSignalWhileParkedRevokesParkedAndConfirmation() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        c.onCarSpeed(null)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        assertFalse(c.state.value.userConfirmedParked)
        // Signal comes back: a fresh hold period and a fresh confirmation are required.
        c.onCarSpeed(0f)
        waitMs(5_000)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun nanSpeedIsTreatedAsUnavailable() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        c.onCarSpeed(Float.NaN)
        assertFalse(c.state.value.carSpeedAvailable)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
    }

    @Test
    fun gpsFastOverridesZeroCarSpeedAndClearsConfirmation() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        gps.fixes.emit(GpsSpeedFix(speedKmh = 20f, ageMillis = 0))
        runCurrent()
        assertEquals(MotionState.MOVING, c.state.value.motion)
        assertFalse(c.state.value.userConfirmedParked)
    }

    @Test
    fun gpsSlowMovementBlocksParkedUntilFixExpires() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        gps.fixes.emit(GpsSpeedFix(speedKmh = 5f, ageMillis = 0))
        runCurrent()
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        assertFalse(c.confirmParked())
        // The fix becomes stale after 10 s → GPS no longer participates.
        waitMs(10_000)
        assertNull(c.state.value.lastGpsSpeedKmh)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun gpsAgreeingAllowsParked() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        gps.fixes.emit(GpsSpeedFix(speedKmh = 1.5f, ageMillis = 500))
        runCurrent()
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
        assertTrue(c.confirmParked())
        assertEquals(MotionState.PARKED, c.state.value.motion)
    }

    @Test
    fun staleGpsFixIsIgnored() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        gps.fixes.emit(GpsSpeedFix(speedKmh = 50f, ageMillis = 15_000))
        runCurrent()
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun gpsAloneIsNeverEnoughForParked() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        c.onCarConnectionChanged(true)
        runCurrent()
        repeat(20) {
            gps.fixes.emit(GpsSpeedFix(speedKmh = 0f, ageMillis = 0))
            waitMs(1_000)
        }
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        assertFalse(c.confirmParked())
    }

    @Test
    fun disconnectResetsEverythingAndStopsGps() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        assertEquals(1, gps.fixes.subscriptionCount.value)
        assertTrue(c.confirmParked())
        c.onCarConnectionChanged(false)
        runCurrent()
        val s = c.state.value
        assertEquals(MotionState.UNKNOWN, s.motion)
        assertFalse(s.carConnected)
        assertFalse(s.userConfirmedParked)
        assertFalse(s.carSpeedAvailable)
        assertEquals(0, gps.fixes.subscriptionCount.value)
        assertTrue(s.videoAllowedOn(DisplayTarget.PHONE))
        assertFalse(s.videoAllowedOn(DisplayTarget.CAR_SCREEN))
    }

    @Test
    fun speedWhileDisconnectedNeverYieldsParked() = runTest {
        val c = controller()
        c.onCarSpeed(0f)
        waitMs(10_000)
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        assertFalse(c.confirmParked())
    }

    @Test
    fun confirmWhileMovingIsRejected() = runTest {
        val c = controller()
        c.onCarConnectionChanged(true)
        c.onCarSpeed(kmh(50f))
        assertFalse(c.confirmParked())
        assertEquals(MotionState.MOVING, c.state.value.motion)
    }

    @Test
    fun confirmIsIdempotentWhileParked() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        assertTrue(c.confirmParked())
        repeat(6) {
            c.onCarSpeed(0f)
            waitMs(5_000)
        }
        assertEquals(MotionState.PARKED, c.state.value.motion)
    }

    @Test
    fun staleCarSpeedWithoutGpsDropsParkedAndClearsConfirmation() = runTest {
        val c = controller()
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        waitMs(SafetyControllerImpl.CAR_SPEED_STALE_MS + 1)
        val s = c.state.value
        assertEquals(MotionState.UNKNOWN, s.motion)
        assertFalse(s.userConfirmedParked)
        assertFalse(s.videoAllowedOn(DisplayTarget.CAR_SCREEN))
        // Samples resume: a new full hold period and a new confirmation are required.
        c.onCarSpeed(0f)
        waitMs(5_000)
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun staleCarSpeedIsTrustedWhileFreshGpsAgrees() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        repeat(5) {
            gps.fixes.tryEmit(GpsSpeedFix(0.5f, 0L))
            waitMs(5_000)
        }
        assertEquals(MotionState.PARKED, c.state.value.motion)
    }

    @Test
    fun gpsJitterBreaksStationaryAndRequiresNewConfirmation() = runTest {
        val gps = FakeGps()
        val c = controller(gps)
        stoppedFor(c, 5_000)
        assertTrue(c.confirmParked())
        gps.fixes.tryEmit(GpsSpeedFix(5f, 0L)) // between parked (<3) and moving (>8) thresholds
        runCurrent()
        assertEquals(MotionState.UNKNOWN, c.state.value.motion)
        gps.fixes.tryEmit(GpsSpeedFix(0f, 0L))
        runCurrent()
        assertEquals(MotionState.STOPPED_UNCONFIRMED, c.state.value.motion)
    }

    @Test
    fun phoneVideoBlockedWhileConnectedWithoutAnyMotionSignal() = runTest {
        val c = controller()
        c.onCarConnectionChanged(true)
        runCurrent()
        c.onCarSpeedUnavailable()
        assertFalse(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
        c.onCarConnectionChanged(false)
        assertTrue(c.state.value.videoAllowedOn(DisplayTarget.PHONE))
    }
}
