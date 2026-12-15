package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.RouteTrafficSection
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteColorsTest {
    // TEST-ONLY straight route, 11 points.
    private val pts = (0..10).map { GeoPoint(41.0 + it * 0.001, 29.0) }
    private val cum = pts.indices.map { i -> if (i == 0) 0.0 else (1..i).sumOf { pts[it - 1].distanceTo(pts[it]) } }
    private fun route(traffic: List<RouteTrafficSection>) =
        Route(0, pts, cum, cum.last(), Duration.ofMinutes(2), Duration.ZERO, null, null, emptyList(), emptyList(), traffic, emptyList())

    @Test fun drivenPartThenTrafficAfterIt() {
        val r = route(listOf(RouteTrafficSection(2, 6, RouteTrafficLevel.QUEUE, 120), RouteTrafficSection(7, 8, RouteTrafficLevel.FREE, null)))
        val b = RouteColors.bands(r, cum[4])
        assertEquals(2, b.size)
        assertEquals(MapPalette.travelled, b[0].color)
        assertEquals(0.4, b[0].to, 1e-6)
        // The queue starts behind the car: only the part ahead is coloured.
        assertEquals(MapPalette.trafficQueue, b[1].color)
        assertEquals(0.4, b[1].from, 1e-6)
        assertEquals(0.6, b[1].to, 1e-6)
    }

    @Test fun freeFlowAndNoProgressDrawPlainRoute() {
        assertTrue(RouteColors.bands(route(listOf(RouteTrafficSection(0, 10, RouteTrafficLevel.FREE, null))), null).isEmpty())
        assertNull(RouteColors.trafficColor(RouteTrafficLevel.UNKNOWN))
    }

    @Test fun maneuverDirectionsCoverTomTomCodes() {
        assertEquals("right", maneuverDirection("turnRight"))
        assertEquals("slightLeft", maneuverDirection("exitMotorwayLeft"))
        assertEquals("sharpRight", maneuverDirection("turnSharpRight"))
        assertEquals("back", maneuverDirection("makeUTurn"))
        assertEquals("straight", maneuverDirection("continueStraight"))
        assertNull(maneuverDirection("arrive"))
        assertNull(maneuverDirection("roundaboutLeft"))
    }

    @Test fun cameraZoomFollowsSpeedAndClosesInBeforeTurns() {
        assertTrue(CameraFollower.zoomFor(20f, null) > CameraFollower.zoomFor(120f, null))
        assertEquals(17.0, CameraFollower.zoomFor(120f, 150.0), 1e-9)
        assertEquals(350f, CameraFollower.lerpAngle(10f, 330f, 0.5f), 1e-3f)
        assertEquals(20f, CameraFollower.lerpAngle(350f, 50f, 0.5f), 1e-3f)
    }

    @Test fun styleUrlsAreTheDocumentedAssetsForm() {
        for (u in listOf(TOMTOM_STYLE_URL, TOMTOM_STYLE_URL_LIGHT)) {
            assertTrue(u, u.startsWith("https://api.tomtom.com/maps/orbis/assets/styles/0.*/style.json?apiVersion=1&"))
            assertTrue(u, !u.contains("key="))
        }
        assertTrue(TOMTOM_STYLE_URL.contains("map=basic_street-dark&"))
        assertTrue(TOMTOM_STYLE_URL_LIGHT.contains("map=basic_street-light&"))
    }
}
