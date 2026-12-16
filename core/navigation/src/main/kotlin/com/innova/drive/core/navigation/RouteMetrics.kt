package com.innova.drive.core.navigation

import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/**
 * Measures of one [Route] in its own geometry ("path metres" = [Route.cumulativeMeters]), computed once per route.
 *
 * Why: TomTom's `routeOffsetInMeters` and `lengthInMeters` are TomTom's own distances, while the car is snapped onto the
 * decoded path (haversine between points). The two differ by up to ~1 % — 40 m on 4 km, but 1 km on a 100 km route —
 * so "distance to the next turn" taken as `routeOffsetMeters − along` drifted on long routes and the junction arrow was
 * drawn beside the junction. Here every instruction gets its position on the path (its maneuver point projected onto
 * the path near the expected offset), and remaining distance / time are read on the path and scaled back to TomTom's
 * totals, so guidance starts exactly at the preview's values. Pure, unit tested.
 */
class RouteMetrics private constructor(val route: Route) {
    /** Path length (m). */
    val pathLength: Double = route.cumulativeMeters.lastOrNull() ?: 0.0

    /** TomTom metres per path metre (1 when the two disagree wildly, e.g. a truncated geometry). */
    val scale: Double = if (pathLength > 0 && route.lengthMeters > 0) {
        (route.lengthMeters / pathLength).takeIf { it in 0.9..1.1 } ?: 1.0
    } else {
        1.0
    }

    /** Path position (m) of every instruction of [Route.instructions], non-decreasing. */
    val instructionAt: DoubleArray = locateInstructions()

    /** Seconds from the start to every path point (free-flow time by distance + traffic delays on their sections). */
    private val timeAt: DoubleArray = timeProfile()

    val totalSeconds: Double get() = timeAt.lastOrNull() ?: 0.0

    /** Path position of [instruction] (by identity, then by equality), or its scaled TomTom offset. */
    fun positionOf(instruction: RouteInstruction): Double {
        val list = route.instructions
        var i = list.indexOfFirst { it === instruction }
        if (i < 0) i = list.indexOf(instruction)
        return if (i >= 0) instructionAt[i] else (instruction.routeOffsetMeters / scale).coerceIn(0.0, pathLength)
    }

    /** Index of the first instruction further along than [alongMeters] + [aheadMeters], or -1. */
    fun nextInstructionIndex(alongMeters: Double, aheadMeters: Double = NEXT_AHEAD_M): Int {
        for (i in instructionAt.indices) if (instructionAt[i] > alongMeters + aheadMeters) return i
        return -1
    }

    /** Distance still to drive (TomTom metres) from path position [alongMeters]. */
    fun remainingMeters(alongMeters: Double): Double = ((pathLength - alongMeters) * scale).coerceAtLeast(0.0)

    /** Travel time still needed (s) from path position [alongMeters], following the route's traffic profile. */
    fun remainingSeconds(alongMeters: Double): Double {
        val cum = route.cumulativeMeters
        if (cum.size < 2) return 0.0
        val m = alongMeters.coerceIn(0.0, pathLength)
        var lo = 0
        var hi = cum.lastIndex - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (cum[mid] <= m) lo = mid else hi = mid - 1
        }
        val len = cum[lo + 1] - cum[lo]
        val t = if (len <= 0) 0.0 else (m - cum[lo]) / len
        val at = timeAt[lo] + (timeAt[lo + 1] - timeAt[lo]) * t
        return (totalSeconds - at).coerceAtLeast(0.0)
    }

    /**
     * Traffic delay (s) still ahead from path position [alongMeters]: TomTom's section delays, the part of a section
     * already driven not counted. 0 without traffic data.
     */
    fun remainingDelaySeconds(alongMeters: Double): Double {
        val cum = route.cumulativeMeters
        val n = cum.size
        return route.traffic.sumOf { s ->
            val d = (s.delaySeconds ?: 0).toDouble()
            if (d <= 0 || s.startIndex !in 0 until n || s.endIndex !in s.startIndex until n) return@sumOf 0.0
            val a = cum[s.startIndex]
            val b = cum[s.endIndex]
            when {
                alongMeters <= a -> d
                alongMeters >= b -> 0.0
                else -> d * (b - alongMeters) / (b - a)
            }
        }
    }

    private fun locateInstructions(): DoubleArray {
        val path = route.path
        val cum = route.cumulativeMeters
        val out = DoubleArray(route.instructions.size)
        if (path.size < 2) return out
        var prev = 0.0
        var fromSeg = 0
        route.instructions.forEachIndexed { k, ins ->
            val guess = (ins.routeOffsetMeters / scale).coerceIn(0.0, pathLength)
            val window = max(LOCATE_WINDOW_MIN_M, guess * LOCATE_WINDOW_SHARE)
            val p = ins.point
            val mx = cos(Math.toRadians(p.latitude)) * 111_320.0
            val my = 110_540.0
            var best = Double.MAX_VALUE
            var bestAt = guess
            var bestSeg = fromSeg
            for (i in fromSeg until path.lastIndex) {
                if (cum[i + 1] < guess - window || cum[i + 1] < prev) continue
                if (cum[i] > guess + window) break
                val ax = (path[i].longitude - p.longitude) * mx
                val ay = (path[i].latitude - p.latitude) * my
                val dx = (path[i + 1].longitude - path[i].longitude) * mx
                val dy = (path[i + 1].latitude - path[i].latitude) * my
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val d = hypot(ax + t * dx, ay + t * dy)
                val at = cum[i] + (cum[i + 1] - cum[i]) * t
                // Nearest point; on ties (a U-turn drives the same street back) the one nearer the expected offset.
                if (d < best - 0.5 || (abs(d - best) <= 0.5 && abs(at - guess) < abs(bestAt - guess))) {
                    best = d
                    bestAt = at
                    bestSeg = i
                }
            }
            val at = (if (best <= LOCATE_MAX_OFF_M) bestAt else guess).coerceAtLeast(prev)
            out[k] = at
            prev = at
            if (best <= LOCATE_MAX_OFF_M) fromSeg = bestSeg
        }
        return out
    }

    private fun timeProfile(): DoubleArray {
        val cum = route.cumulativeMeters
        val n = cum.size
        val out = DoubleArray(n)
        if (n < 2 || pathLength <= 0) return out
        val total = route.travelTime.seconds.toDouble().coerceAtLeast(0.0)
        val sections = route.traffic.filter { (it.delaySeconds ?: 0) > 0 && it.startIndex in 0 until n && it.endIndex in it.startIndex until n }
        var delays = sections.sumOf { it.delaySeconds!!.toDouble() }
        // Delays never exceed the whole travel time (bad data): keep at most 90 % of it for them.
        val delayShare = if (delays > total * 0.9 && delays > 0) total * 0.9 / delays else 1.0
        delays *= delayShare
        val free = total - delays
        val seg = DoubleArray(n - 1) { i -> free * (cum[i + 1] - cum[i]) / pathLength }
        sections.forEach { s ->
            val d = s.delaySeconds!! * delayShare
            val a = cum[s.startIndex]
            val b = cum[s.endIndex]
            if (b - a <= 0.0) {
                seg[s.startIndex.coerceAtMost(n - 2)] += d
            } else {
                for (i in s.startIndex until s.endIndex) seg[i] += d * (cum[i + 1] - cum[i]) / (b - a)
            }
        }
        for (i in 1 until n) out[i] = out[i - 1] + seg[i - 1]
        return out
    }

    companion object {
        /** A maneuver is "next" while it is more than this ahead of the car. */
        const val NEXT_AHEAD_M = 5.0
        private const val LOCATE_WINDOW_MIN_M = 150.0
        private const val LOCATE_WINDOW_SHARE = 0.03
        private const val LOCATE_MAX_OFF_M = 30.0

        private const val CACHE = 4
        private val cache = ArrayDeque<RouteMetrics>()

        /** Metrics of [route]; the last few are cached (by identity), so the map and the engine share them. */
        @Synchronized
        fun of(route: Route): RouteMetrics {
            cache.firstOrNull { it.route === route }?.let { return it }
            return RouteMetrics(route).also {
                cache.addFirst(it)
                while (cache.size > CACHE) cache.removeLast()
            }
        }
    }
}
