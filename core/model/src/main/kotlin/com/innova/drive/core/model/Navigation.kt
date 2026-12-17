package com.innova.drive.core.model

import java.time.Duration
import java.time.Instant

/** One guidance step of a TomTom route (Routing API v3 `instructions`). Text comes from TomTom in Turkish. */
data class RouteInstruction(
    /** TomTom maneuver code, e.g. "turnRight", "roundaboutRight", "arrive". */
    val maneuver: String,
    /** Ready-to-speak/show text from TomTom (Accept-Language tr-TR); null when TomTom sent none. */
    val message: String?,
    /** Distance from route start to the maneuver point. */
    val routeOffsetMeters: Double,
    val point: GeoPoint,
    val streetName: String?,
    val roundaboutExit: Int?,
    /** Motorway signpost (exit number, exit name, direction), when TomTom has one for the maneuver. */
    val signpost: Signpost? = null,
    /** Road number of the next road ("D100", "O-4"), from TomTom's road shields. */
    val roadNumber: String? = null,
    /** Intersection shape: angles of the outgoing road to take and of the others ("right", "straight", …). */
    val junction: Junction? = null,
)

data class Signpost(val exitNumber: String?, val exitName: String?, val toward: String?)

/** TomTom `maneuverView`: quantized angles (straight, slightRight, right, sharpRight, back, sharpLeft, left, slightLeft). */
data class Junction(val onRoute: String, val offRoute: List<String>)

/** Part of the route path [startIndex]..[endIndex] (indices into [Route.path]). */
data class RouteSection(val startIndex: Int, val endIndex: Int)

/** Speed limit along a route part, from Routing API v3 `sections.speedLimit[].speedRestrictions` (`maximum`). */
data class RouteSpeedLimit(val startIndex: Int, val endIndex: Int, val kmh: Int)

enum class RouteTrafficLevel { FREE, SLOW, QUEUE, STANDSTILL, CLOSED, UNKNOWN }

/** Traffic along a route part (`sections.traffic`), with TomTom's delay when given. */
data class RouteTrafficSection(val startIndex: Int, val endIndex: Int, val level: RouteTrafficLevel, val delaySeconds: Int?)

data class Route(
    /** Stable within one calculation (index in the response). */
    val id: Int,
    val path: List<GeoPoint>,
    /** Cumulative distance (m) from the start for every [path] point. */
    val cumulativeMeters: List<Double>,
    val lengthMeters: Double,
    val travelTime: Duration,
    val trafficDelay: Duration,
    val departure: Instant?,
    val arrival: Instant?,
    val instructions: List<RouteInstruction>,
    val speedLimits: List<RouteSpeedLimit>,
    val traffic: List<RouteTrafficSection>,
    val tolls: List<RouteSection>,
    /** Extra time vs. the main route (alternatives only). */
    val deviationSeconds: Int? = null,
    /** Tunnels on the route (Routing API v3 `sections.tunnel`); empty when TomTom sent none. */
    val tunnels: List<RouteSection> = emptyList(),
) {
    /** Speed limit at [pathIndex], null when TomTom has none for that part. */
    fun speedLimitAt(pathIndex: Int): Int? = speedLimits.firstOrNull { pathIndex in it.startIndex..it.endIndex }?.kmh
}

data class RouteRequest(
    val origin: GeoPoint,
    val destination: GeoPoint,
    /** Current heading (0–360), helps TomTom start on the right carriageway. */
    val headingDegrees: Float? = null,
    val alternatives: Int = 2,
    /** Stops on the way, in order (TomTom waypoints; each adds a leg). */
    val waypoints: List<GeoPoint> = emptyList(),
    val avoids: Set<RouteAvoid> = emptySet(),
    val routeType: NavRouteType = NavRouteType.FAST,
)

/** Where the route search came from, so rerouting can keep the same destination. */
data class Destination(val name: String, val location: GeoPoint, val address: String? = null)

data class RoutePlan(val request: RouteRequest, val routes: List<Route>, val calculatedAt: Instant)

/** TomTom request budget left this month for a product (local count, see QuotaGuard). */
data class QuotaStatus(val product: String, val usedThisMonth: Int, val limitThisMonth: Int) {
    val exhausted: Boolean get() = usedThisMonth >= limitThisMonth
}

/**
 * Turn-by-turn routes from TomTom Orbis Routing API v3 with the user's own key (Ayarlar › API anahtarları › TomTom).
 * No key → [AppError.MissingApiKey]; invalid key → [AppError.InvalidApiKey]; local monthly budget used up →
 * [AppError.RateLimited]. Never returns a made-up route. Identical in-flight requests are shared.
 */
interface NavigationRepository {
    suspend fun calculate(request: RouteRequest): DataResult<RoutePlan>

    /** Local request counters for the TomTom products INNOVA uses (diagnostics / settings). */
    suspend fun quota(): List<QuotaStatus>
}

/** Where the car is on the route, from one GPS sample (computed by the navigation engine). */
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

/** A running guidance session, shared by the phone and the car screen. */
data class NavSession(
    val destination: Destination,
    val route: Route,
    val progress: RouteProgress? = null,
    val rerouting: Boolean = false,
    val muted: Boolean = false,
    val arrived: Boolean = false,
    /** Last known car position / heading while guiding. */
    val position: GeoPoint? = null,
    val headingDegrees: Float? = null,
    /** GPS speed of the last fix (km/h), for camera zoom and the speed readout. */
    val speedKmh: Float? = null,
    /** Stops still ahead (waypoints), in order; a stop is dropped once the car has reached it. */
    val stops: List<Destination> = emptyList(),
    /** Next mapped speed / red-light camera within ~1 km ahead on the route; null when none. */
    val camera: CameraAhead? = null,
    /** Average-speed section the car is in; null outside one. */
    val averageSpeed: AverageSpeedZone? = null,
    /**
     * GPS is lost or too inaccurate (tunnel): [position] and [progress] are carried along the route from the last
     * reliable fix and speed. Display only — never used for safety decisions.
     */
    val deadReckoning: Boolean = false,
    /** The car is in a tunnel of the route ([Route.tunnels]). */
    val inTunnel: Boolean = false,
    /** No internet connection right now. Guidance, voice and arrival time go on from the loaded route. */
    val offline: Boolean = false,
    /**
     * A new route is needed (off the route, or stops changed) but could not be fetched yet; guidance stays on [route]
     * while the session retries (backoff, and at once when the connection returns).
     */
    val reroutePending: Boolean = false,
)

/** A camera of [SpeedCameraRepository.camerasAlong] ahead of the car, [distanceMeters] along the route. */
data class CameraAhead(val camera: RouteCamera, val distanceMeters: Double)

/**
 * Inside an average-speed section ("ortalama hız koridoru"). [averageKmh] = distance driven in the section / time
 * since its start; null until measurable (section entered before this route began, or too short yet).
 */
data class AverageSpeedZone(
    val sectionId: String,
    val limitKmh: Int?,
    val averageKmh: Float?,
    /** Metres to the section end; null when its end is not on the route. */
    val remainingMeters: Double?,
)

/**
 * The one turn-by-turn session of the app (phone and car show the same one). Starting needs a calculated [Route];
 * GPS high-accuracy updates run only while a session is active; rerouting follows the engine's rules.
 */
interface NavigationSession {
    /** Null when not navigating. */
    val session: kotlinx.coroutines.flow.StateFlow<NavSession?>
    /** Recently navigated destinations, newest first (stored on the phone). */
    val recents: kotlinx.coroutines.flow.Flow<List<Destination>>
    fun start(destination: Destination, route: Route)
    fun stop()
    fun setMuted(muted: Boolean)

    /** Starts guidance on a route that already includes [stops] as waypoints. */
    fun start(destination: Destination, route: Route, stops: List<Destination>) = start(destination, route)

    /** Adds a stop before the destination and recalculates from the car's position. */
    fun addStop(stop: Destination) = Unit

    fun removeStop(index: Int) = Unit
}

/** A place the user saved for navigation (besides Ev/İş), stored on the phone. */
data class SavedPlace(val id: Long, val name: String, val location: GeoPoint, val address: String? = null)

/** User's saved navigation places (phone Ayarlar › Navigasyon › Kayıtlı yerler). */
interface SavedPlacesRepository {
    val places: kotlinx.coroutines.flow.Flow<List<SavedPlace>>
    suspend fun add(name: String, location: GeoPoint, address: String? = null): SavedPlace
    suspend fun rename(id: Long, name: String)
    suspend fun remove(id: Long)
}

/** One address / place from the address search. */
data class SearchResult(
    val id: String,
    val name: String,
    val address: String?,
    val location: GeoPoint,
    val distanceMeters: Double?,
    val isPoi: Boolean,
)

/**
 * Address and place search (TomTom Search, user's key). Missing key → [AppError.MissingApiKey]; local monthly budget
 * used up → [AppError.RateLimited]. Blank or 1-character queries return an empty list without a request.
 */
interface PlaceSearchRepository {
    suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>>
}
