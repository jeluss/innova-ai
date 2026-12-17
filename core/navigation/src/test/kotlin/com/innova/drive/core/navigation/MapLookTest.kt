package com.innova.drive.core.navigation

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Map look rules that do not need a GL context (style decisions, camera framing). */
class MapLookTest {
    @Test fun guidanceZoomKeeps3dBuildingsVisibleAtEverySpeed() {
        // TomTom's 3D building layer starts at zoom 15; cities stay ≥ 15.5 so the volume is clearly visible.
        listOf(0f, 20f, 40f, 70f, 90f, 130f).forEach { v -> assertTrue("v=$v", CameraFollower.zoomFor(v, null) >= 15.5) }
        assertTrue(CameraFollower.zoomFor(30f, null) >= 16.5)
    }

    @Test fun guidanceTiltIsThreeDimensional() {
        assertTrue(CameraFollower.TILT in 55.0..60.0)
    }

    @Test fun followPaddingCentresCarInFreeAreaRightOfCard() {
        // Maneuver card covers the left 36 %: the car sits in the middle of the remaining 64 %.
        val p = CameraFollower.followPadding(1000.0, 600.0, MapInsets(0.36f, 0.05f, 0f, 0.2f))
        assertEquals(360.0, p[0], 1e-3)
        assertEquals(0.0, p[2], 1e-6)
        val focusX = p[0] + (1000.0 - p[0] - p[2]) / 2
        assertTrue(focusX > 600.0)
        // Car in the lower part: top padding larger than bottom.
        assertTrue(p[1] > p[3])
    }

    @Test fun followPaddingIsClamped() {
        val p = CameraFollower.followPadding(1000.0, 1000.0, MapInsets(0.9f, 0.9f, 0.9f, 0.9f))
        assertArrayEquals(doubleArrayOf(600.0, 750.0, 600.0, 450.0), p, 1e-3)
    }

    @Test fun guidanceHidesPoiAndJamPillsButKeepsStreetNames() {
        assertTrue(hiddenWhileGuiding("POI", "poi"))
        assertTrue(hiddenWhileGuiding("POI - Micro", "poi"))
        assertTrue(hiddenWhileGuiding("House Number", "address_points"))
        assertTrue(hiddenWhileGuiding("Places - Neighbourhood", "places"))
        assertTrue(hiddenWhileGuiding("TrafficIncidents - Jam delay marker", "Traffic incident points"))
        assertFalse(hiddenWhileGuiding("TrafficIncidents - Closed road marker", "Traffic incident points"))
        assertFalse(hiddenWhileGuiding("TransitLabels - Road", "roads"))
        assertFalse(hiddenWhileGuiding("TransitLabels - Route Shield 1", "roads"))
        assertFalse(hiddenWhileGuiding("Places - City", "places"))
    }

    @Test fun offlineHidesOnlyLiveTrafficLayers() {
        assertTrue(isLiveTrafficLayer("Traffic flow", null))
        assertTrue(isLiveTrafficLayer("TrafficIncidents - Jam delay marker", "Traffic incident points"))
        assertTrue(isLiveTrafficLayer("TrafficIncidents - Closed road", "Traffic incident lines"))
        assertFalse(isLiveTrafficLayer("TransitLabels - Road", "roads"))
        assertFalse(isLiveTrafficLayer("POI - Traffic signals", "poi"))
        assertFalse(isLiveTrafficLayer("Buildings - Fill", "buildings"))
    }

    @Test fun fallbackStyleIsCanvasOnlyAndOffline() {
        val json = fallbackStyleJson(0xFF0A0C10.toInt())
        assertTrue(json.contains("\"background-color\":\"#0A0C10\""))
        assertTrue(json.contains("\"sources\":{}"))
        assertFalse(json.contains("http"))
        val parsed = kotlinx.serialization.json.Json.parseToJsonElement(json)
        assertEquals(8, (parsed as kotlinx.serialization.json.JsonObject)["version"].toString().toInt())
    }

    @Test fun ambientCacheIsSized() {
        assertTrue(InnovaMapSetup.AMBIENT_CACHE_BYTES in 100L * 1024 * 1024..200L * 1024 * 1024)
    }

    @Test fun buildingShadowKeepsItsOwnColour() {
        assertTrue(isBuildingShadow("Buildings - Shadow"))
        assertTrue(isBuildingShadow("Buildings - Underground"))
        assertFalse(isBuildingShadow("Buildings - Fill"))
    }
}
