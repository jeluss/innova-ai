package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guidance over a real TomTom route (fixture `route_beyoglu_real.csv`: 296 path points, 26 instructions incl. a U-turn
 * and a roundabout in Beyoğlu's one-way streets): driving the path advances the next maneuver in order, never skips one,
 * announces each turn, does not reroute on the route and arrives at the end.
 */
class RealRouteGuidanceTest {
    private val route: Route by lazy {
        val lines = javaClass.classLoader!!.getResource("fixtures/route_beyoglu_real.csv")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val path = lines.filter { it.startsWith("p,") }.map { l -> l.split(',').let { GeoPoint(it[1].toDouble(), it[2].toDouble()) } }
        val cum = DoubleArray(path.size)
        for (k in 1 until path.size) cum[k] = cum[k - 1] + path[k - 1].distanceTo(path[k])
        val instructions = lines.filter { it.startsWith("i,") }.map { l ->
            val f = l.split(',')
            RouteInstruction(f[1], null, f[2].toDouble(), GeoPoint(f[3].toDouble(), f[4].toDouble()), null, null)
        }
        Route(0, path, cum.toList(), cum.last(), Duration.ofSeconds(965), Duration.ZERO, null, null, instructions, emptyList(), emptyList(), emptyList())
    }

    @Test fun fixtureIsTheRealRoute() {
        assertEquals(296, route.path.size)
        assertEquals(26, route.instructions.size)
        // Our geometry and TomTom's offsets agree within 1 % over 4 km.
        assertEquals(4095.0, route.lengthMeters, 41.0)
    }

    @Test fun drivingThePathAdvancesEveryInstructionInOrderAndArrives() {
        val engine = NavigationEngine(route, 0)
        val seen = mutableListOf<Double>()
        val spoken = mutableSetOf<Double>()
        var t = 0L
        var last: NavigationEngine.Update? = null
        // Sample every path point plus the midpoint of each segment (≈ 1 Hz in the city).
        val samples = route.path.zipWithNext { a, b -> listOf(a, GeoPoint((a.latitude + b.latitude) / 2, (a.longitude + b.longitude) / 2)) }.flatten() + route.path.last()
        for (p in samples) {
            t += 1_000
            val u = engine.update(p, 5f, 25f, t)
            assertFalse("reroute while on the route at $p", u.rerouteNeeded)
            u.progress.next?.routeOffsetMeters?.let { if (seen.lastOrNull() != it) seen += it }
            u.announcements.forEach { spoken += it.instruction.routeOffsetMeters }
            last = u
        }
        val expected = route.instructions.map { it.routeOffsetMeters }.filter { it > 5 }
        // Next maneuver walks through the instructions in order; ones closer than the snap tolerance may merge.
        assertEquals(seen.sorted(), seen)
        assertTrue("missed maneuvers: ${expected - seen.toSet()}", seen.size >= expected.size - 2)
        assertTrue("turns never announced: ${expected - spoken}", spoken.size >= expected.size - 2)
        assertTrue(last!!.progress.arrived)
        assertEquals(0.0, last.progress.remainingMeters, 31.0)
    }

    @Test fun parallelStreetTriggersRerouteAfterThreeSamples() {
        val engine = NavigationEngine(route, 0)
        var t = 0L
        route.path.take(30).forEach { t += 1_000; engine.update(it, 5f, 30f, t) }
        // ~150 m north of the route (a parallel street), three fixes, at least 20 s after start.
        val off = route.path[30].let { GeoPoint(it.latitude + 0.00135, it.longitude) }
        t = 40_000
        val results = (1..3).map { t += 1_000; engine.update(off, 5f, 30f, t).rerouteNeeded }
        assertEquals(listOf(false, false, true), results)
    }
}
