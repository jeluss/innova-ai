package com.innova.drive.data.speedlimit.camera

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteCamera
import com.innova.drive.core.model.RouteCameraKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Ordered polyline with cumulative distances; projects points onto it. */
class RoutePolyline(val points: List<GeoPoint>) {
    /** Projection of a point onto one segment: perpendicular distance, metres along the polyline, segment bearing. */
    data class Projection(val offsetMeters: Double, val alongMeters: Double, val bearingDegrees: Double)

    private val cumulative = DoubleArray(points.size)
    private val minLat: DoubleArray
    private val maxLat: DoubleArray
    private val minLon: DoubleArray
    private val maxLon: DoubleArray

    init {
        for (i in 1 until points.size) cumulative[i] = cumulative[i - 1] + points[i - 1].distanceTo(points[i])
        val n = max(points.size - 1, 0)
        minLat = DoubleArray(n) { min(points[it].latitude, points[it + 1].latitude) }
        maxLat = DoubleArray(n) { max(points[it].latitude, points[it + 1].latitude) }
        minLon = DoubleArray(n) { min(points[it].longitude, points[it + 1].longitude) }
        maxLon = DoubleArray(n) { max(points[it].longitude, points[it + 1].longitude) }
    }

    val lengthMeters: Double get() = cumulative.lastOrNull() ?: 0.0

    /**
     * Every segment passing within [corridorMeters] of [p] (best per segment), nearest first. Several entries when the
     * path passes the point more than once (loops, both carriageways of a U-turn).
     */
    fun projections(p: GeoPoint, corridorMeters: Double): List<Projection> {
        val padLat = corridorMeters / M_PER_DEG_LAT
        val padLon = corridorMeters / (M_PER_DEG_LAT * cos(Math.toRadians(p.latitude)).coerceAtLeast(0.01))
        val out = mutableListOf<Projection>()
        for (i in 0 until points.size - 1) {
            if (p.latitude < minLat[i] - padLat || p.latitude > maxLat[i] + padLat) continue
            if (p.longitude < minLon[i] - padLon || p.longitude > maxLon[i] + padLon) continue
            val a = points[i]
            val b = points[i + 1]
            val mx = cos(Math.toRadians(a.latitude)) * M_PER_DEG_LON_EQ
            val bx = (b.longitude - a.longitude) * mx
            val by = (b.latitude - a.latitude) * M_PER_DEG_LAT
            val px = (p.longitude - a.longitude) * mx
            val py = (p.latitude - a.latitude) * M_PER_DEG_LAT
            val len2 = bx * bx + by * by
            val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
            val offset = hypot(px - t * bx, py - t * by)
            if (offset > corridorMeters) continue
            val segLen = cumulative[i + 1] - cumulative[i]
            out += Projection(offset, cumulative[i] + t * segLen, (Math.toDegrees(atan2(bx, by)) + 360.0) % 360.0)
        }
        return out.sortedBy { it.offsetMeters }
    }

    companion object {
        const val M_PER_DEG_LAT = 110_540.0
        const val M_PER_DEG_LON_EQ = 111_320.0
    }
}

/**
 * Pure filtering of mapped cameras against a route corridor or a circle.
 *
 * Direction rule (measured, docs/API_RESEARCH.md §11.5): OSM `direction` on a speed camera is the way it *faces*; on
 * one-way roads around İstanbul 107 of 120 cameras face oncoming traffic. A camera with a mapped direction therefore
 * applies to the route when the route bearing is within ±[DIRECTION_TOLERANCE_DEG] of `direction + 180°`. Cameras
 * without a usable direction are kept (they may enforce both ways).
 */
object CameraCorridor {
    const val DIRECTION_TOLERANCE_DEG = 60.0
    private const val SECTION_DEDUPE_METERS = 150.0
    private const val MIN_SECTION_METERS = 50.0

    fun appliesTo(facing: Float?, travelBearing: Double): Boolean =
        facing == null || angleDiff(travelBearing, facing + 180.0) <= DIRECTION_TOLERANCE_DEG

    fun angleDiff(a: Double, b: Double): Double {
        val d = abs(((a - b) % 360.0 + 360.0) % 360.0)
        return if (d > 180.0) 360.0 - d else d
    }

    /** Along-route position of a point that is inside the corridor and enforces the travel direction; null otherwise. */
    private fun along(route: RoutePolyline, p: GeoPoint, facing: Float?, corridor: Double): Double? =
        route.projections(p, corridor).firstOrNull { appliesTo(facing, it.bearingDegrees) }?.alongMeters

    fun along(path: List<GeoPoint>, features: CameraFeatures, corridorMeters: Double): List<RouteCamera> {
        if (path.size < 2) return emptyList()
        val route = RoutePolyline(path)
        val out = mutableListOf<RouteCamera>()
        for (c in features.points) {
            val d = along(route, c.point, c.facing, corridorMeters) ?: continue
            out += RouteCamera(c.id, c.point, c.kind, c.maxSpeedKmh, c.facing, d)
        }
        val sections = features.sections.mapNotNull { sectionAlong(route, it, corridorMeters) }
        val kept = mutableListOf<SectionHit>()
        // Both carriageways' relations can fall in the corridor when nothing tells their direction: keep one per stretch.
        for (s in sections.sortedByDescending { it.roleBased }) {
            if (kept.none { k -> abs(k.startAlong - s.startAlong) < SECTION_DEDUPE_METERS && abs(k.endAlong - s.endAlong) < SECTION_DEDUPE_METERS }) kept += s
        }
        kept.forEach { out += it.cameras }
        return out.sortedBy { it.distanceMeters }
    }

    private class SectionHit(val startAlong: Double, val endAlong: Double, val roleBased: Boolean, val cameras: List<RouteCamera>)

    private class Placed(val node: SectionNode, val along: Double)

    private fun sectionAlong(route: RoutePolyline, s: AverageSection, corridor: Double): SectionHit? {
        // Mapped from/to both in the corridor (any direction) but in the wrong order: the opposite carriageway's section.
        val fromAny = s.from.mapNotNull { route.projections(it.point, corridor).firstOrNull()?.alongMeters }.minOrNull()
        val toAny = s.to.mapNotNull { route.projections(it.point, corridor).firstOrNull()?.alongMeters }.maxOrNull()
        if (fromAny != null && toAny != null && toAny - fromAny < MIN_SECTION_METERS) return null

        fun place(nodes: List<SectionNode>) = nodes.mapNotNull { n -> along(route, n.point, n.facing, corridor)?.let { Placed(n, it) } }
        val from = place(s.from).minByOrNull { it.along }
        val to = place(s.to).maxByOrNull { it.along }
        val devices = place(s.devices).sortedBy { it.along }
        // A from/to node in the corridor whose camera faces the wrong way also marks the other direction.
        if ((fromAny != null && from == null) || (toAny != null && to == null)) return null
        if (from != null && to != null && to.along - from.along < MIN_SECTION_METERS) return null
        val start = from ?: devices.firstOrNull()?.takeIf { s.from.isEmpty() || it.along < (to?.along ?: Double.MAX_VALUE) }
        val end = to ?: devices.lastOrNull()?.takeIf { s.to.isEmpty() || it.along > (from?.along ?: -1.0) }

        fun cam(p: Placed, kind: RouteCameraKind, suffix: String) =
            RouteCamera("${s.id}:$suffix", p.node.point, kind, s.maxSpeedKmh, p.node.facing, p.along, s.id)

        return when {
            start != null && end != null && end.along - start.along >= MIN_SECTION_METERS -> SectionHit(
                start.along, end.along, roleBased = from != null && to != null,
                cameras = listOf(cam(start, RouteCameraKind.AVERAGE_START, "start"), cam(end, RouteCameraKind.AVERAGE_END, "end")),
            )
            // Only one end on the route (route starts/ends inside the section). The role is known only from from/to.
            from != null && to == null && (end == null || end.along - from.along < MIN_SECTION_METERS) ->
                SectionHit(from.along, from.along, false, listOf(cam(from, RouteCameraKind.AVERAGE_START, "start")))
            to != null && from == null && (start == null || to.along - start.along < MIN_SECTION_METERS) ->
                SectionHit(to.along, to.along, false, listOf(cam(to, RouteCameraKind.AVERAGE_END, "end")))
            from == null && to == null && devices.isNotEmpty() -> {
                val d = devices.first()
                SectionHit(d.along, d.along, false, listOf(cam(d, RouteCameraKind.UNKNOWN, "device:${d.node.nodeId}")))
            }
            else -> null
        }
    }

    /** Every mapped camera / section node within [radiusMeters] of [center], nearest first. */
    fun near(center: GeoPoint, radiusMeters: Double, features: CameraFeatures): List<RouteCamera> {
        val out = mutableListOf<RouteCamera>()
        for (c in features.points) {
            val d = center.distanceTo(c.point)
            if (d <= radiusMeters) out += RouteCamera(c.id, c.point, c.kind, c.maxSpeedKmh, c.facing, d)
        }
        for (s in features.sections) {
            val seen = HashSet<Long>()
            fun add(nodes: List<SectionNode>, kind: RouteCameraKind, suffix: (SectionNode) -> String) {
                for (n in nodes) {
                    if (!seen.add(n.nodeId)) continue
                    val d = center.distanceTo(n.point)
                    if (d <= radiusMeters) out += RouteCamera("${s.id}:${suffix(n)}", n.point, kind, s.maxSpeedKmh, n.facing, d, s.id)
                }
            }
            add(s.from, RouteCameraKind.AVERAGE_START) { "start" }
            add(s.to, RouteCameraKind.AVERAGE_END) { "end" }
            add(s.devices, RouteCameraKind.UNKNOWN) { "device:${it.nodeId}" }
        }
        return out.sortedBy { it.distanceMeters }
    }
}

/** 0.2° tile grid (≈ 22 km N–S × 17 km E–W in Türkiye). */
object CameraTiles {
    const val TILE_DEG = 0.2
    private const val SAMPLE_STEP_M = 2_000.0

    data class Tile(val y: Long, val x: Long) {
        val key: String get() = "$y:$x"
        val south: Double get() = y * TILE_DEG
        val west: Double get() = x * TILE_DEG
        val north: Double get() = (y + 1) * TILE_DEG
        val east: Double get() = (x + 1) * TILE_DEG
        val center: GeoPoint get() = GeoPoint(((y + 0.5) * TILE_DEG).coerceIn(-90.0, 90.0), ((x + 0.5) * TILE_DEG).coerceIn(-180.0, 180.0))
    }

    fun tileOf(lat: Double, lon: Double) = Tile(floor(lat / TILE_DEG).toLong(), floor(lon / TILE_DEG).toLong())

    /** Tiles touched by [path] widened by [marginMeters], in the order the path reaches them. */
    fun forPath(path: List<GeoPoint>, marginMeters: Double): List<Tile> {
        val out = LinkedHashSet<Tile>()
        fun cover(p: GeoPoint) {
            val dLat = marginMeters / RoutePolyline.M_PER_DEG_LAT
            val dLon = marginMeters / (RoutePolyline.M_PER_DEG_LON_EQ * cos(Math.toRadians(p.latitude)).coerceAtLeast(0.01))
            for (la in doubleArrayOf(p.latitude - dLat, p.latitude, p.latitude + dLat)) {
                for (lo in doubleArrayOf(p.longitude - dLon, p.longitude, p.longitude + dLon)) out += tileOf(la, lo)
            }
        }
        path.forEachIndexed { i, p ->
            if (i > 0) {
                val prev = path[i - 1]
                val steps = (prev.distanceTo(p) / SAMPLE_STEP_M).toInt()
                for (k in 1..steps) {
                    val f = k.toDouble() / (steps + 1)
                    cover(GeoPoint(prev.latitude + (p.latitude - prev.latitude) * f, prev.longitude + (p.longitude - prev.longitude) * f))
                }
            }
            cover(p)
        }
        return out.toList()
    }

    /** Tiles intersecting the box around a circle, nearest tile first. */
    fun forCircle(center: GeoPoint, radiusMeters: Double): List<Tile> {
        val dLat = radiusMeters / RoutePolyline.M_PER_DEG_LAT
        val dLon = radiusMeters / (RoutePolyline.M_PER_DEG_LON_EQ * cos(Math.toRadians(center.latitude)).coerceAtLeast(0.01))
        val a = tileOf(center.latitude - dLat, center.longitude - dLon)
        val b = tileOf(center.latitude + dLat, center.longitude + dLon)
        val c = tileOf(center.latitude, center.longitude)
        return (a.y..b.y).flatMap { y -> (a.x..b.x).map { x -> Tile(y, x) } }
            .sortedBy { abs(it.y - c.y) + abs(it.x - c.x) }
    }
}
