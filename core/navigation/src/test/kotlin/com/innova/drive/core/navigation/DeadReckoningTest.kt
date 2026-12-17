package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tunnel mode: [DeadReckoning] and [NavigationEngine.deadReckon] / catch-up. TEST-ONLY straight route (not a real road). */
class DeadReckoningTest {
    /** ~11 km straight north, a point every ~111 m. */
    private val pts = (0..100).map { GeoPoint(41.0 + it * 0.001, 29.0) }
    private val cum = FixtureRoutes.cumulative(pts)
    private val route = Route(
        id = 0, path = pts, cumulativeMeters = cum, lengthMeters = cum.last(), travelTime = Duration.ofMinutes(10),
        trafficDelay = Duration.ZERO, departure = null, arrival = null,
        instructions = listOf(
            RouteInstruction("depart", "Başlayın", 0.0, pts[0], null, null),
            RouteInstruction("turnRight", "Sağa dönün", cum[30], pts[30], "Örnek Caddesi", null),
            RouteInstruction("arrive", "Varış", cum.last(), pts.last(), null, null),
        ),
        speedLimits = emptyList(), traffic = emptyList(), tolls = emptyList(),
    )

    @Test fun noEstimateWhileFixesAreFresh_orWithoutAnOnRouteFix() {
        val dr = DeadReckoning(route)
        assertNull(dr.tick(5_000, null)) // never had a fix
        dr.onReliableFix(500.0, 72f, onRoute = false, nowMs = 0)
        assertNull(dr.tick(5_000, null)) // last fix was off the route
        dr.onReliableFix(500.0, 72f, onRoute = true, nowMs = 10_000)
        assertNull(dr.tick(11_000, null))
        assertNull(dr.tick(12_000, null)) // exactly 2 s: not yet
        assertNotNull(dr.tick(12_500, null))
    }

    @Test fun advancesWithLastGpsSpeed_fromTheLastFix() {
        val dr = DeadReckoning(route)
        dr.onReliableFix(1_000.0, 72f, onRoute = true, nowMs = 0) // 20 m/s
        val a = dr.tick(3_000, null)!!
        assertEquals(1_060.0, a.alongMeters, 1e-6)
        assertEquals(72f, a.speedKmh)
        assertEquals(1_080.0, dr.tick(4_000, null)!!.alongMeters, 1e-6)
        assertTrue(dr.active)
    }

    @Test fun carSpeedWinsOverLastGpsSpeed() {
        val dr = DeadReckoning(route)
        dr.onReliableFix(1_000.0, 72f, onRoute = true, nowMs = 0)
        val a = dr.tick(3_000, 36f)!! // 10 m/s
        assertEquals(1_030.0, a.alongMeters, 1e-6)
        // Car stopped in the tunnel: the estimate stops too.
        assertEquals(1_030.0, dr.tick(4_000, 0f)!!.alongMeters, 1e-6)
    }

    @Test fun cappedAt3km() {
        val dr = DeadReckoning(route)
        dr.onReliableFix(1_000.0, 108f, onRoute = true, nowMs = 0) // 30 m/s
        var last = 0.0
        var t = 3_000L
        while (true) {
            val e = dr.tick(t, null) ?: break
            last = e.alongMeters
            t += 1_000
        }
        assertTrue("bridged ${last - 1_000} m", last - 1_000 <= DeadReckoning.CAP_METERS && last - 1_000 > DeadReckoning.CAP_METERS - 31)
        assertTrue(dr.capped)
        assertFalse(dr.canBridge)
        assertNull(dr.tick(t + 10_000, null))
        // A reliable fix ends the outage; a new one may be bridged again.
        dr.onReliableFix(4_500.0, 50f, onRoute = true, nowMs = t + 20_000)
        assertTrue(dr.canBridge)
        assertNotNull(dr.tick(t + 23_000, null))
    }

    @Test fun cappedAt3Minutes() {
        val dr = DeadReckoning(route)
        dr.onReliableFix(1_000.0, 20f, onRoute = true, nowMs = 0) // slow queue: 3 min ≈ 1 km
        assertNotNull(dr.tick(DeadReckoning.CAP_MS, null))
        assertNull(dr.tick(DeadReckoning.CAP_MS + 1_000, null))
        assertTrue(dr.capped)
    }

    @Test fun neverReachesTheArrivalZone() {
        val dr = DeadReckoning(route)
        val end = cum.last()
        dr.onReliableFix(end - 200, 90f, onRoute = true, nowMs = 0)
        val e = dr.tick(30_000, null)!!
        assertTrue(e.alongMeters < end - NavigationEngine.ARRIVAL_M)
        val eng = NavigationEngine(route, 0)
        eng.update(RouteGeometry.pointAt(route, end - 200), 5f, 90f, 0)
        assertFalse(eng.deadReckon(e.alongMeters, 90f, 30_000).progress.arrived)
    }

    @Test fun engineDeadReckon_updatesTurnDistanceAndEta_neverReroutes() {
        val eng = NavigationEngine(route, 0)
        eng.update(RouteGeometry.pointAt(route, 1_000.0), 5f, 72f, 0)
        val u = eng.deadReckon(1_500.0, 72f, 25_000)
        assertEquals(1_500.0, u.progress.alongMeters, 1e-6)
        assertEquals(cum[30] - 1_500.0, u.progress.distanceToNextMeters!!, 1.0)
        assertEquals(0.0, u.progress.offRouteMeters, 0.0)
        assertFalse(u.rerouteNeeded)
        // Never backwards.
        assertEquals(1_500.0, eng.deadReckon(1_400.0, 72f, 26_000).progress.alongMeters, 1e-6)
    }

    @Test fun engineDeadReckon_announcesTheTurnInTheTunnel() {
        val eng = NavigationEngine(route, 0)
        eng.update(RouteGeometry.pointAt(route, 2_000.0), 5f, 50f, 0)
        val u = eng.deadReckon(cum[30] - 290, 50f, 60_000)
        assertEquals(1, u.announcements.size)
        assertEquals(1, u.announcements.single().band)
    }

    /** Estimate ran 300 m ahead of the car (it slowed down in the tunnel): back in steps ≤ 40 m, no reroute. */
    @Test fun recovery_estimateAhead_stepsBackAtMost40m() {
        val eng = NavigationEngine(route, 0)
        eng.update(RouteGeometry.pointAt(route, 1_000.0), 5f, 72f, 0)
        eng.deadReckon(2_300.0, 72f, 60_000)
        var shown = 2_300.0
        var real = 2_000.0
        var t = 61_000L
        repeat(20) {
            val u = eng.update(RouteGeometry.pointAt(route, real), 5f, 36f, t)
            val step = shown - u.progress.alongMeters
            assertTrue("backward step $step m", step <= NavigationEngine.BACKTRACK_M + 1e-6)
            assertFalse(u.rerouteNeeded)
            shown = u.progress.alongMeters
            real += 10.0
            t += 1_000
        }
        // Caught up with the real position.
        assertEquals(real - 10.0, shown, 1.0)
    }

    /** Estimate lagged 400 m behind (car faster than the last speed): smooth forward catch-up, then plain snapping. */
    @Test fun recovery_estimateBehind_smoothForwardCatchUp() {
        val eng = NavigationEngine(route, 0)
        eng.update(RouteGeometry.pointAt(route, 1_000.0), 5f, 72f, 0)
        eng.deadReckon(1_600.0, 72f, 30_000)
        val first = eng.update(RouteGeometry.pointAt(route, 2_000.0), 5f, 90f, 31_000).progress.alongMeters
        assertEquals(1_840.0, first, 1.0) // 60 % of the gap
        var along = first
        var real = 2_000.0
        repeat(8) {
            real += 25.0
            along = eng.update(RouteGeometry.pointAt(route, real), 5f, 90f, 32_000L + it * 1_000).progress.alongMeters
        }
        assertEquals(real, along, 1.0)
        // Normal again: GPS jitter 20 m back is held.
        assertEquals(real, eng.update(RouteGeometry.pointAt(route, real - 20), 5f, 5f, 50_000).progress.alongMeters, 1.0)
    }

    /** The car is found even when the estimate is far ahead of the plain search start (no false off-route). */
    @Test fun recovery_findsCarFarBehindEstimate() {
        val eng = NavigationEngine(route, 0)
        eng.update(RouteGeometry.pointAt(route, 1_000.0), 5f, 72f, 0)
        eng.deadReckon(3_900.0, 108f, 100_000)
        val u = eng.update(RouteGeometry.pointAt(route, 3_200.0), 5f, 30f, 101_000)
        assertTrue("off ${u.progress.offRouteMeters}", u.progress.offRouteMeters < 5.0)
        assertEquals(3_860.0, u.progress.alongMeters, 1.0)
    }

    @Test fun tunnelSectionsOfTheRealHighwayRoute() {
        val r = FixtureRoutes.highway
        assertEquals(1, r.tunnels.size)
        val t = r.tunnels.single()
        val mid = (r.cumulativeMeters[t.startIndex] + r.cumulativeMeters[t.endIndex]) / 2
        assertTrue(RouteGeometry.inTunnel(r, mid))
        assertFalse(RouteGeometry.inTunnel(r, r.cumulativeMeters[t.endIndex] + 500))
        assertFalse(RouteGeometry.inTunnel(r, 0.0))
        // The Los Angeles response has one too (TomTom sends `sections.tunnel` unasked).
        assertEquals(listOf(com.innova.drive.core.model.RouteSection(42, 58)), FixtureRoutes.laTraffic.tunnels)
    }
}
