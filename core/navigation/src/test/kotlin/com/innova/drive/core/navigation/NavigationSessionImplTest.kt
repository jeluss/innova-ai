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
import com.innova.drive.core.model.RouteCamera
import com.innova.drive.core.model.RouteCameraKind
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.SpeedCameraRepository
import com.innova.drive.core.model.RouteSection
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
        fun send(p: GeoPoint, accuracy: Float = 5f, speedMs: Float = 10f) =
            fixes.trySend(DataResult.Success(LocationFix(p, accuracy, speedMs, 0f, null, 0, 0, "gps"), DataProvenance("gps", Instant.EPOCH)))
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

    /** TEST-ONLY cameras (not real OSM data). [gate] holds the answer until completed (slow Overpass). */
    private class FakeCameras(var result: DataResult<List<RouteCamera>> = DataResult.Success(emptyList(), DataProvenance("osm", Instant.EPOCH))) : SpeedCameraRepository {
        val paths = mutableListOf<List<GeoPoint>>()
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        override suspend fun camerasAlong(path: List<GeoPoint>, corridorMeters: Double): DataResult<List<RouteCamera>> {
            paths += path
            gate?.await()
            return result
        }
        override suspend fun camerasNear(center: GeoPoint, radiusMeters: Double): DataResult<List<RouteCamera>> = DataResult.Success(emptyList(), DataProvenance("osm", Instant.EPOCH))
    }

    private class FakeSafety(carKmh: Float? = null) : SafetyController {
        override val state = MutableStateFlow(
            SafetyState(MotionState.MOVING, carConnected = carKmh != null, carSpeedAvailable = carKmh != null, lastCarSpeedKmh = carKmh, lastGpsSpeedKmh = null),
        )
        override fun onCarConnectionChanged(connected: Boolean) = Unit
        override fun onCarSpeed(metersPerSecond: Float?) = Unit
        override fun onCarSpeedUnavailable() = Unit
    }

    private fun TestScope.session(
        location: FakeLocation,
        voice: FakeVoice,
        routes: NavigationRepository = FakeRoutes(),
        // Camera warnings are opt-in in the app; these tests exercise them switched on.
        settings: FakeSettings = FakeSettings(com.innova.drive.core.model.AppSettings(navSpeedCameras = true)),
        cameras: FakeCameras = FakeCameras(),
        safety: FakeSafety = FakeSafety(),
        network: FakeNetwork = FakeNetwork(),
    ) = NavigationSessionImpl(
        location, routes, voice, TimeSource { testScheduler.currentTime }, backgroundScope,
        RecentDestinations(ApplicationProvider.getApplicationContext()), settings, cameras, safety, network,
    )

    private class FakeNetwork(online: Boolean = true) : NetworkState {
        override val online = MutableStateFlow(online)
    }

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

    // ---------------- Speed cameras ----------------

    private fun cam(id: String, at: Double, kind: RouteCameraKind = RouteCameraKind.FIXED, limit: Int? = 70, section: String? = null) =
        RouteCamera(id, GeoPoint(41.0, 29.0), kind, limit, null, at, section)

    @Test fun camerasOffByDefault_noDownloadNoBadgeNoSpeech() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val cams = FakeCameras(DataResult.Success(listOf(cam("c1", cum[8])), DataProvenance("osm", Instant.EPOCH)))
        val s = session(loc, voice, settings = FakeSettings(), cameras = cams)
        s.start(dest, route)
        runCurrent()
        loc.send(pts[4])
        runCurrent()
        assertTrue(cams.paths.isEmpty())
        assertEquals(null, s.session.value!!.camera)
        assertTrue(voice.spoken.none { "kamera" in it })
    }

    @Test fun camerasLoadedForTheRoute_badgeDistance_andSpokenOnce() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val cams = FakeCameras(DataResult.Success(listOf(cam("c1", cum[8])), DataProvenance("osm", Instant.EPOCH)))
        val s = session(loc, voice, cameras = cams)
        s.start(dest, route)
        runCurrent()
        assertEquals(route.path, cams.paths.single())
        loc.send(pts[2])
        runCurrent()
        val c = s.session.value!!.camera!!
        assertEquals("c1", c.camera.id)
        assertEquals(cum[8] - cum[2], c.distanceMeters, 1.0)
        assertTrue(voice.spoken.none { "kamera" in it }) // 666 m: not yet
        loc.send(pts[4]) // 444 m
        runCurrent()
        assertEquals(1, voice.spoken.count { it == "400 metre sonra hız kamerası, sınır 70" })
        loc.send(pts[5])
        loc.send(pts[6])
        runCurrent()
        assertEquals(1, voice.spoken.count { "kamera" in it })
    }

    @Test fun cameraPhrase_respectsMute() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val s = session(loc, voice, cameras = FakeCameras(DataResult.Success(listOf(cam("c1", cum[8])), DataProvenance("osm", Instant.EPOCH))))
        s.start(dest, route)
        runCurrent()
        s.setMuted(true)
        loc.send(pts[4])
        runCurrent()
        assertTrue(voice.spoken.none { "kamera" in it })
        assertEquals("c1", s.session.value!!.camera!!.camera.id) // still shown
    }

    @Test fun cameraErrorWithCache_usesCachedCameras() = runTest {
        val loc = FakeLocation()
        val s = session(loc, FakeVoice(), cameras = FakeCameras(DataResult.Error(AppError.NoNetwork, cached = listOf(cam("c1", cum[8])))))
        s.start(dest, route)
        runCurrent()
        loc.send(pts[3])
        runCurrent()
        assertEquals("c1", s.session.value!!.camera!!.camera.id)
    }

    @Test fun averageSection_chipInStateAndPhrases() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val list = listOf(cam("s", cum[2], RouteCameraKind.AVERAGE_START, 50, "sec"), cam("e", cum[6], RouteCameraKind.AVERAGE_END, 50, "sec"))
        val s = session(loc, voice, cameras = FakeCameras(DataResult.Success(list, DataProvenance("osm", Instant.EPOCH))))
        s.start(dest, route)
        runCurrent()
        loc.send(pts[3])
        runCurrent()
        assertEquals(50, s.session.value!!.averageSpeed!!.limitKmh)
        assertTrue("Ortalama hız koridoru başladı, sınır 50" in voice.spoken)
        loc.send(pts[7])
        runCurrent()
        assertNull(s.session.value!!.averageSpeed)
        // The arrival instruction is due at the same fix: it is spoken first, the section end on the next update.
        assertTrue(voice.spoken.last().endsWith("hedefinize ulaşacaksınız"))
        loc.send(pts[7])
        runCurrent()
        assertEquals("Koridor bitti", voice.spoken.last())
        assertEquals(1, voice.spoken.count { it == "Koridor bitti" })
    }

    @Test fun slowCameraDownload_cancelledByStop_neverApplied() = runTest {
        val loc = FakeLocation()
        val cams = FakeCameras(DataResult.Success(listOf(cam("c1", cum[8])), DataProvenance("osm", Instant.EPOCH))).apply { gate = kotlinx.coroutines.CompletableDeferred() }
        val s = session(loc, FakeVoice(), cameras = cams)
        s.start(dest, route)
        runCurrent()
        s.stop()
        cams.gate!!.complete(Unit)
        runCurrent()
        assertNull(s.session.value)
        // A new session does not inherit the old download.
        cams.gate = null
        s.start(dest, route.copy(id = 3))
        runCurrent()
        loc.send(pts[3])
        runCurrent()
        assertEquals("c1", s.session.value!!.camera!!.camera.id)
        assertEquals(2, cams.paths.size)
    }

    // ---------------- Tunnel mode ----------------

    /** TEST-ONLY 11 km straight route north with a tunnel from 2 to 3 km (not a real road). */
    private val longPts = (0..100).map { GeoPoint(41.0 + it * 0.001, 29.0) }
    private val longCum = FixtureRoutes.cumulative(longPts)
    private val longRoute = Route(
        id = 1, path = longPts, cumulativeMeters = longCum, lengthMeters = longCum.last(), travelTime = Duration.ofMinutes(10),
        trafficDelay = Duration.ZERO, departure = null, arrival = null,
        instructions = listOf(
            RouteInstruction("depart", "Kuzeye ilerleyin", 0.0, longPts[0], null, null),
            RouteInstruction("arrive", "Varış", longCum.last(), longPts.last(), null, null),
        ),
        speedLimits = emptyList(), traffic = emptyList(), tolls = emptyList(), tunnels = listOf(RouteSection(18, 27)),
    )
    private val longDest = Destination("Örnek Uzak Hedef", longPts.last())

    @Test fun gpsLost_carMovesAlongRoute_inTunnel_thenSnapsBackWithoutJumps() = runTest {
        val loc = FakeLocation()
        val routes = FakeRoutes()
        val s = session(loc, FakeVoice(), routes)
        s.start(longDest, longRoute)
        runCurrent()
        advanceTimeBy(NavigationEngine.REROUTE_MIN_INTERVAL_MS + 1)
        loc.send(longPts[18], speedMs = 20f)
        runCurrent()
        val enteredAt = s.session.value!!.progress!!.alongMeters
        assertFalse(s.session.value!!.deadReckoning)
        // No fixes: after > 2 s the car keeps moving along the route at 20 m/s.
        advanceTimeBy(5_000)
        runCurrent()
        val v = s.session.value!!
        assertTrue(v.deadReckoning)
        assertTrue(v.inTunnel)
        assertEquals(enteredAt + 100.0, v.progress!!.alongMeters, 25.0)
        assertTrue(longPts[18].distanceTo(v.position!!) > 60.0)
        assertNull(v.speedKmh) // no car speed: nothing measured to show
        // Wild inaccurate fixes in the tunnel: ignored, no reroute.
        repeat(5) { loc.send(GeoPoint(41.02, 29.02), accuracy = 300f) }
        runCurrent()
        assertTrue(routes.requests.isEmpty())
        assertTrue(s.session.value!!.deadReckoning)
        // GPS back 60 m behind the estimate: no backward jump over 40 m, guiding goes on.
        val est = s.session.value!!.progress!!.alongMeters
        loc.send(RouteGeometry.pointAt(longRoute, est - 60), speedMs = 20f)
        runCurrent()
        val back = s.session.value!!
        assertFalse(back.deadReckoning)
        assertTrue(est - back.progress!!.alongMeters <= NavigationEngine.BACKTRACK_M)
        assertTrue(routes.requests.isEmpty())
    }

    @Test fun deadReckoning_usesCarSpeed_whenAndroidAutoGivesOne() = runTest {
        val loc = FakeLocation()
        val s = session(loc, FakeVoice(), safety = FakeSafety(carKmh = 36f))
        s.start(longDest, longRoute)
        runCurrent()
        loc.send(longPts[40], speedMs = 30f)
        runCurrent()
        val from = s.session.value!!.progress!!.alongMeters
        advanceTimeBy(4_000)
        runCurrent()
        val v = s.session.value!!
        assertTrue(v.deadReckoning)
        assertFalse(v.inTunnel)
        assertEquals(36f, v.speedKmh!!, 0.01f)
        assertEquals(from + 40.0, v.progress!!.alongMeters, 5.0) // 10 m/s for 4 s since the last fix, not 30 m/s
    }

    @Test fun deadReckoning_stopsAtTheCap() = runTest {
        val loc = FakeLocation()
        val s = session(loc, FakeVoice())
        s.start(longDest, longRoute)
        runCurrent()
        loc.send(longPts[10], speedMs = 30f)
        runCurrent()
        val from = s.session.value!!.progress!!.alongMeters
        advanceTimeBy(DeadReckoning.CAP_MS + 5_000)
        runCurrent()
        val v = s.session.value!!
        assertFalse(v.deadReckoning)
        assertTrue(v.progress!!.alongMeters - from <= DeadReckoning.CAP_METERS)
        assertFalse(v.arrived)
    }

    // ---------------- Offline guidance / reroute

    /** TEST-ONLY routing: fails (thrown IOException or [error]) while [failing]; then answers a route with id 9. */
    private inner class FlakyRoutes(var failing: Boolean = true, val throwIo: Boolean = true, val error: AppError = AppError.NoNetwork) : NavigationRepository {
        val requests = mutableListOf<RouteRequest>()
        override suspend fun calculate(request: RouteRequest): DataResult<RoutePlan> {
            requests += request
            if (failing) {
                if (throwIo) throw java.io.IOException("offline")
                return DataResult.Error(error)
            }
            return DataResult.Success(RoutePlan(request, listOf(route.copy(id = 9)), Instant.EPOCH), DataProvenance("t", Instant.EPOCH))
        }
        override suspend fun quota(): List<QuotaStatus> = emptyList()
    }

    private val offRoute = GeoPoint(41.003, 29.01)

    private fun TestScope.goOffRoute(loc: FakeLocation) {
        advanceTimeBy(NavigationEngine.REROUTE_MIN_INTERVAL_MS + 1)
        repeat(NavigationEngine.OFF_ROUTE_SAMPLES) { loc.send(offRoute) }
        runCurrent()
    }

    @Test fun failedReroute_keepsGuidingOnOldRoute_withPendingFlag() = runTest {
        val loc = FakeLocation()
        val voice = FakeVoice()
        val routes = FlakyRoutes()
        val s = session(loc, voice, routes)
        s.start(dest, route)
        runCurrent()
        goOffRoute(loc)
        assertEquals(1, routes.requests.size)
        val v = s.session.value!!
        assertEquals(0, v.route.id)
        assertTrue(v.reroutePending)
        assertFalse(v.rerouting)
        assertEquals(GuidanceConnection.REROUTE_PENDING, guidanceConnection(v))
        // Back on the old route: progress, arrival time and turns go on from the loaded route; nothing pending.
        loc.send(pts[5])
        runCurrent()
        val back = s.session.value!!
        assertEquals(cum[5], back.progress!!.alongMeters, 1.0)
        assertTrue(back.progress!!.arrival.toEpochMilli() > testScheduler.currentTime)
        assertFalse(back.reroutePending)
        // No retry after that.
        advanceTimeBy(30 * 60_000L)
        runCurrent()
        assertEquals(1, routes.requests.size)
    }

    @Test fun failedReroute_retriesWithBackoff_underVirtualTime_thenApplies() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes(throwIo = false, error = AppError.Timeout)
        val s = session(loc, FakeVoice(), routes)
        s.start(dest, route)
        runCurrent()
        goOffRoute(loc)
        assertEquals(1, routes.requests.size)
        // First retry not before the minimum interval.
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MIN_MS - 1)
        runCurrent()
        assertEquals(1, routes.requests.size)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(2, routes.requests.size)
        // Second retry: backoff doubles (10–20 s), never sooner than the minimum.
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MIN_MS - 1)
        runCurrent()
        assertEquals(2, routes.requests.size)
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MIN_MS + 2)
        runCurrent()
        assertEquals(3, routes.requests.size)
        // Server fine again: the next retry applies the new route and clears the status.
        routes.failing = false
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MAX_MS)
        runCurrent()
        assertEquals(4, routes.requests.size)
        val v = s.session.value!!
        assertEquals(9, v.route.id)
        assertFalse(v.reroutePending)
        assertFalse(v.rerouting)
    }

    @Test fun offline_noRequestAtAll_thenImmediateRerouteWhenConnectionReturns() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes(failing = false)
        val net = FakeNetwork(online = false)
        val s = session(loc, FakeVoice(), routes, network = net)
        s.start(dest, route)
        runCurrent()
        assertTrue(s.session.value!!.offline)
        goOffRoute(loc)
        // Keep driving off the route for 10 minutes: offline, so not a single (quota-counted) request.
        repeat(120) {
            advanceTimeBy(5_000)
            loc.send(offRoute)
            runCurrent()
        }
        assertEquals(0, routes.requests.size)
        val v = s.session.value!!
        assertTrue(v.reroutePending)
        assertEquals(GuidanceConnection.OFFLINE_REROUTE, guidanceConnection(v))
        assertEquals(0, v.route.id)
        // Connection back: one request right away.
        net.online.value = true
        runCurrent()
        assertEquals(1, routes.requests.size)
        val after = s.session.value!!
        assertEquals(9, after.route.id)
        assertFalse(after.offline)
        assertFalse(after.reroutePending)
        assertEquals(null, guidanceConnection(after))
    }

    @Test fun failingWhileOnline_isCapped_noRerouteLoop_thenConnectionReturnRetriesOnce() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes()
        val net = FakeNetwork(online = true)
        val s = session(loc, FakeVoice(), routes, network = net)
        s.start(dest, route)
        runCurrent()
        goOffRoute(loc)
        // Two hours off the route with fixes every 5 s: engine asks again and again, the session stays capped.
        repeat(1_440) {
            advanceTimeBy(5_000)
            loc.send(offRoute)
            runCurrent()
        }
        assertEquals(NavigationSessionImpl.REROUTE_MAX_ATTEMPTS, routes.requests.size)
        assertTrue(s.session.value!!.reroutePending)
        assertEquals(0, s.session.value!!.route.id)
        // Lost and regained connection: a fresh attempt at once.
        net.online.value = false
        runCurrent()
        assertTrue(s.session.value!!.offline)
        net.online.value = true
        runCurrent()
        assertEquals(NavigationSessionImpl.REROUTE_MAX_ATTEMPTS + 1, routes.requests.size)
    }

    @Test fun connectionRegainedCancelsBackoffTimer_andRetriesNow() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes()
        val net = FakeNetwork(online = true)
        val s = session(loc, FakeVoice(), routes, network = net)
        s.start(dest, route)
        runCurrent()
        goOffRoute(loc)
        assertEquals(1, routes.requests.size)
        net.online.value = false
        runCurrent()
        // The backoff timer fires while offline: no request.
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MAX_MS)
        runCurrent()
        assertEquals(1, routes.requests.size)
        routes.failing = false
        net.online.value = true
        runCurrent()
        assertEquals(2, routes.requests.size)
        assertEquals(9, s.session.value!!.route.id)
        // No timer left behind.
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MAX_MS * 4)
        runCurrent()
        assertEquals(2, routes.requests.size)
    }

    @Test fun nonRetryableError_noBackoffRetries() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes(throwIo = false, error = AppError.RateLimited(null))
        val s = session(loc, FakeVoice(), routes)
        s.start(dest, route)
        runCurrent()
        goOffRoute(loc)
        assertEquals(1, routes.requests.size)
        assertFalse(s.session.value!!.reroutePending)
        assertFalse(s.session.value!!.rerouting)
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MAX_MS)
        runCurrent()
        assertEquals(1, routes.requests.size)
    }

    @Test fun stopWhilePending_cancelsRetries() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes()
        val s = session(loc, FakeVoice(), routes)
        s.start(dest, route)
        runCurrent()
        goOffRoute(loc)
        s.stop()
        advanceTimeBy(NavigationSessionImpl.REROUTE_RETRY_MAX_MS * 4)
        runCurrent()
        assertEquals(1, routes.requests.size)
        assertNull(s.session.value)
    }

    @Test fun addStopOffline_staysPendingOnRoute_andIsFetchedWhenOnline() = runTest {
        val loc = FakeLocation()
        val routes = FlakyRoutes(failing = false)
        val net = FakeNetwork(online = false)
        val s = session(loc, FakeVoice(), routes, network = net)
        s.start(dest, route)
        runCurrent()
        loc.send(pts[2])
        runCurrent()
        s.addStop(Destination("Durak", pts[6]))
        runCurrent()
        assertTrue(s.session.value!!.reroutePending)
        // Driving on the old route does not drop a stop change.
        loc.send(pts[3])
        runCurrent()
        assertTrue(s.session.value!!.reroutePending)
        assertEquals(0, routes.requests.size)
        net.online.value = true
        runCurrent()
        assertEquals(1, routes.requests.size)
        assertEquals(listOf(pts[6]), routes.requests.single().waypoints)
        assertFalse(s.session.value!!.reroutePending)
    }
}
