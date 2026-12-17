package com.innova.drive.data.traffic

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.Junction
import com.innova.drive.core.model.Signpost
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.RouteSection
import com.innova.drive.core.model.RouteSpeedLimit
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.RouteTrafficSection
import com.innova.drive.core.network.UnexpectedResponseException
import com.innova.drive.core.network.fetchText
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * TomTom Orbis Routing API v3 "Calculate Route" (docs/API_RESEARCH.md §6b):
 * `POST https://api.tomtom.com/maps/orbis/routing/routes/calculate` with headers `TomTom-Api-Key`, `TomTom-Api-Version: 3`,
 * `Attributes: routes`, `Accept-Language: tr-TR`; body with GeoJSON origin/destination, `traffic: live`,
 * `guidance: instructions` + `instructionPhonetics: ipa` (mandatory with guidance), `maxPathAlternativeRoutes`.
 * The key travels only in a header, never in the URL; exceptions never contain it.
 */
class TomTomRoutingClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: TomTomConfig = TomTomConfig(),
) {
    suspend fun calculate(request: RouteRequest, key: String): List<Route> {
        val url = config.baseUrl.newBuilder().addPathSegments("maps/orbis/routing/routes/calculate").build()
        val body = requestBody(request).toString().toRequestBody(JSON)
        val http = Request.Builder()
            .url(url)
            .post(body)
            .header("TomTom-Api-Key", key)
            .header("TomTom-Api-Version", "3")
            .header("Attributes", "routes")
            .header("Accept", "application/json")
            .header("Accept-Language", "tr-TR")
            .build()
        return parse(json.parseToJsonElement(okHttp.fetchText(http)))
    }

    companion object {
        private val JSON = "application/json".toMediaType()

        fun requestBody(r: RouteRequest): JsonObject = buildJsonObject {
            putJsonObject("routePlanningLocations") {
                putJsonObject("origin") {
                    put("type", "Point")
                    putJsonArray("coordinates") { add(JsonPrimitive(r.origin.longitude)); add(JsonPrimitive(r.origin.latitude)) }
                }
                if (r.waypoints.isNotEmpty()) {
                    putJsonObject("waypoints") {
                        put("type", "MultiPoint")
                        putJsonArray("coordinates") {
                            r.waypoints.take(MAX_WAYPOINTS).forEach { w ->
                                add(kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive(w.longitude), JsonPrimitive(w.latitude))))
                            }
                        }
                    }
                }
                putJsonObject("destination") {
                    put("type", "Point")
                    putJsonArray("coordinates") { add(JsonPrimitive(r.destination.longitude)); add(JsonPrimitive(r.destination.latitude)) }
                }
            }
            put("traffic", "live")
            put("travelMode", "car")
            put("routeType", r.routeType.tomtom)
            if (r.avoids.isNotEmpty()) putJsonArray("avoids") { r.avoids.sortedBy { it.ordinal }.forEach { add(JsonPrimitive(it.tomtom)) } }
            put("guidance", "instructions")
            put("instructionPhonetics", "ipa")
            // Alternatives only for a plain A→B route; with stops TomTom plans one route through them.
            put("maxPathAlternativeRoutes", if (r.waypoints.isEmpty()) r.alternatives.coerceIn(0, 5) else 0)
        }

        /** Stops per request (TomTom allows 150; a car trip needs a handful). */
        const val MAX_WAYPOINTS = 10

        private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
        private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
        private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull
        private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull ?: num()?.toInt()

        private fun point(e: JsonElement?): GeoPoint? {
            // GeoJSON [lon, lat] or {latitude, longitude}.
            e.arr()?.let { a ->
                val lon = a.getOrNull(0).num() ?: return null
                val lat = a.getOrNull(1).num() ?: return null
                return runCatching { GeoPoint(lat, lon) }.getOrNull()
            }
            val o = e.obj() ?: return null
            // GeoJSON Point object {"type":"Point","coordinates":[lon, lat]} — the v3 maneuverPoint shape (verified 2026-12-16).
            o["coordinates"].arr()?.let { return point(it) }
            val lat = o["latitude"].num() ?: return null
            val lon = o["longitude"].num() ?: return null
            return runCatching { GeoPoint(lat, lon) }.getOrNull()
        }

        private fun time(s: String?): Instant? = s?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

        /** Parses the v3 response; throws [UnexpectedResponseException] when no usable route is present. */
        fun parse(root: JsonElement): List<Route> {
            val routes = root.obj()?.get("routes").arr() ?: throw UnexpectedResponseException("no routes")
            return routes.mapIndexedNotNull { i, r -> runCatching { route(i, r.obj()!!) }.getOrNull() }
                .ifEmpty { throw UnexpectedResponseException("no usable route") }
        }

        private fun route(index: Int, r: JsonObject): Route {
            val summary = r["summary"].obj() ?: JsonObject(emptyMap())
            // Geometry: concatenated legs[].path (GeoJSON LineString); consecutive duplicates at leg joins dropped.
            val path = mutableListOf<GeoPoint>()
            r["legs"].arr()?.forEach { leg ->
                val coords = leg.obj()?.get("path").obj()?.get("coordinates").arr() ?: return@forEach
                coords.forEach { c -> point(c)?.let { p -> if (path.lastOrNull() != p) path += p } }
            }
            if (path.size < 2) throw UnexpectedResponseException("route without geometry")
            val cumulative = DoubleArray(path.size)
            for (k in 1 until path.size) cumulative[k] = cumulative[k - 1] + path[k - 1].distanceTo(path[k])

            val instructions = r["instructions"].arr().orEmpty().mapNotNull { e ->
                val o = e.obj() ?: return@mapNotNull null
                val p = point(o["maneuverPoint"]) ?: return@mapNotNull null
                RouteInstruction(
                    maneuver = o["maneuver"].str() ?: "unknown",
                    message = (o["instructionMessage"].str() ?: o["message"].str())?.trim()?.ifEmpty { null },
                    routeOffsetMeters = o["routeOffsetInMeters"].num() ?: return@mapNotNull null,
                    point = p,
                    streetName = o["nextRoadInformation"].obj()?.let { n ->
                        (n["roadNames"] as? JsonArray)?.firstNotNullOfOrNull {
                            it.obj()?.get("identifier").obj()?.get("text").str()?.trim()?.ifEmpty { null }
                        } ?: n["streetName"].obj()?.get("text").str()?.trim()?.ifEmpty { null }
                    },
                    roundaboutExit = o["roundaboutExitNumber"].int(),
                    signpost = o["signpost"].obj()?.let { sp ->
                        fun t(k: String) = sp[k].obj()?.get("text").str()?.trim()?.ifEmpty { null }
                        Signpost(t("exitNumber"), t("exitName"), t("towardName")).takeIf { it.exitNumber != null || it.exitName != null || it.toward != null }
                    },
                    roadNumber = (o["nextRoadInformation"].obj()?.get("roadShields") as? JsonArray)
                        ?.firstNotNullOfOrNull { it.obj()?.get("roadNumber").obj()?.get("text").str()?.trim()?.ifEmpty { null } }
                        ?.replace('_', '-')?.uppercase(java.util.Locale.ROOT),
                    junction = o["maneuverView"].obj()?.let { mv ->
                        val on = mv["onRouteAngle"].str() ?: return@let null
                        Junction(on, (mv["offRouteAngles"] as? JsonArray)?.mapNotNull { it.str() } ?: emptyList())
                    },
                )
            }.sortedBy { it.routeOffsetMeters }

            val sections = r["sections"].obj()
            fun range(o: JsonObject): Pair<Int, Int>? {
                val s = o["startPathIndex"].int() ?: return null
                val e = o["endPathIndex"].int() ?: return null
                return if (s in path.indices && e in s..path.lastIndex) s to e else null
            }
            val limits = sections?.get("speedLimit").arr().orEmpty().mapNotNull { e ->
                val o = e.obj() ?: return@mapNotNull null
                val (s, t) = range(o) ?: return@mapNotNull null
                val kmh = o["speedRestrictions"].arr().orEmpty().mapNotNull { it.obj() }
                    .firstOrNull { it["type"].str() == "maximum" }?.get("inKilometersPerHour").int()
                    ?.takeIf { it in 5..150 } ?: return@mapNotNull null
                RouteSpeedLimit(s, t, kmh)
            }
            val traffic = sections?.get("traffic").arr().orEmpty().mapNotNull { e ->
                val o = e.obj() ?: return@mapNotNull null
                val (s, t) = range(o) ?: return@mapNotNull null
                RouteTrafficSection(
                    s, t,
                    trafficLevel(o["iconCategory"].int() ?: iconCode(o["iconCategory"].str()), o["delayMagnitude"].int() ?: magnitudeCode(o["delayMagnitude"].str())),
                    o["delayDurationInSeconds"].int(),
                )
            }
            val tolls = sections?.get("toll").arr().orEmpty().mapNotNull { e -> e.obj()?.let(::range)?.let { RouteSection(it.first, it.second) } }
            // v3 returns `sections.tunnel` without asking (verified on the real highway fixture, 2026-12-17).
            val tunnels = sections?.get("tunnel").arr().orEmpty().mapNotNull { e -> e.obj()?.let(::range)?.let { RouteSection(it.first, it.second) } }

            return Route(
                id = index,
                path = path,
                cumulativeMeters = cumulative.toList(),
                lengthMeters = summary["lengthInMeters"].num() ?: cumulative.last(),
                travelTime = Duration.ofSeconds((summary["travelDurationInSeconds"].num() ?: 0.0).toLong()),
                trafficDelay = Duration.ofSeconds((summary["trafficDelayDurationInSeconds"].num() ?: 0.0).toLong()),
                departure = time(summary["departureDateTime"].str()),
                arrival = time(summary["arrivalDateTime"].str()),
                instructions = instructions,
                speedLimits = limits,
                traffic = traffic,
                tolls = tolls,
                deviationSeconds = summary["deviationDurationInSeconds"].int(),
                tunnels = tunnels,
            )
        }

        /** v3 sends names ("jam", "roadClosed") instead of the numeric Traffic API codes (verified 2026-12-16). */
        fun iconCode(name: String?): Int? = when (name?.lowercase(java.util.Locale.ROOT)) {
            "roadclosed", "road_closed", "closed" -> 8
            "jam" -> 6
            null -> null
            else -> 0
        }

        /** v3 "minor" / "moderate" / "major" / "undefined" → Traffic API magnitudeOfDelay 1 / 2 / 3 / 0. */
        fun magnitudeCode(name: String?): Int? = when (name?.lowercase(java.util.Locale.ROOT)) {
            "minor" -> 1
            "moderate" -> 2
            "major" -> 3
            "indefinite", "closure" -> 4
            null -> null
            else -> 0
        }

        /** TomTom iconCategory 8 = road closed; delayMagnitude 1 minor … 3 major, 4 = closure (Traffic API magnitudeOfDelay). */
        fun trafficLevel(iconCategory: Int?, magnitude: Int?): RouteTrafficLevel = when {
            iconCategory == 8 || magnitude == 4 -> RouteTrafficLevel.CLOSED
            magnitude == 3 -> RouteTrafficLevel.STANDSTILL
            magnitude == 2 -> RouteTrafficLevel.QUEUE
            magnitude == 1 -> RouteTrafficLevel.SLOW
            iconCategory == 6 -> RouteTrafficLevel.QUEUE
            else -> RouteTrafficLevel.UNKNOWN
        }
    }
}
