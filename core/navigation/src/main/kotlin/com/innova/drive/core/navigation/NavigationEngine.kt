package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RouteProgress
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/**
 * A spoken announcement for [instruction] at [band] (0 = at the maneuver, 1 = approaching, 2 = early preparation on fast
 * roads). [then] is the maneuver right after it when [Junctions.chained] ("…, ardından sola dönün").
 */
data class Announcement(
    val instruction: RouteInstruction,
    val band: Int,
    val distanceMeters: Double,
    val then: RouteInstruction? = null,
)

/**
 * Turn-by-turn state for one route. Feed GPS samples to [update]; it snaps to the route (searching forward from the last
 * position, so a parallel road or an earlier part of the route is never picked), decides announcements and whether a
 * reroute is needed. Pure apart from its own state; time is passed in.
 *
 * Distances and times come from [RouteMetrics] (instructions placed on the path, traffic-weighted remaining time).
 * Readouts stay calm: the position along the route never steps back by GPS jitter (< [BACKTRACK_M]), and the arrival
 * time only moves when the new estimate differs by at least [ARRIVAL_HYSTERESIS_MS], so the "HH:mm" never flickers
 * between two minutes; remaining time is arrival − now, so both always agree.
 *
 * Reroute rule: off the route by more than max([OFF_ROUTE_MIN_M], 1.5 × accuracy) for [OFF_ROUTE_SAMPLES] samples in a
 * row (one bad GPS fix never reroutes), and not sooner than [REROUTE_MIN_INTERVAL_MS] after the previous reroute.
 */
class NavigationEngine(val route: Route, private val startedAtMs: Long) {
    private val metrics = RouteMetrics.of(route)
    private var lastIndex = 0
    private var lastAlong = -1.0
    private var arrivalMs: Long? = null
    private var offCount = 0
    private val announced = HashSet<Pair<Double, Int>>()
    private var lastRerouteMs: Long = startedAtMs

    data class Update(val progress: RouteProgress, val announcements: List<Announcement>, val rerouteNeeded: Boolean)

    fun update(position: GeoPoint, accuracyMeters: Float?, speedKmh: Float?, nowMs: Long): Update {
        val snap = snap(route, position, lastIndex)
        // GPS jitter while crawling / standing must not move the car (and the readouts) backwards.
        val backtrack = lastAlong - snap.along
        val held = backtrack > 0 && backtrack < BACKTRACK_M
        val along = if (held) lastAlong else snap.along
        val index = if (held) lastIndex.coerceAtLeast(snap.index) else snap.index
        lastAlong = along
        lastIndex = index
        val raw = build(metrics, index, along, snap.off, nowMs)
        val prev = arrivalMs
        val rawArrival = raw.arrival.toEpochMilli()
        val shownArrival = if (prev != null && abs(rawArrival - prev) < ARRIVAL_HYSTERESIS_MS && !raw.arrived) prev else rawArrival
        arrivalMs = shownArrival
        val p = raw.copy(
            arrival = Instant.ofEpochMilli(shownArrival),
            remaining = Duration.ofMillis((shownArrival - nowMs).coerceAtLeast(0)),
        )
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

    /**
     * Bands (m) at which an instruction is spoken, by speed: city "300 metre sonra" + "Şimdi"; fast roads add an early
     * "1,5 kilometre" preparation and speak "Şimdi" a few seconds before the junction.
     */
    private fun announcementsFor(p: RouteProgress, speedKmh: Float?): List<Announcement> {
        val next = p.next ?: return emptyList()
        val d = p.distanceToNextMeters ?: return emptyList()
        val v = speedKmh ?: 0f
        val fast = v >= FAST_KMH
        val nowBand = if (fast) max(NOW_M, v / 3.6 * NOW_SECONDS) else NOW_M
        val band = when {
            d <= nowBand -> 0
            d <= (if (fast) NEAR_FAST_M else NEAR_M) -> 1
            fast && d <= PREP_M -> 2
            else -> return emptyList()
        }
        val key = next.routeOffsetMeters to band
        // Only the closest due band is spoken; skipped farther bands are marked done too.
        if (!announced.add(key)) return emptyList()
        for (b in band + 1..2) announced.add(next.routeOffsetMeters to b)
        // A maneuver right after this one is said together with it ("…, ardından sola dönün"), close to the junction.
        val then = p.then?.takeIf { band <= 1 }?.takeIf { Junctions.chained(it, metrics.positionOf(it) - metrics.positionOf(next), speedKmh) }
        return listOf(Announcement(next, band, d, then))
    }

    private data class Snap(val index: Int, val along: Double, val off: Double)

    companion object {
        const val OFF_ROUTE_MIN_M = 40.0
        const val OFF_ROUTE_SAMPLES = 3
        const val REROUTE_MIN_INTERVAL_MS = 20_000L
        const val ARRIVAL_M = 30.0
        /** Backward jumps along the route smaller than this are GPS jitter (a real U-turn leaves the route anyway). */
        const val BACKTRACK_M = 40.0
        /** The shown arrival time moves only for changes at least this big. */
        const val ARRIVAL_HYSTERESIS_MS = 20_000L
        const val FAST_KMH = 70f
        const val NOW_M = 60.0
        const val NOW_SECONDS = 4.0
        const val NEAR_M = 350.0
        const val NEAR_FAST_M = 600.0
        const val PREP_M = 1_600.0
        /** How far ahead (in path points) a sample may jump; keeps loops/parallel parts of the route out. */
        private const val SEARCH_WINDOW = 400

        /** One-shot progress for [position] (no smoothing): previews, tests and the first fix. */
        fun progress(route: Route, position: GeoPoint, fromIndex: Int, nowMs: Long): RouteProgress {
            val s = snap(route, position, fromIndex)
            return build(RouteMetrics.of(route), s.index, s.along, s.off, nowMs)
        }

        private fun snap(route: Route, position: GeoPoint, fromIndex: Int): Snap {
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
            return Snap(bestI, route.cumulativeMeters[bestI] + segLen * bestT, bestD)
        }

        private fun build(metrics: RouteMetrics, index: Int, along: Double, off: Double, nowMs: Long): RouteProgress {
            val route = metrics.route
            val pathRemaining = (metrics.pathLength - along).coerceAtLeast(0.0)
            val remainingTime = Duration.ofSeconds(Math.round(metrics.remainingSeconds(along)))
            val n = metrics.nextInstructionIndex(along)
            val next = route.instructions.getOrNull(n)
            return RouteProgress(
                pathIndex = index,
                alongMeters = along,
                offRouteMeters = off,
                remainingMeters = metrics.remainingMeters(along),
                remaining = remainingTime,
                arrival = Instant.ofEpochMilli(nowMs).plus(remainingTime),
                next = next,
                distanceToNextMeters = if (next != null) metrics.instructionAt[n] - along else null,
                then = if (n >= 0) route.instructions.getOrNull(n + 1) else null,
                speedLimitKmh = route.speedLimitAt(index),
                arrived = pathRemaining <= ARRIVAL_M,
            )
        }
    }
}
