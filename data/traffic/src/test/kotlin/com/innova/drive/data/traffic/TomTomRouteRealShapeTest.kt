package com.innova.drive.data.traffic

import com.innova.drive.core.model.RouteTrafficLevel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parser against a real Orbis Routing v3 response (Istanbul, recorded 2026-12-16, trimmed; no key inside).
 * Guards the shapes the documentation-only fixture got wrong: GeoJSON maneuverPoint, roadNames, string traffic codes.
 */
class TomTomRouteRealShapeTest {
    private val route by lazy {
        val text = javaClass.classLoader!!.getResource("fixtures/tomtom_route_v3_real.json")!!.readText()
        TomTomRoutingClient.parse(Json.parseToJsonElement(text)).single()
    }

    @Test
    fun instructionsSurviveGeoJsonManeuverPoints() {
        assertEquals(listOf("depart", "turnSlightLeft", "turnRight", "keepRight"), route.instructions.map { it.maneuver })
        val turn = route.instructions[1]
        assertEquals(224.0, turn.routeOffsetMeters, 0.01)
        assertEquals(40.9893224, turn.point.latitude, 1e-7)
        assertEquals(29.0324959, turn.point.longitude, 1e-7)
        assertEquals("Pazar Yolu Sokak yoluna doğru sola devam edin.", turn.message)
    }

    @Test
    fun streetNameComesFromRoadNames() {
        assertEquals("Pazar Yolu Sokak", route.instructions[1].streetName)
    }

    @Test
    fun stringTrafficCodesMapToLevels() {
        assertEquals(RouteTrafficLevel.SLOW, route.traffic.single().level)
        assertEquals(RouteTrafficLevel.QUEUE, TomTomRoutingClient.trafficLevel(TomTomRoutingClient.iconCode("jam"), TomTomRoutingClient.magnitudeCode("moderate")))
        assertEquals(RouteTrafficLevel.CLOSED, TomTomRoutingClient.trafficLevel(TomTomRoutingClient.iconCode("roadClosed"), null))
    }

    @Test
    fun speedLimitsAndSummaryParsed() {
        assertTrue(route.speedLimits.isNotEmpty())
        assertEquals(50, route.speedLimits.first().kmh)
        assertEquals(13731.0, route.lengthMeters, 0.5)
    }
}
