package com.innova.drive.core.navigation

import com.innova.drive.core.model.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Remaining distance / time / arrival and the next-maneuver distance while driving real TomTom routes (fixtures, see
 * [FixtureRoutes]) at TomTom's own predicted pace: values start at the route's totals, only count down, the arrival
 * clock never flickers, and the next maneuver's distance points at its junction.
 */
class EtaAccuracyTest {
    private data class Sample(val along: Double, val nowMs: Long, val u: NavigationEngine.Update)

    /** Drives [route] in [stepM] steps, the clock following TomTom's traffic-weighted time profile. */
    private fun drive(route: Route, stepM: Double = 20.0, speedKmh: Float = 50f, startMs: Long = 1_000_000L): List<Sample> {
        val m = RouteMetrics.of(route)
        val engine = NavigationEngine(route, startMs)
        val out = ArrayList<Sample>()
        var along = 0.0
        while (along <= m.pathLength) {
            val now = startMs + ((m.totalSeconds - m.remainingSeconds(along)) * 1000).toLong()
            out += Sample(along, now, engine.update(RouteGeometry.pointAt(route, along), 5f, speedKmh, now))
            along += stepM
        }
        val end = startMs + (m.totalSeconds * 1000).toLong()
        out += Sample(m.pathLength, end, engine.update(route.path.last(), 5f, speedKmh, end))
        return out
    }

    private fun checkDrive(route: Route) {
        val s = drive(route)
        val first = s.first().u.progress
        // Starts at TomTom's totals (no jump from the preview's "12,4 km · 25 dk").
        assertEquals(route.lengthMeters, first.remainingMeters, 1.0)
        assertEquals(route.travelTime.seconds.toDouble(), first.remaining.seconds.toDouble(), 1.0)
        // Counts down only.
        s.zipWithNext().forEach { (a, b) ->
            assertTrue("distance went up at ${b.along}", b.u.progress.remainingMeters <= a.u.progress.remainingMeters + 0.01)
            assertTrue("time went up at ${b.along}", b.u.progress.remaining <= a.u.progress.remaining)
        }
        // At TomTom's pace the arrival clock is the same all the way (hysteresis hides GPS / rounding noise).
        val arrivals = s.filter { !it.u.progress.arrived }.map { it.u.progress.arrival }.toSet()
        assertEquals("arrival changed: $arrivals", 1, arrivals.size)
        assertEquals((s.first().nowMs + route.travelTime.toMillis()).toDouble(), arrivals.single().toEpochMilli().toDouble(), 1_000.0)
        // Remaining time = arrival − now, so "x dk" and "HH:mm" always agree.
        s.filter { !it.u.progress.arrived }.forEach { assertEquals(it.u.progress.arrival.toEpochMilli() - it.nowMs, it.u.progress.remaining.toMillis()) }
        assertTrue(s.last().u.progress.arrived)
        assertEquals(0.0, s.last().u.progress.remainingMeters, 1.0)
    }

    @Test fun beyogluCity_countsDownFromTomTomTotals() = checkDrive(FixtureRoutes.beyoglu)
    @Test fun istanbulHighway_countsDownFromTomTomTotals() = checkDrive(FixtureRoutes.highway)
    @Test fun losAngelesTraffic_countsDownFromTomTomTotals() = checkDrive(FixtureRoutes.laTraffic)

    /** The next-maneuver distance ends at the maneuver point (TomTom offsets and our geometry differ on long routes). */
    @Test fun nextManeuverDistanceEndsAtTheJunction_highway() {
        val route = FixtureRoutes.highway
        val m = RouteMetrics.of(route)
        var worstNew = 0.0
        var worstOld = 0.0
        drive(route).forEach { (along, _, u) ->
            val next = u.progress.next ?: return@forEach
            val d = u.progress.distanceToNextMeters!!
            worstNew = maxOf(worstNew, RouteGeometry.pointAt(route, along + d).distanceTo(next.point))
            worstOld = maxOf(worstOld, RouteGeometry.pointAt(route, next.routeOffsetMeters).distanceTo(next.point))
            assertTrue(d >= RouteMetrics.NEXT_AHEAD_M - 0.01)
        }
        assertTrue("maneuver distance off by $worstNew m", worstNew < 15.0)
        // Documented root cause: raw TomTom offsets on our geometry land this far from the junction on 40 km.
        println("highway: raw offset error up to ${"%.0f".format(worstOld)} m, located error ${"%.1f".format(worstNew)} m, scale ${m.scale}")
    }

    @Test fun instructionsArePlacedInOrderOnTheirJunctions() {
        listOf(FixtureRoutes.beyoglu, FixtureRoutes.highway, FixtureRoutes.laTraffic).forEach { route ->
            val m = RouteMetrics.of(route)
            m.instructionAt.toList().zipWithNext().forEach { (a, b) -> assertTrue(b >= a) }
            route.instructions.forEachIndexed { i, ins ->
                assertTrue("${ins.maneuver}@${ins.routeOffsetMeters}", RouteGeometry.pointAt(route, m.instructionAt[i]).distanceTo(ins.point) < 15.0)
            }
        }
    }

    @Test fun trafficDelaysWeightTheRemainingTime_la() {
        val route = FixtureRoutes.laTraffic
        val m = RouteMetrics.of(route)
        assertEquals(353.0, m.remainingDelaySeconds(0.0), 0.5)
        assertEquals(route.travelTime.seconds.toDouble(), m.remainingSeconds(0.0), 0.5)
        val afterJams = route.cumulativeMeters[186] + 1
        assertEquals(0.0, m.remainingDelaySeconds(afterJams), 0.01)
        // After the jams only free-flow time is left: less than the plain distance share of the whole time.
        val share = route.travelTime.seconds * (m.pathLength - afterJams) / m.pathLength
        val free = (route.travelTime.seconds - 353) * (m.pathLength - afterJams) / m.pathLength
        assertEquals(free, m.remainingSeconds(afterJams), 1.0)
        assertTrue(m.remainingSeconds(afterJams) < share - 200)
    }

    @Test fun gpsJitterBackwardsNeverRaisesTheReadouts() {
        val route = FixtureRoutes.beyoglu
        val e = NavigationEngine(route, 0)
        val a = e.update(RouteGeometry.pointAt(route, 1_000.0), 5f, 5f, 1_000).progress
        val b = e.update(RouteGeometry.pointAt(route, 985.0), 5f, 5f, 2_000).progress
        assertEquals(a.alongMeters, b.alongMeters, 0.01)
        assertEquals(a.remainingMeters, b.remainingMeters, 0.01)
        assertEquals(a.arrival, b.arrival)
    }

    @Test fun realDelayMovesTheArrivalOnce_notEverySecond() {
        val route = FixtureRoutes.beyoglu
        val e = NavigationEngine(route, 0)
        val p = RouteGeometry.pointAt(route, 1_500.0)
        // Standing in a queue for 3 minutes: arrival moves in ≥ 20 s steps, not with every fix.
        val arrivals = (0..180).map { s -> e.update(p, 5f, 0f, 1_000L + s * 1_000L).progress.arrival }
        val changes = arrivals.zipWithNext().count { (a, b) -> a != b }
        assertTrue("changes=$changes", changes in 5..9)
        assertTrue(arrivals.last().toEpochMilli() - arrivals.first().toEpochMilli() >= 160_000)
    }

    @Test fun freshEngineAfterRerouteStartsAtTheNewRouteTotals() {
        val route = FixtureRoutes.laTraffic
        val e = NavigationEngine(route, 5_000)
        val u = e.update(route.path.first(), 5f, 30f, 5_000)
        assertEquals(route.lengthMeters, u.progress.remainingMeters, 1.0)
        assertEquals((5_000 + route.travelTime.toMillis()).toDouble(), u.progress.arrival.toEpochMilli().toDouble(), 1_000.0)
    }
}
