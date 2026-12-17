package com.innova.drive.core.model

/**
 * Kind of speed enforcement on a route, from OpenStreetMap (`highway=speed_camera` nodes and `type=enforcement`
 * relations). Named `RouteCamera*` because [SpeedCamera]/[SpeedCameraKind] already describe the per-position
 * cameras of [SpeedLimitReading].
 */
enum class RouteCameraKind {
    /** Fixed speed camera (`highway=speed_camera`, or a device of an `enforcement=maxspeed` relation). */
    FIXED,

    /** Start of an average-speed section ("ortalama hız" / EDS koridoru): `from` node, else first device on the route. */
    AVERAGE_START,

    /** End of an average-speed section: `to` node, else last device on the route. */
    AVERAGE_END,

    /** Red-light camera (device of an `enforcement=traffic_signals` relation). */
    RED_LIGHT,

    /** A device of an average-speed section whose role (start or end) cannot be told from the data. */
    UNKNOWN,
}

/**
 * One mapped enforcement point. OSM coverage is community data and incomplete; absence of a camera means nothing.
 * Legal note (docs/API_RESEARCH.md §11.4, KTY md. 101): showing/announcing cameras stays an explicit user opt-in.
 */
data class RouteCamera(
    /** Stable id: "osm:node/123" for single cameras, "osm:relation/456:start|end|device:<node>" for sections. */
    val id: String,
    val location: GeoPoint,
    val kind: RouteCameraKind,
    /** Enforced car limit (node `maxspeed`, or the relation's for section/relation devices); null when unmapped. */
    val maxSpeedKmh: Int?,
    /**
     * Raw OSM `direction` / `camera:direction` in degrees (0–360, clockwise from north) = the way the camera *faces*.
     * In Türkiye most cameras face oncoming traffic (enforced travel ≈ direction + 180°). Null when unmapped or not
     * numeric/cardinal ("forward"/"backward").
     */
    val directionDegrees: Float?,
    /**
     * [SpeedCameraRepository.camerasAlong]: metres along the given path from its first point to the camera's
     * projection on it. [SpeedCameraRepository.camerasNear]: straight-line metres from the centre.
     */
    val distanceMeters: Double,
    /** "osm:relation/456" for both ends of one average-speed section (pairs [RouteCameraKind.AVERAGE_START]/END). */
    val sectionId: String? = null,
)

/**
 * Speed cameras from OpenStreetMap (Overpass), cached per ~20 km tile for 7 days (30 days in low-data mode), so a
 * route is downloaded once. Keyless.
 *
 * Results: [DataResult.Success] when every tile of the request is fresh or was downloaded; [DataResult.Error] with
 * `cached` = the cameras of the tiles that are available (possibly partial / older) when some tile could not be
 * loaded; [DataResult.Error] without `cached` when nothing is available.
 */
interface SpeedCameraRepository {
    /**
     * Cameras within [corridorMeters] of [path] (ordered polyline, first point = where the car is / route start),
     * enforcing the travel direction of the path when the camera's direction is mapped (±60°), ordered by
     * [RouteCamera.distanceMeters] along the path. Average-speed sections are returned only in their mapped direction.
     */
    suspend fun camerasAlong(path: List<GeoPoint>, corridorMeters: Double = 60.0): DataResult<List<RouteCamera>>

    /** All mapped cameras within [radiusMeters] (≤ 25 km) of [center], nearest first; no direction filtering. */
    suspend fun camerasNear(center: GeoPoint, radiusMeters: Double): DataResult<List<RouteCamera>>
}
