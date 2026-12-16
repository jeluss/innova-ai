package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Junction
import com.innova.drive.core.model.RouteInstruction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JunctionsTest {
    private fun ins(m: String, junction: Junction? = null, exit: Int? = null) = RouteInstruction(m, "x", 0.0, GeoPoint(41.0, 29.0), null, exit, junction = junction)

    @Test fun branchesFromTomTomManeuverView() {
        // Real instruction from the Kadıköy fixture: slight left, other roads left / slight right / right.
        val s = Junctions.shape(ins("turnSlightLeft", Junction("slightLeft", listOf("left", "slightRight", "right"))))
        assertEquals(listOf(JunctionBranch(-90f, false), JunctionBranch(45f, false), JunctionBranch(90f, false), JunctionBranch(-45f, true)), s.branches)
        assertFalse(s.roundabout)
    }

    @Test fun branchesFromManeuverCodeWithoutView() {
        assertEquals(listOf(JunctionBranch(90f, true)), Junctions.shape(ins("turnRight")).branches)
        assertTrue(Junctions.shape(ins("makeUTurn")).uTurn)
        // A motorway exit without maneuverView: the motorway still goes on straight.
        assertEquals(listOf(JunctionBranch(0f, false), JunctionBranch(45f, true)), Junctions.shape(ins("exitMotorwayRight")).branches)
    }

    @Test fun roundaboutExitsAreSpreadCounterClockwiseToTheTakenExit() {
        val s = Junctions.shape(ins("roundaboutStraight", exit = 2))
        assertTrue(s.roundabout)
        assertEquals(2, s.exitNumber)
        assertEquals(listOf(90f, 0f), s.exits)
        // Left (third quarter) as the 3rd exit: right, ahead, left.
        assertEquals(listOf(90f, 0f, -90f), Junctions.roundaboutExits(-90f, 3))
        // Back: full circle.
        assertEquals(360f, Junctions.roundaboutSweep(180f), 0.01f)
        assertEquals(90f, Junctions.roundaboutSweep(90f), 0.01f)
    }

    @Test fun diagramShowsCloseToTheJunction_byRoadType() {
        val turn = ins("turnRight")
        assertTrue(Junctions.showDiagram(turn, 280.0, 40f))
        assertFalse(Junctions.showDiagram(turn, 320.0, 40f))
        assertTrue(Junctions.showDiagram(turn, 750.0, 100f))
        assertFalse(Junctions.showDiagram(ins("depart"), 50.0, 40f))
        assertFalse(Junctions.showDiagram(ins("arrive"), 50.0, 40f))
        assertFalse(Junctions.showDiagram(ins("continueStraight"), 50.0, 40f))
        assertEquals(0.5f, Junctions.closeness(150.0, 30f), 0.001f)
        assertEquals(0f, Junctions.closeness(null, 30f), 0.001f)
    }

    @Test fun chainingThresholds() {
        assertTrue(Junctions.chained(ins("turnLeft"), 140.0, 40f))
        assertFalse(Junctions.chained(ins("turnLeft"), 160.0, 40f))
        assertTrue(Junctions.chained(ins("turnLeft"), 390.0, 100f))
        assertFalse(Junctions.chained(ins("exitRoundabout"), 10.0, 40f))
        assertFalse(Junctions.chained(ins("arrive"), 10.0, 40f))
    }

    @Test fun cameraZoomsInNearTheJunctionAndBack() {
        val far = CameraFollower.zoomFor(40f, 2_000.0)
        val near = CameraFollower.zoomFor(40f, 60.0)
        assertTrue(near >= far + 0.8)
        assertTrue(CameraFollower.tiltFor(40f, 30.0) <= 60.0)
        assertTrue(CameraFollower.tiltFor(40f, 30.0) > CameraFollower.tiltFor(40f, 2_000.0))
    }
}
