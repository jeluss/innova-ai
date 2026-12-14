package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGeometryTest {
    // TEST-ONLY L-shaped path: north, then east.
    private val pts = listOf(GeoPoint(41.0, 29.0), GeoPoint(41.001, 29.0), GeoPoint(41.001, 29.002))
    private val cum = listOf(0.0, pts[0].distanceTo(pts[1]), pts[0].distanceTo(pts[1]) + pts[1].distanceTo(pts[2]))
    private val route = Route(0, pts, cum, cum.last(), Duration.ofMinutes(1), Duration.ZERO, null, null, emptyList(), emptyList(), emptyList(), emptyList())

    @Test fun pointAtInterpolatesAndClamps() {
        assertTrue(route.path.first().distanceTo(RouteGeometry.pointAt(route, -5.0)) < 0.01)
        assertTrue(route.path.last().distanceTo(RouteGeometry.pointAt(route, 1e9)) < 0.01)
        val mid = RouteGeometry.pointAt(route, cum[1] / 2)
        assertEquals(41.0005, mid.latitude, 1e-6)
    }

    @Test fun bearingFollowsTheSegment() {
        assertEquals(0f, RouteGeometry.bearingAt(route, 10.0), 0.5f)
        assertEquals(90f, RouteGeometry.bearingAt(route, cum[1] + 10), 0.5f)
    }

    @Test fun sliceKeepsCornerAndEnds() {
        val s = RouteGeometry.slice(route, cum[1] - 20, cum[1] + 30)
        assertEquals(3, s.size)
        assertTrue(s[1].distanceTo(pts[1]) < 0.01)
        assertEquals(cum[1] - 20, s[0].distanceTo(pts[0]), 0.5)
    }
}
