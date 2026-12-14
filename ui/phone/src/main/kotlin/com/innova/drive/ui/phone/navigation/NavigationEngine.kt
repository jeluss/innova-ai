package com.innova.drive.ui.phone.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import java.time.Duration
import java.time.Instant
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/** Where the car is on the route, from one GPS sample. Pure ([NavigationEngine.progress]). */
data class RouteProgress(
    /** Index of the path segment start the car is on. */
    val pathIndex: Int,
    /** Distance travelled along the route (m). */
    val alongMeters: Double,
    /** Distance from the route line (m). */
    val offRouteMeters: Double,
    val remainingMeters: Double,
    val remaining: Duration,
    val arrival: Instant,
    val next: RouteInstruction?,
    val distanceToNextMeters: Double?,
    /** Instruction after [next], for a "then …" hint. */
    val then: RouteInstruction?,
    val speedLimitKmh: Int?,
    val arrived: Boolean,
)

/** A spoken announcement for [instruction] at [band]. */
data class Announcement(val instruction: RouteInstruction, val band: Int, val distanceMeters: Double)

/**
 * Turn-by-turn state for one route. Feed GPS samples to [update]; it snaps to the route (searching forward from the last
 * position, so a parallel road or an earlier part of the route is never picked), decides announcements and whether a
 * reroute is needed. Pure apart from its own state; time is passed in.
 *
 * Reroute rule: off the route by more than max([OFF_ROUTE_MIN_M], 1.5 × accuracy) for [OFF_ROUTE_SAMPLES] samples in a
 * row (one bad GPS fix never reroutes), and not sooner than [REROUTE_MIN_INTERVAL_MS] after the previous reroute.
 */
class NavigationEngine(val route: Route, private val startedAtMs: Long) {
    private var lastIndex = 0
    private var offCount = 0
    private val announced = HashSet<Pair<Double, Int>>()
    private var lastRerouteMs: Long = startedAtMs

    data class Update(val progress: RouteProgress, val announcements: List<Announcement>, val rerouteNeeded: Boolean)

    fun update(position: GeoPoint, accuracyMeters: Float?, speedKmh: Float?, nowMs: Long): Update {
        val p = progress(route, position, lastIndex, nowMs)
        lastIndex = p.pathIndex
        val threshold = max(OFF_ROUTE_MIN_M, (accuracyMeters ?: 10f) * 1.5)
        offCount = if (p.offRouteMeters > threshold) offCount + 1 else 0
        val reroute = !p.arrived && offCount >= OFF_ROUTE_SAMPLES && nowMs - lastRerouteMs >= REROUTE_MIN_INTERVAL_MS
        if (reroute) {
            lastRerouteMs = nowMs
            offCount = 0
        }
        val announcements = if (offCount > 0) emptyList() else announcementsFor(p, speedKmh)
        return Update(p, announcements, reroute)
    }

    /** Bands (m) at which an instruction is spoken; the first band is used only at higher speeds. */
    private fun announcementsFor(p: RouteProgress, speedKmh: Float?): List<Announcement> {
        val next = p.next ?: return emptyList()
        val d = p.distanceToNextMeters ?: return emptyList()
        val fast = (speedKmh ?: 0f) >= 70f
        val band = when {
            d <= 60 -> 0
            d <= 350 -> 1
            fast && d <= 1_200 -> 2
            else -> return emptyList()
        }
        val key = next.routeOffsetMeters to band
        // Only the closest due band is spoken; skipped farther bands are marked done too.
        if (!announced.add(key)) return emptyList()
        for (b in band + 1..2) announced.add(next.routeOffsetMeters to b)
        return listOf(Announcement(next, band, d))
    }

    companion object {
        const val OFF_ROUTE_MIN_M = 40.0
        const val OFF_ROUTE_SAMPLES = 3
        const val REROUTE_MIN_INTERVAL_MS = 20_000L
        const val ARRIVAL_M = 30.0
        /** How far ahead (in path points) a sample may jump; keeps loops/parallel parts of the route out. */
        private const val SEARCH_WINDOW = 400

        fun progress(route: Route, position: GeoPoint, fromIndex: Int, nowMs: Long): RouteProgress {
            val path = route.path
            val lat0 = position.latitude
            val mx = cos(Math.toRadians(lat0)) * 111_320.0
            val my = 110_540.0
            var bestI = fromIndex.coerceIn(0, path.lastIndex - 1)
            var bestT = 0.0
            var bestD = Double.MAX_VALUE
            val start = (fromIndex - 2).coerceAtLeast(0)
            val end = (fromIndex + SEARCH_WINDOW).coerceAtMost(path.lastIndex - 1)
            for (i in start..end) {
                val ax = (path[i].longitude - position.longitude) * mx
                val ay = (path[i].latitude - lat0) * my
                val bx = (path[i + 1].longitude - position.longitude) * mx
                val by = (path[i + 1].latitude - lat0) * my
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val d = hypot(ax + t * dx, ay + t * dy)
                if (d < bestD - 0.01) {
                    bestD = d
                    bestI = i
                    bestT = t
                }
            }
            val segLen = route.cumulativeMeters[bestI + 1] - route.cumulativeMeters[bestI]
            val along = route.cumulativeMeters[bestI] + segLen * bestT
            val length = route.cumulativeMeters.last()
            val remaining = (length - along).coerceAtLeast(0.0)
            val share = if (length > 0) remaining / length else 0.0
            val remainingTime = Duration.ofSeconds((route.travelTime.seconds * share).toLong())
            val upcoming = route.instructions.filter { it.routeOffsetMeters > along + 5 }
            val next = upcoming.firstOrNull()
            return RouteProgress(
                pathIndex = bestI,
                alongMeters = along,
                offRouteMeters = bestD,
                remainingMeters = remaining,
                remaining = remainingTime,
                arrival = Instant.ofEpochMilli(nowMs).plus(remainingTime),
                next = next,
                distanceToNextMeters = next?.let { it.routeOffsetMeters - along },
                then = upcoming.getOrNull(1),
                speedLimitKmh = route.speedLimitAt(bestI),
                arrived = remaining <= ARRIVAL_M,
            )
        }
    }
}
