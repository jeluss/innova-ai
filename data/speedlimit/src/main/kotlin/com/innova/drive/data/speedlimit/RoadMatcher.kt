package com.innova.drive.data.speedlimit

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MatchedRoad
import com.innova.drive.core.model.SpeedCamera
import com.innova.drive.core.model.SpeedCameraKind
import com.innova.drive.core.model.SpeedLimit
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitStatus
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.serialization.Serializable

@Serializable
data class LatLon(val lat: Double, val lon: Double)

/** Element of an Overpass `out tags geom` / `out tags center` response. */
@Serializable
data class RoadElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: LatLon? = null,
    val geometry: List<LatLon?>? = null,
    val tags: Map<String, String> = emptyMap(),
)

@Serializable
data class RoadTileResponse(val elements: List<RoadElement> = emptyList(), val remark: String? = null)

/** Parsed tile: drivable ways with geometry + mapped enforcement points. */
class RoadTile(val ways: List<Way>, val cameras: List<Camera>) {
    class Way(val id: Long, val tags: Map<String, String>, val points: List<LatLon>, val oneway: Int)
    class Camera(val id: String, val kind: SpeedCameraKind, val point: GeoPoint, val tags: Map<String, String>)

    companion object {
        fun from(response: RoadTileResponse): RoadTile {
            val ways = mutableListOf<Way>()
            val cameras = mutableListOf<Camera>()
            for (e in response.elements) {
                when (e.type) {
                    "way" -> {
                        val pts = e.geometry.orEmpty().filterNotNull()
                        if (pts.size >= 2 && e.tags["highway"] in RoadMatcher.DRIVABLE) ways += Way(e.id, e.tags, pts, oneway(e.tags))
                    }
                    "node", "relation" -> {
                        val kind = when {
                            e.type == "node" && e.tags["highway"] == "speed_camera" -> SpeedCameraKind.SPEED_CAMERA
                            e.tags["type"] == "enforcement" && e.tags["enforcement"] == "maxspeed" -> SpeedCameraKind.ENFORCEMENT_MAXSPEED
                            e.tags["type"] == "enforcement" && e.tags["enforcement"] == "average_speed" -> SpeedCameraKind.ENFORCEMENT_AVERAGE_SPEED
                            else -> null
                        } ?: continue
                        val la = e.lat ?: e.center?.lat ?: continue
                        val lo = e.lon ?: e.center?.lon ?: continue
                        val p = runCatching { GeoPoint(la, lo) }.getOrNull() ?: continue
                        cameras += Camera("osm:${e.type}/${e.id}", kind, p, e.tags)
                    }
                }
            }
            return RoadTile(ways, cameras)
        }

        /** +1 = one way along node order, -1 = against, 0 = both directions. */
        fun oneway(tags: Map<String, String>): Int = when (tags["oneway"]?.trim()?.lowercase()) {
            "yes", "true", "1" -> 1
            "-1", "reverse" -> -1
            "no", "false", "0" -> 0
            else -> if (tags["highway"] == "motorway" || tags["junction"] == "roundabout") 1 else 0
        }
    }
}

/** Result of matching one position to a tile. */
data class MatchResult(val status: SpeedLimitStatus, val road: MatchedRoad?, val limit: SpeedLimit?, val cameras: List<SpeedCamera>)

/**
 * Snaps a position (+ heading) to the nearest drivable OSM way. Conservative: a way is a candidate only within
 * [maxDistanceMeters] and, when the heading is usable, only if the travel direction fits the way (±[MAX_HEADING_DIFF]°)
 * and its one-way rule. Two equally good candidates with different limits → AMBIGUOUS (no value shown).
 */
object RoadMatcher {
    val DRIVABLE = setOf(
        "motorway", "trunk", "primary", "secondary", "tertiary", "unclassified", "residential", "living_street",
        "service", "road", "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link",
    )
    const val MAX_HEADING_DIFF = 50.0
    const val MIN_SPEED_FOR_HEADING_KMH = 8f
    const val CAMERA_RADIUS_M = 1_500.0
    private const val HEADING_WEIGHT_M_PER_DEG = 0.4
    private const val AMBIGUITY_MARGIN_M = 4.0

    fun maxDistanceMeters(accuracy: Float?): Double = ((accuracy ?: 10f) * 1.5).coerceIn(20.0, 40.0)

    private class Candidate(val way: RoadTile.Way, val distance: Double, val score: Double, val direction: TravelDirection, val headingUsed: Boolean) {
        val limit: SpeedLimit? = MaxSpeedParser.resolve(way.tags, direction)
    }

    fun match(tile: RoadTile, q: SpeedLimitQuery): MatchResult {
        val heading = q.bearingDegrees?.toDouble()?.takeIf { q.speedKmh == null || q.speedKmh!! >= MIN_SPEED_FOR_HEADING_KMH }
        val maxDist = maxDistanceMeters(q.accuracyMeters)
        val lat0 = q.point.latitude
        val lon0 = q.point.longitude
        val mx = cos(Math.toRadians(lat0)) * 111_320.0
        val my = 110_540.0
        fun x(p: LatLon) = (p.lon - lon0) * mx
        fun y(p: LatLon) = (p.lat - lat0) * my

        val candidates = tile.ways.mapNotNull { way ->
            var best: Candidate? = null
            for (i in 0 until way.points.size - 1) {
                val ax = x(way.points[i]); val ay = y(way.points[i])
                val bx = x(way.points[i + 1]); val by = y(way.points[i + 1])
                val dx = bx - ax; val dy = by - ay
                val len2 = dx * dx + dy * dy
                if (len2 == 0.0) continue
                val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val dist = hypot(ax + t * dx, ay + t * dy)
                if (dist > maxDist) continue
                val segBearing = (Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0
                val cand = if (heading == null) {
                    Candidate(way, dist, dist, TravelDirection.UNKNOWN, headingUsed = false)
                } else {
                    val options = buildList {
                        if (way.oneway >= 0) add(TravelDirection.FORWARD to angleDiff(heading, segBearing))
                        if (way.oneway <= 0) add(TravelDirection.BACKWARD to angleDiff(heading, segBearing + 180.0))
                    }
                    val (dir, diff) = options.minBy { it.second }
                    if (diff > MAX_HEADING_DIFF) continue
                    Candidate(way, dist, dist + diff * HEADING_WEIGHT_M_PER_DEG, dir, headingUsed = true)
                }
                if (best == null || cand.score < best.score) best = cand
            }
            best
        }.sortedBy { it.score }

        val cameras = cameras(tile, q.point, heading)
        val best = candidates.firstOrNull() ?: return MatchResult(SpeedLimitStatus.NO_ROAD_NEARBY, null, null, cameras)
        val rival = candidates.drop(1).firstOrNull { it.way.id != best.way.id && it.score - best.score <= AMBIGUITY_MARGIN_M }
        if (rival != null && rival.limit?.kmh != best.limit?.kmh) {
            return MatchResult(SpeedLimitStatus.AMBIGUOUS, null, null, cameras)
        }
        val road = MatchedRoad(
            osmWayId = best.way.id,
            name = best.way.tags["name"],
            ref = best.way.tags["ref"],
            highwayClass = best.way.tags["highway"].orEmpty(),
            distanceMeters = best.distance,
            headingUsed = best.headingUsed,
        )
        val limit = best.limit
        return MatchResult(if (limit != null) SpeedLimitStatus.OK else SpeedLimitStatus.NO_LIMIT_DATA, road, limit, cameras)
    }

    private fun cameras(tile: RoadTile, at: GeoPoint, heading: Double?): List<SpeedCamera> =
        tile.cameras.mapNotNull { c ->
            val d = at.distanceTo(c.point)
            if (d > CAMERA_RADIUS_M) return@mapNotNull null
            SpeedCamera(
                id = c.id,
                kind = c.kind,
                location = c.point,
                distanceMeters = d,
                maxSpeedKmh = MaxSpeedParser.parseNumericKmh(c.tags["maxspeed"]),
                direction = c.tags["direction"],
                ahead = heading?.let { h -> angleDiff(h, bearing(at, c.point)) <= 60.0 },
            )
        }.sortedBy { it.distanceMeters }

    fun angleDiff(a: Double, b: Double): Double {
        val d = abs(((a - b) % 360.0 + 360.0) % 360.0)
        return if (d > 180.0) 360.0 - d else d
    }

    fun bearing(from: GeoPoint, to: GeoPoint): Double {
        val la1 = Math.toRadians(from.latitude); val la2 = Math.toRadians(to.latitude)
        val dLon = Math.toRadians(to.longitude - from.longitude)
        val y = Math.sin(dLon) * cos(la2)
        val xx = cos(la1) * Math.sin(la2) - Math.sin(la1) * cos(la2) * cos(dLon)
        return (Math.toDegrees(atan2(y, xx)) + 360.0) % 360.0
    }
}
