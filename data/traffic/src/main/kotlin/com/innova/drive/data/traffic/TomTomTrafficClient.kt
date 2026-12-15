package com.innova.drive.data.traffic

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.fetchJson
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class TomTomFlowResponse(val flowSegmentData: FlowSegmentData? = null) {
    @Serializable
    data class FlowSegmentData(
        val frc: String? = null,
        val currentSpeed: Int? = null,
        val freeFlowSpeed: Int? = null,
        val currentTravelTime: Int? = null,
        val freeFlowTravelTime: Int? = null,
        val confidence: Double? = null,
        val roadClosure: Boolean? = null,
    )
}

@Serializable
data class TomTomIncidentsResponse(val incidents: List<Incident> = emptyList()) {
    @Serializable
    data class Incident(val geometry: Geometry? = null, val properties: Properties? = null)

    /** Point: `coordinates` = [lon, lat]; LineString: [[lon, lat], …]. */
    @Serializable
    data class Geometry(val type: String? = null, val coordinates: JsonElement? = null) {
        fun points(): List<GeoPoint> {
            fun pair(e: JsonElement): GeoPoint? {
                val a = e as? JsonArray ?: return null
                val lon = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return null
                val lat = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return null
                return runCatching { GeoPoint(lat, lon) }.getOrNull()
            }
            val c = coordinates as? JsonArray ?: return emptyList()
            return if (c.firstOrNull() is JsonArray) c.mapNotNull(::pair) else listOfNotNull(pair(c))
        }
    }

    @Serializable
    data class Properties(
        val id: String? = null,
        val iconCategory: Int? = null,
        val magnitudeOfDelay: Int? = null,
        val events: List<Event> = emptyList(),
        val startTime: String? = null,
        val endTime: String? = null,
        val from: String? = null,
        val to: String? = null,
        val length: Double? = null,
        val delay: Int? = null,
        /** Orbis v2 names. */
        val lengthInMeters: Double? = null,
        val delayInSeconds: Int? = null,
        val roadNumbers: List<String> = emptyList(),
    )

    @Serializable
    data class Event(val description: String? = null, val code: Int? = null, val iconCategory: Int? = null)
}

data class TomTomConfig(val baseUrl: HttpUrl = "https://api.tomtom.com/".toHttpUrl())

/**
 * TomTom Traffic Flow Segment Data v4 (no Orbis replacement is documented) and Orbis Incident Details v2
 * (docs/API_RESEARCH.md §6). Incidents send the key in the `TomTom-Api-Key` header; flow v4 only accepts the `key`
 * query parameter, so the client used here must have no HTTP disk cache (the URL is never written to disk).
 * Exceptions never contain the URL.
 */
class TomTomTrafficClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val config: TomTomConfig = TomTomConfig(),
) {
    /** Null when TomTom has no road segment near [point] (HTTP 400 "point too far"). */
    suspend fun flow(point: GeoPoint, key: String): TomTomFlowResponse.FlowSegmentData? {
        val url = config.baseUrl.newBuilder()
            .addPathSegments("traffic/services/4/flowSegmentData/absolute/10/json")
            .addQueryParameter("point", String.format(Locale.US, "%.6f,%.6f", point.latitude, point.longitude))
            .addQueryParameter("unit", "KMPH")
            .addQueryParameter("key", key)
            .build()
        return try {
            okHttp.fetchJson(Request.Builder().url(url).build(), json, TomTomFlowResponse.serializer()).flowSegmentData
        } catch (e: HttpStatusException) {
            if (e.code == 400) null else throw e
        }
    }

    suspend fun incidents(box: BoundingBox, key: String): TomTomIncidentsResponse {
        val url = config.baseUrl.newBuilder()
            .addPathSegments("maps/orbis/traffic/incidents/details")
            .addQueryParameter("apiVersion", "2")
            .addQueryParameter("bbox", box.toQuery())
            .addQueryParameter("timeValidity", "present")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("TomTom-Api-Key", key)
            .header("Accept-Language", "tr-TR")
            .header("Attributes", ATTRIBUTES)
            .build()
        return okHttp.fetchJson(request, json, TomTomIncidentsResponse.serializer())
    }

    companion object {
        /** Orbis `Attributes` header (dot notation): only the fields the app maps. */
        const val ATTRIBUTES = "incidents.type,incidents.geometry,incidents.properties.id,incidents.properties.iconCategory," +
            "incidents.properties.magnitudeOfDelay,incidents.properties.events,incidents.properties.startTime," +
            "incidents.properties.endTime,incidents.properties.from,incidents.properties.to," +
            "incidents.properties.lengthInMeters,incidents.properties.delayInSeconds,incidents.properties.roadNumbers"
    }
}

/** WGS84 box. TomTom limits incident boxes to 10 000 km². */
data class BoundingBox(val minLat: Double, val minLon: Double, val maxLat: Double, val maxLon: Double) {
    fun toQuery(): String = String.format(Locale.US, "%.5f,%.5f,%.5f,%.5f", minLon, minLat, maxLon, maxLat)

    /** Approximate area in km². */
    fun areaKm2(): Double {
        val midLat = Math.toRadians((minLat + maxLat) / 2)
        return (maxLat - minLat) * 111.32 * (maxLon - minLon) * 111.32 * Math.cos(midLat)
    }

    companion object {
        /** Square around [center] with half side [halfSideMeters], capped at 49 km (≈ 9 600 km²). */
        fun around(center: GeoPoint, halfSideMeters: Int): BoundingBox {
            val half = halfSideMeters.coerceIn(500, 49_000) / 1000.0
            val dLat = half / 111.32
            val dLon = half / (111.32 * Math.cos(Math.toRadians(center.latitude)).coerceAtLeast(0.01))
            return BoundingBox(
                (center.latitude - dLat).coerceAtLeast(-90.0), (center.longitude - dLon).coerceAtLeast(-180.0),
                (center.latitude + dLat).coerceAtMost(90.0), (center.longitude + dLon).coerceAtMost(180.0),
            )
        }
    }
}
