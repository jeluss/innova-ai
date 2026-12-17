package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import kotlin.math.atan2
import kotlin.math.cos

/** Pure geometry helpers on a [Route] path (metres along the route ↔ points), unit tested. */
object RouteGeometry {
    /** Index i with cumulative[i] <= m < cumulative[i+1] (clamped). */
    internal fun segmentAt(route: Route, meters: Double): Int {
        val cum = route.cumulativeMeters
        if (cum.size < 2) return 0
        var lo = 0
        var hi = cum.lastIndex - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (cum[mid] <= meters) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** The point [meters] along the route (clamped to its ends). */
    fun pointAt(route: Route, meters: Double): GeoPoint {
        val path = route.path
        if (path.size < 2) return path.first()
        val m = meters.coerceIn(0.0, route.cumulativeMeters.last())
        val i = segmentAt(route, m)
        val a = path[i]
        val b = path[i + 1]
        val len = route.cumulativeMeters[i + 1] - route.cumulativeMeters[i]
        val t = if (len <= 0) 0.0 else ((m - route.cumulativeMeters[i]) / len).coerceIn(0.0, 1.0)
        return GeoPoint(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
    }

    /** True when [meters] lies in one of the route's tunnels ([Route.tunnels]), with [marginMeters] on both ends. */
    fun inTunnel(route: Route, meters: Double, marginMeters: Double = 30.0): Boolean {
        val cum = route.cumulativeMeters
        return route.tunnels.any { t ->
            t.startIndex in cum.indices && t.endIndex in cum.indices && meters >= cum[t.startIndex] - marginMeters && meters <= cum[t.endIndex] + marginMeters
        }
    }

    /** Travel direction (0 = north, clockwise) of the route at [meters]. */
    fun bearingAt(route: Route, meters: Double): Float {
        val path = route.path
        if (path.size < 2) return 0f
        var i = segmentAt(route, meters.coerceIn(0.0, route.cumulativeMeters.last()))
        // Skip zero-length segments.
        while (i < path.lastIndex - 1 && path[i] == path[i + 1]) i++
        return bearing(path[i], path[i + 1])
    }

    fun bearing(a: GeoPoint, b: GeoPoint): Float {
        val dx = (b.longitude - a.longitude) * cos(Math.toRadians((a.latitude + b.latitude) / 2))
        val dy = b.latitude - a.latitude
        val deg = Math.toDegrees(atan2(dx, dy)).toFloat()
        return (deg + 360f) % 360f
    }

    /** The part of the route between [fromMeters] and [toMeters] (inclusive ends interpolated). */
    fun slice(route: Route, fromMeters: Double, toMeters: Double): List<GeoPoint> {
        val len = route.cumulativeMeters.lastOrNull() ?: return emptyList()
        val a = fromMeters.coerceIn(0.0, len)
        val b = toMeters.coerceIn(a, len)
        val out = ArrayList<GeoPoint>()
        out += pointAt(route, a)
        for (i in route.path.indices) {
            val m = route.cumulativeMeters[i]
            if (m > a && m < b) out += route.path[i]
        }
        out += pointAt(route, b)
        return out
    }
}
