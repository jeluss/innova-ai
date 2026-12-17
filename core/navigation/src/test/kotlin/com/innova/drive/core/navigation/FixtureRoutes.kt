package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Junction
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.RouteTrafficSection
import com.innova.drive.core.model.Signpost
import java.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Real TomTom Orbis Routing v3 responses (test resources, no key inside) read into [Route] the way `:data:traffic`'s
 * TomTomRoutingClient does (path from legs, haversine cumulative metres, instructions, traffic sections). Test-only.
 */
object FixtureRoutes {
    private fun res(name: String) = requireNotNull(javaClass.classLoader?.getResource("fixtures/$name")) { name }.readText()

    /** Istanbul highway (40.9 km, signposts, roundabouts, motorway sections). */
    val highway: Route by lazy { parse(res("tomtom_route_v3_highway_real.json")) }

    /** Los Angeles (25.4 km) with four traffic sections and 353 s delay. */
    val laTraffic: Route by lazy { parse(res("tomtom_route_v3_la_traffic_real.json")) }

    /** Beyoğlu one-way streets (296 points, 26 instructions); [lengthMeters] = TomTom's 4095 m. */
    val beyoglu: Route by lazy {
        val lines = res("route_beyoglu_real.csv").lines().filter { it.isNotBlank() && !it.startsWith("#") }
        val path = lines.filter { it.startsWith("p,") }.map { l -> l.split(',').let { GeoPoint(it[1].toDouble(), it[2].toDouble()) } }
        val instructions = lines.filter { it.startsWith("i,") }.map { l ->
            val f = l.split(',')
            RouteInstruction(f[1], "x", f[2].toDouble(), GeoPoint(f[3].toDouble(), f[4].toDouble()), null, null)
        }
        Route(0, path, cumulative(path), 4095.0, Duration.ofSeconds(965), Duration.ZERO, null, null, instructions, emptyList(), emptyList(), emptyList())
    }

    fun cumulative(path: List<GeoPoint>): List<Double> {
        val c = DoubleArray(path.size)
        for (k in 1 until path.size) c[k] = c[k - 1] + path[k - 1].distanceTo(path[k])
        return c.toList()
    }

    private fun JsonElement?.obj() = this as? JsonObject
    private fun JsonElement?.arr() = this as? JsonArray
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonElement?.num() = (this as? JsonPrimitive)?.doubleOrNull
    private fun JsonElement?.int() = (this as? JsonPrimitive)?.intOrNull

    fun parse(text: String): Route {
        val r = Json.parseToJsonElement(text).obj()!!["routes"].arr()!![0].obj()!!
        val summary = r["summary"].obj()!!
        val path = ArrayList<GeoPoint>()
        r["legs"].arr()!!.forEach { leg ->
            leg.obj()!!["path"].obj()!!["coordinates"].arr()!!.forEach { c ->
                val a = c.arr()!!
                val p = GeoPoint(a[1].num()!!, a[0].num()!!)
                if (path.lastOrNull() != p) path += p
            }
        }
        fun text(o: JsonObject?, k: String) = o?.get(k).obj()?.get("text").str()?.trim()?.ifEmpty { null }
        val instructions = r["instructions"].arr()!!.map { e ->
            val o = e.obj()!!
            val pt = o["maneuverPoint"].obj()!!["coordinates"].arr()!!
            val sp = o["signpost"].obj()
            val mv = o["maneuverView"].obj()
            RouteInstruction(
                maneuver = o["maneuver"].str()!!,
                message = o["message"].str(),
                routeOffsetMeters = o["routeOffsetInMeters"].num()!!,
                point = GeoPoint(pt[1].num()!!, pt[0].num()!!),
                streetName = o["nextRoadInformation"].obj()?.get("roadNames").arr()?.firstOrNull()?.obj()?.get("identifier").obj()?.get("text").str(),
                roundaboutExit = o["roundaboutExitNumber"].int(),
                signpost = sp?.let { Signpost(text(it, "exitNumber"), text(it, "exitName"), text(it, "towardName")) }
                    ?.takeIf { it.exitNumber != null || it.exitName != null || it.toward != null },
                junction = mv?.let { Junction(it["onRouteAngle"].str()!!, it["offRouteAngles"].arr()?.mapNotNull { a -> a.str() }.orEmpty()) },
            )
        }.sortedBy { it.routeOffsetMeters }
        val traffic = r["sections"].obj()?.get("traffic").arr().orEmpty().map { e ->
            val o = e.obj()!!
            val level = when (o["iconCategory"].str()) {
                "jam" -> when (o["delayMagnitude"].str()) { "major" -> RouteTrafficLevel.STANDSTILL; "moderate" -> RouteTrafficLevel.QUEUE; else -> RouteTrafficLevel.SLOW }
                "roadClosed" -> RouteTrafficLevel.CLOSED
                else -> RouteTrafficLevel.UNKNOWN
            }
            RouteTrafficSection(o["startPathIndex"].int()!!, o["endPathIndex"].int()!!, level, o["delayDurationInSeconds"].int())
        }
        val tunnels = r["sections"].obj()?.get("tunnel").arr().orEmpty().map { e ->
            val o = e.obj()!!
            com.innova.drive.core.model.RouteSection(o["startPathIndex"].int()!!, o["endPathIndex"].int()!!)
        }
        return Route(
            id = 0, path = path, cumulativeMeters = cumulative(path), lengthMeters = summary["lengthInMeters"].num()!!,
            travelTime = Duration.ofSeconds(summary["travelDurationInSeconds"].num()!!.toLong()),
            trafficDelay = Duration.ofSeconds(summary["trafficDelayDurationInSeconds"].num()!!.toLong()),
            departure = null, arrival = null, instructions = instructions, speedLimits = emptyList(), traffic = traffic, tolls = emptyList(), tunnels = tunnels,
        )
    }
}
