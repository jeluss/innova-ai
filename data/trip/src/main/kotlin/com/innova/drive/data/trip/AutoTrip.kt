package com.innova.drive.data.trip

import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.TripRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Reduced drive state for trip recording: connected to the car and moving. */
data class DriveSignal(val carConnected: Boolean, val moving: Boolean)

/**
 * Trips record themselves: a trip starts when the car is connected and the car (or GPS) reports movement, and ends
 * after the car has stood still for [idleStopMs] (traffic lights and short queues stay in the same trip) or at once when
 * Android Auto disconnects. There is no manual start. Trip recording off in settings still wins ([TripRecorder.start]).
 */
@Singleton
class AutoTripRecorder @Inject constructor(
    private val safety: SafetyController,
    private val trips: TripRepository,
) {
    var idleStopMs: Long = IDLE_STOP_MS
    private var job: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(scope: CoroutineScope) {
        if (job != null) return
        job = scope.launch {
            safety.state
                .map { DriveSignal(it.carConnected, it.motion == MotionState.MOVING) }
                .distinctUntilChanged()
                .collectLatest { s ->
                    when {
                        s.carConnected && s.moving -> runCatching { trips.startTrip() }
                        !s.carConnected -> runCatching { trips.stopTrip() }
                        else -> {
                            // Standing still while connected: end the trip only if it stays that way.
                            delay(idleStopMs)
                            runCatching { trips.stopTrip() }
                        }
                    }
                }
        }
    }

    companion object {
        /** A stop longer than this ends the trip (3 min). */
        const val IDLE_STOP_MS = 180_000L
    }
}
