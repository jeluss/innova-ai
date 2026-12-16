package com.innova.drive.core.navigation

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationPermission
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.QuotaStatus
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** TEST-ONLY straight route north (not a real road). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NavigationSessionImplTest {
    private val pts = (0..10).map { GeoPoint(41.0 + it * 0.001, 29.0) }
    private val cum = pts.indices.map { i -> if (i == 0) 0.0 else (1..i).sumOf { pts[it - 1].distanceTo(pts[it]) } }
    private val route = Route(
        id = 0, path = pts, cumulativeMeters = cum, lengthMeters = cum.last(), travelTime = Duration.ofMinutes(2),
        trafficDelay = Duration.ZERO, departure = null, arrival = null,
        instructions = listOf(
            RouteInstruction("depart", "Kuzeye ilerleyin", 0.0, pts[0], null, null),
            RouteInstruction("arrive", "Varış", cum.last(), pts.last(), null, null),
        ),
        speedLimits = emptyList(), traffic = emptyList(), tolls = emptyList(),
    )
    private val dest = Destination("Örnek Hedef", pts.last())

    private class FakeLocation : LocationProvider {
        val fixes = Channel<DataResult<LocationFix>>(Channel.UNLIMITED)
        var active = 0
        var highAccuracy = false
        override val permission: StateFlow<LocationPermission> = MutableStateFlow(LocationPermission.PRECISE)
        override fun refreshPermission() = Unit
        override suspend fun currentLocation(maxAgeMs: Long, timeoutMs: Long): DataResult<LocationFix> = DataResult.Error(AppError.LocationUnavailable)
        override fun locationUpdates(intervalMs: Long, highAccuracy: Boolean): Flow<DataResult<LocationFix>> {
            this.highAccuracy = highAccuracy
            return fixes.receiveAsFlow().onStart { active++ }.onCompletion { active-- }
        }
        fun send(p: GeoPoint) = fixes.trySend(DataResult.Success(LocationFix(p, 5f, 10f, 0f, null, 0, 0, "gps"), DataProvenance("gps", Instant.EPOCH)))
    }

    private class FakeVoice : VoiceGuide {
        val spoken = mutableListOf<String>()
        var stops = 0
        override fun speak(text: String) { spoken += text }
        override fun stop() { stops++ }
        override fun shutdown() = Unit
    }

    private inner class FakeRoutes : NavigationRepository {
        val requests = mutableListOf<RouteRequest>()
        override suspend fun calculate(request: RouteRequest): DataResult<RoutePlan> {
            requests += request
            return DataResult.Success(RoutePlan(request, listOf(route.copy(id = 9)), Instant.EPOCH), DataProvenance("t", Instant.EPOCH))
        }
        override suspend fun quota(): List<QuotaStatus> = emptyList()
    }

    private class FakeSettings(initial: com.innova.drive.core.model.AppSettings = com.innova.drive.core.model.AppSettings()) : com.innova.drive.core.model.SettingsRepository {
        override val settings = MutableStateFlow(initial)
        override suspend fun update(transform: (com.innova.drive.core.model.AppSettings) -> com.innova.drive.core.model.AppSettings) { settings.value = transform(settings.value) }
    }

    private fun TestScope.session(
        location: FakeLocation,
        voice: FakeVoice,
        routes: NavigationRepository = FakeRoutes(),
        settings: FakeSettings = FakeSettings(),
    ) = NavigationSessionImpl(
        location, routes, voice, TimeSource { testScheduler.currentTime }, backgroundScope,
        RecentDestinations(ApplicationProvider.getApplicationContext()), settings,
    )

    @Test fun startTracksPositionAndSpeaksFirstInstruction_stopEndsGps() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val s = session(loc, voice)
        s.start(dest, route)
        runCurrent()
        assertEquals(1, loc.active)
        assertTrue(loc.highAccuracy)
        assertEquals("Kuzeye ilerleyin", voice.spoken.first())
        loc.send(pts[3])
        runCurrent()
        assertEquals(cum[3], s.session.value!!.progress!!.alongMeters, 1.0)
        assertTrue(pts[3].distanceTo(s.session.value!!.position!!) < 1.0)
        assertEquals(0f, s.session.value!!.headingDegrees!!, 1f) // route runs north
        assertEquals(36f, s.session.value!!.speedKmh!!, 0.1f)
        s.stop()
        runCurrent()
        assertNull(s.session.value)
        assertEquals(0, loc.active)
    }

    @Test fun arrivalHoldsThenEnds_andDestinationIsRecent() = runTest {
        val loc = FakeLocation()
        val s = session(loc, FakeVoice())
        s.start(dest, route)
        runCurrent()
        loc.send(pts.last())
        runCurrent()
        assertTrue(s.session.value!!.arrived)
        assertEquals("Örnek Hedef", (s.recents as StateFlow<List<Destination>>).value.first().name)
        advanceTimeBy(NavigationSessionImpl.ARRIVED_HOLD_MS + 1)
        runCurrent()
        assertNull(s.session.value)
        assertEquals(0, loc.active)
    }

    @Test fun offRouteReroutes_onceForThreeBadSamples() = runTest {
        val loc = FakeLocation()
        val routes = FakeRoutes()
        val s = session(loc, FakeVoice(), routes)
        s.start(dest, route)
        runCurrent()
        advanceTimeBy(NavigationEngine.REROUTE_MIN_INTERVAL_MS + 1)
        repeat(NavigationEngine.OFF_ROUTE_SAMPLES) { loc.send(GeoPoint(41.003, 29.01)) }
        runCurrent()
        assertEquals(1, routes.requests.size)
        assertEquals(9, s.session.value!!.route.id)
        assertFalse(s.session.value!!.rerouting)
    }

    @Test fun voiceOffInSettingsStartsMuted() = runTest {
        val voice = FakeVoice()
        val s = session(FakeLocation(), voice, settings = FakeSettings(com.innova.drive.core.model.AppSettings(navVoiceGuidance = false)))
        runCurrent()
        s.start(dest, route)
        runCurrent()
        assertTrue(s.session.value!!.muted)
        assertTrue(voice.spoken.isEmpty())
    }

    @Test fun addStopReroutesThroughItWithPreferences_andReachedStopIsDropped() = runTest {
        val loc = FakeLocation()
        val routes = FakeRoutes()
        val prefs = FakeSettings(com.innova.drive.core.model.AppSettings(navAvoids = setOf(com.innova.drive.core.model.RouteAvoid.TOLL_ROADS)))
        val s = session(loc, FakeVoice(), routes, prefs)
        runCurrent()
        s.start(dest, route)
        runCurrent()
        loc.send(pts[2])
        runCurrent()
        val stop = Destination("Örnek Durak", pts[5])
        s.addStop(stop)
        runCurrent()
        val req = routes.requests.single()
        assertEquals(listOf(pts[5]), req.waypoints)
        assertEquals(setOf(com.innova.drive.core.model.RouteAvoid.TOLL_ROADS), req.avoids)
        assertEquals(listOf(stop), s.session.value!!.stops)
        // Reaching the stop drops it, so later reroutes no longer pass through it.
        loc.send(pts[5])
        runCurrent()
        assertTrue(s.session.value!!.stops.isEmpty())
    }

    @Test fun muteStopsSpeech_andSilencesAnnouncements() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val s = session(loc, voice)
        s.start(dest, route)
        runCurrent()
        s.setMuted(true)
        val before = voice.spoken.size
        loc.send(pts.last())
        runCurrent()
        assertEquals(before, voice.spoken.size)
        assertTrue(voice.stops > 0)
    }

    /** Routing that answers only when the test completes [gate] (a slow TomTom reroute). */
    private inner class SlowRoutes : NavigationRepository {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var calls = 0
        override suspend fun calculate(request: RouteRequest): DataResult<RoutePlan> {
            calls++
            gate.await()
            return DataResult.Success(RoutePlan(request, listOf(route.copy(id = 77)), Instant.EPOCH), DataProvenance("t", Instant.EPOCH))
        }
        override suspend fun quota(): List<QuotaStatus> = emptyList()
    }

    /** Regression: a reroute still running when a new route is started must not replace the new route. */
    @Test fun staleRerouteIsDroppedWhenANewSessionStarts() = runTest {
        val loc = FakeLocation()
        val routes = SlowRoutes()
        val s = session(loc, FakeVoice(), routes)
        s.start(dest, route)
        runCurrent()
        advanceTimeBy(NavigationEngine.REROUTE_MIN_INTERVAL_MS + 1)
        repeat(NavigationEngine.OFF_ROUTE_SAMPLES) { loc.send(GeoPoint(41.003, 29.01)) }
        runCurrent()
        assertEquals(1, routes.calls)
        assertTrue(s.session.value!!.rerouting)
        val other = Destination("Başka Hedef", pts[6])
        s.start(other, route.copy(id = 5))
        runCurrent()
        routes.gate.complete(Unit)
        runCurrent()
        assertEquals(5, s.session.value!!.route.id)
        assertEquals("Başka Hedef", s.session.value!!.destination.name)
        assertFalse(s.session.value!!.rerouting)
    }

    /** Regression: stopping while a reroute runs leaves the session ended (the late answer is ignored). */
    @Test fun stopDuringRerouteStaysStopped() = runTest {
        val loc = FakeLocation()
        val routes = SlowRoutes()
        val s = session(loc, FakeVoice(), routes)
        s.start(dest, route)
        runCurrent()
        advanceTimeBy(NavigationEngine.REROUTE_MIN_INTERVAL_MS + 1)
        repeat(NavigationEngine.OFF_ROUTE_SAMPLES) { loc.send(GeoPoint(41.003, 29.01)) }
        runCurrent()
        s.stop()
        routes.gate.complete(Unit)
        runCurrent()
        assertNull(s.session.value)
        assertEquals(0, loc.active)
    }

    /** Regression: the arrival hold of a finished guidance never ends the next guidance early. */
    @Test fun oldArrivalHoldDoesNotEndTheNextSession() = runTest {
        val loc = FakeLocation()
        val s = session(loc, FakeVoice())
        s.start(dest, route)
        runCurrent()
        loc.send(pts.last())
        runCurrent()
        assertTrue(s.session.value!!.arrived)
        advanceTimeBy(5_000)
        val next = Destination("Yakın Hedef", pts.last())
        s.start(next, route)
        runCurrent()
        advanceTimeBy(1_000)
        loc.send(pts.last())
        runCurrent()
        assertTrue(s.session.value!!.arrived)
        // 20 s after the FIRST arrival: the second guidance (arrived 6 s later) must still be on screen.
        advanceTimeBy(NavigationSessionImpl.ARRIVED_HOLD_MS - 6_000 + 100)
        runCurrent()
        assertEquals("Yakın Hedef", s.session.value?.destination?.name)
        advanceTimeBy(6_000)
        runCurrent()
        assertNull(s.session.value)
    }
}
