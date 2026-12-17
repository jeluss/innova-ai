package com.innova.drive.data.speedlimit.camera

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteCameraKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCorridorTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun fixture(name: String) =
        json.decodeFromString(CameraTileResponse.serializer(), javaClass.classLoader!!.getResource("fixtures/$name")!!.readText())

    private val kurucesme by lazy { CameraFeatures.from(listOf(fixture("overpass_cameras_kurucesme_tile.json"))) }

    /** Straight line along the D-100 at Kuruçeşme (İzmit), west → east (Ankara direction), ~2.1 km. */
    private val eastbound = listOf(GeoPoint(40.7617, 29.8500), GeoPoint(40.7617, 29.8625), GeoPoint(40.7617, 29.8750))
    private val westbound = eastbound.reversed()

    @Test fun facingParsesDegreesCardinalsAndRejectsRelative() {
        assertEquals(230f, CameraFeatures.facing(mapOf("direction" to "230"))!!, 0.01f)
        assertEquals(247f, CameraFeatures.facing(mapOf("direction" to "-113"))!!, 0.01f) // real tag in the fixture
        assertEquals(45f, CameraFeatures.facing(mapOf("direction" to "NE"))!!, 0.01f)
        assertEquals(90f, CameraFeatures.facing(mapOf("camera:direction" to "90"))!!, 0.01f)
        assertNull(CameraFeatures.facing(mapOf("direction" to "forward")))
        assertNull(CameraFeatures.facing(mapOf("direction" to "90;270")))
        assertNull(CameraFeatures.facing(emptyMap()))
    }

    @Test fun cameraFacingOncomingTrafficAppliesOnlyToThatDirection() {
        // Faces west (270) → photographs eastbound traffic.
        assertTrue(CameraCorridor.appliesTo(270f, 90.0))
        assertTrue(CameraCorridor.appliesTo(270f, 140.0))
        assertFalse(CameraCorridor.appliesTo(270f, 270.0))
        assertFalse(CameraCorridor.appliesTo(270f, 0.0))
        assertTrue(CameraCorridor.appliesTo(null, 0.0))
        assertTrue(CameraCorridor.appliesTo(170f, 355.0)) // wraps around north
    }

    @Test fun polylineProjectionGivesOffsetAndAlongDistance() {
        val route = RoutePolyline(eastbound)
        val p = route.projections(GeoPoint(40.7619, 29.8600), 60.0).single()
        assertEquals(22.1, p.offsetMeters, 1.0)
        assertEquals(eastbound[0].distanceTo(GeoPoint(40.7617, 29.8600)), p.alongMeters, 2.0)
        assertEquals(90.0, p.bearingDegrees, 0.5)
        assertTrue(route.projections(GeoPoint(40.7630, 29.8625), 60.0).isEmpty()) // ~144 m away
    }

    @Test fun parsesRealRelationsIntoSectionsAndKeepsSectionNodesOutOfFixedCameras() {
        val f = kurucesme
        assertEquals(setOf(14021926L, 14070945L), f.sections.map { it.relationId }.toSet())
        val ankara = f.sections.single { it.relationId == 14021926L }
        assertEquals(70, ankara.maxSpeedKmh)
        assertEquals(listOf(1959070392L), ankara.from.map { it.nodeId })
        assertEquals(listOf(9688853450L), ankara.to.map { it.nodeId })
        // 9688853449/50 are speed_camera nodes but also section ends: not duplicated as FIXED.
        assertFalse(f.points.any { it.id == "osm:node/9688853450" || it.id == "osm:node/9688853449" })
        assertEquals(21, f.points.size)
        assertTrue(f.points.all { it.kind == RouteCameraKind.FIXED })
    }

    @Test fun eastboundGetsFixedCameraAndAnkaraSectionInOrder() {
        val cams = CameraCorridor.along(eastbound, kurucesme, 60.0)
        assertEquals(
            listOf("osm:node/641775258", "osm:relation/14021926:start", "osm:relation/14021926:end"),
            cams.map { it.id },
        )
        val (fixed, start, end) = cams
        assertEquals(RouteCameraKind.FIXED, fixed.kind)
        assertEquals(80, fixed.maxSpeedKmh)
        assertEquals(RouteCameraKind.AVERAGE_START, start.kind)
        assertEquals(RouteCameraKind.AVERAGE_END, end.kind)
        assertEquals(70, start.maxSpeedKmh)
        assertEquals("osm:relation/14021926", end.sectionId)
        assertEquals(1_290.0, end.distanceMeters - start.distanceMeters, 30.0) // 29.8557 → 29.8710 at 40.76°N
        assertTrue(cams.zipWithNext().all { (a, b) -> a.distanceMeters <= b.distanceMeters })
    }

    @Test fun westboundGetsTheOtherCarriagewaysCameras() {
        val cams = CameraCorridor.along(westbound, kurucesme, 60.0)
        assertEquals(
            listOf("osm:relation/14070945:start", "osm:relation/14070945:end", "osm:node/11175207375"),
            cams.map { it.id },
        )
    }

    @Test fun narrowCorridorDropsOffsetCameras() {
        val shifted = eastbound.map { GeoPoint(it.latitude + 0.0006, it.longitude) } // ~66 m north
        assertTrue(CameraCorridor.along(shifted, kurucesme, 30.0).isEmpty())
    }

    @Test fun sectionWithOnlyDevicesUsesRouteOrder() {
        val a = SectionNode(1, GeoPoint(40.0, 30.000), null)
        val b = SectionNode(2, GeoPoint(40.0, 30.010), null)
        val f = CameraFeatures(emptyList(), listOf(AverageSection(9, 82, emptyList(), emptyList(), listOf(b, a))))
        val east = CameraCorridor.along(listOf(GeoPoint(40.0, 29.99), GeoPoint(40.0, 30.02)), f, 60.0)
        assertEquals(listOf(RouteCameraKind.AVERAGE_START, RouteCameraKind.AVERAGE_END), east.map { it.kind })
        assertEquals(a.point, east[0].location)
        val west = CameraCorridor.along(listOf(GeoPoint(40.0, 30.02), GeoPoint(40.0, 29.99)), f, 60.0)
        assertEquals(b.point, west[0].location)
    }

    @Test fun routeStartingInsideSectionStillGetsTheEnd() {
        val f = CameraFeatures(
            emptyList(),
            listOf(AverageSection(9, 70, listOf(SectionNode(1, GeoPoint(40.0, 29.90), null)), listOf(SectionNode(2, GeoPoint(40.0, 30.01), null)), emptyList())),
        )
        val cams = CameraCorridor.along(listOf(GeoPoint(40.0, 30.0), GeoPoint(40.0, 30.05)), f, 60.0)
        assertEquals(RouteCameraKind.AVERAGE_END, cams.single().kind)
    }

    @Test fun nearReturnsEverythingWithinRadiusNearestFirst() {
        val center = GeoPoint(40.7617, 29.8557)
        val cams = CameraCorridor.near(center, 500.0, kurucesme)
        assertEquals("osm:relation/14021926:start", cams.first().id)
        assertTrue(cams.any { it.id == "osm:node/641775258" } && cams.any { it.id == "osm:node/11175207375" })
        assertTrue(cams.all { it.distanceMeters <= 500.0 })
        assertTrue(cams.zipWithNext().all { (a, b) -> a.distanceMeters <= b.distanceMeters })
    }

    @Test fun tilesFollowThePathAndIncludeNeighboursAtEdges() {
        val tiles = CameraTiles.forPath(listOf(GeoPoint(41.05, 28.95), GeoPoint(39.93, 32.85)), 60.0)
        assertEquals(CameraTiles.tileOf(41.05, 28.95), tiles.first())
        assertTrue(CameraTiles.tileOf(39.93, 32.85) in tiles)
        assertTrue(tiles.size in 20..60)
        val edge = CameraTiles.forPath(listOf(GeoPoint(41.19999, 28.9), GeoPoint(41.19999, 28.95)), 60.0)
        assertTrue(CameraTiles.tileOf(41.21, 28.9) in edge) // camera just across the tile edge is still covered
        assertEquals(9, CameraTiles.forCircle(GeoPoint(41.1, 28.9), 25_000.0).size)
    }
}
