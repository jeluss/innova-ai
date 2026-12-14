package com.innova.drive.data.trip

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoTripRecorderTest {
    private class FakeSafety : SafetyController {
        override val state = MutableStateFlow(SafetyState(MotionState.UNKNOWN, false, false, null, null))
        fun set(connected: Boolean, motion: MotionState, kmh: Float? = null) {
            state.value = SafetyState(motion, connected, connected, kmh, null)
        }
        override fun onCarConnectionChanged(connected: Boolean) = Unit
        override fun onCarSpeed(metersPerSecond: Float?) = Unit
        override fun onCarSpeedUnavailable() = Unit
    }

    private class FakeTrips : TripRepository {
        var active = false
        var starts = 0
        var stops = 0
        override val activeTrip: Flow<TripStats?> = flowOf(null)
        override val history: Flow<List<TripStats>> = flowOf(emptyList())
        override val lastParkedLocation: Flow<ParkedLocation?> = flowOf(null)
        override suspend fun startTrip() { if (!active) { active = true; starts++ } }
        override suspend fun stopTrip() { if (active) { active = false; stops++ } }
        override suspend fun saveParkedLocation(location: GeoPoint, note: String?) = Unit
        override suspend fun deleteHistory() = Unit
    }

    @Test fun startsOnMovementAndEndsAfterLongStop() = runTest {
        val safety = FakeSafety()
        val trips = FakeTrips()
        val job = backgroundScope
        AutoTripRecorder(safety, trips).start(job)
        runCurrent()
        safety.set(true, MotionState.STOPPED)
        runCurrent()
        assertEquals(0, trips.starts) // connected but not moving: nothing yet
        safety.set(true, MotionState.MOVING, 30f)
        runCurrent()
        assertEquals(1, trips.starts)
        // Speed changes while moving do not restart anything.
        safety.set(true, MotionState.MOVING, 50f)
        runCurrent()
        assertEquals(1, trips.starts)
        // Red light: 90 s stop, then moving again → same trip.
        safety.set(true, MotionState.STOPPED)
        advanceTimeBy(90_000)
        safety.set(true, MotionState.MOVING)
        runCurrent()
        assertEquals(0, trips.stops)
        assertEquals(1, trips.starts)
        // Parked: the trip ends after 3 min standing still.
        safety.set(true, MotionState.PARKED)
        advanceTimeBy(AutoTripRecorder.IDLE_STOP_MS - 1)
        assertEquals(0, trips.stops)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, trips.stops)
    }

    @Test fun disconnectEndsAtOnce() = runTest {
        val safety = FakeSafety()
        val trips = FakeTrips()
        AutoTripRecorder(safety, trips).start(backgroundScope)
        safety.set(true, MotionState.MOVING)
        runCurrent()
        safety.set(false, MotionState.UNKNOWN)
        runCurrent()
        assertEquals(1, trips.stops)
        assertEquals(false, trips.active)
    }
}
