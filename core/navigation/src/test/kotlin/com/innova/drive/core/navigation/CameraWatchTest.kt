package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteCamera
import com.innova.drive.core.model.RouteCameraKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TEST-ONLY cameras (not real OSM ids / places): distances are metres along a route. */
class CameraWatchTest {
    private val here = GeoPoint(41.0, 29.0)
    private fun cam(id: String, at: Double, kind: RouteCameraKind = RouteCameraKind.FIXED, limit: Int? = 70, section: String? = null) =
        RouteCamera(id, here, kind, limit, null, at, section)

    @Test fun nextCamera_distanceIsCameraMinusAlong_shownFrom1000m() {
        val w = CameraWatch(listOf(cam("a", 2_000.0), cam("b", 3_500.0)))
        assertNull(w.update(900.0, 50f, 0).ahead)
        val u = w.update(1_250.0, 50f, 1_000)
        assertEquals("a", u.ahead!!.camera.id)
        assertEquals(750.0, u.ahead!!.distanceMeters, 1e-9)
        // Passed: the next one is too far to show yet.
        assertNull(w.update(2_001.0, 50f, 2_000).ahead)
        assertEquals(500.0, w.update(3_000.0, 50f, 3_000).ahead!!.distanceMeters, 1e-9)
    }

    @Test fun announcedOnceAt500m_inTown() {
        val w = CameraWatch(listOf(cam("a", 2_000.0)))
        assertTrue(w.update(1_400.0, 50f, 0).phrases.isEmpty()) // 600 m
        assertEquals(listOf("500 metre sonra hız kamerası, sınır 70"), w.update(1_510.0, 50f, 1_000).phrases)
        assertTrue(w.update(1_600.0, 50f, 2_000).phrases.isEmpty())
        assertTrue(w.update(1_900.0, 50f, 3_000).phrases.isEmpty())
    }

    @Test fun announcedAt800m_atHighwaySpeed() {
        val w = CameraWatch(listOf(cam("a", 5_000.0, limit = 120)))
        assertTrue(w.update(4_150.0, 110f, 0).phrases.isEmpty()) // 850 m
        assertEquals(listOf("800 metre sonra hız kamerası, sınır 120"), w.update(4_210.0, 110f, 1_000).phrases)
    }

    @Test fun highLimitCamera_announcedEarlyEvenWhenSlow() {
        val w = CameraWatch(listOf(cam("a", 5_000.0, limit = 110)))
        assertEquals(1, w.update(4_250.0, 40f, 0).phrases.size)
    }

    @Test fun tooCloseWhenDue_notSpoken_butShown() {
        val w = CameraWatch(listOf(cam("a", 100.0)))
        val u = w.update(0.0, 30f, 0)
        assertTrue(u.phrases.isEmpty())
        assertEquals(100.0, u.ahead!!.distanceMeters, 1e-9)
        assertTrue(w.update(10.0, 30f, 1_000).phrases.isEmpty())
    }

    @Test fun redLightAndUnmappedLimit_phrases() {
        assertEquals("500 metre sonra kırmızı ışık kamerası", SpokenPhrases.camera(RouteCameraKind.RED_LIGHT, 50, 490.0))
        assertEquals("500 metre sonra hız kamerası", SpokenPhrases.camera(RouteCameraKind.FIXED, null, 505.0))
        val w = CameraWatch(listOf(cam("r", 1_000.0, RouteCameraKind.RED_LIGHT, limit = null)))
        assertEquals(listOf("500 metre sonra kırmızı ışık kamerası"), w.update(520.0, 40f, 0).phrases)
    }

    @Test fun averageSection_enterRunningAverageExit() {
        val w = CameraWatch(
            listOf(
                cam("s", 1_000.0, RouteCameraKind.AVERAGE_START, 70, "sec1"),
                cam("e", 6_000.0, RouteCameraKind.AVERAGE_END, 70, "sec1"),
            ),
        )
        // Approaching: the section start is the next camera; no point-camera phrase for it.
        val before = w.update(500.0, 70f, 0)
        assertEquals("s", before.ahead!!.camera.id)
        assertTrue(before.phrases.isEmpty())
        assertNull(before.zone)
        // Entering at t = 10 s.
        val enter = w.update(1_010.0, 70f, 10_000)
        assertEquals(listOf("Ortalama hız koridoru başladı, sınır 70"), enter.phrases)
        assertEquals("sec1", enter.zone!!.sectionId)
        assertEquals(70, enter.zone!!.limitKmh)
        assertNull(enter.zone!!.averageKmh) // too early to measure
        assertNull(enter.ahead) // the end device is not a separate camera
        // 1 000 m in 50 s from the start → 72 km/h; 4 000 m left.
        val mid = w.update(2_000.0, 70f, 60_000)
        assertTrue(mid.phrases.isEmpty())
        assertEquals(72f, mid.zone!!.averageKmh!!, 0.01f)
        assertEquals(4_000.0, mid.zone!!.remainingMeters!!, 1e-9)
        // Leaving.
        val exit = w.update(6_005.0, 70f, 300_000)
        assertEquals(listOf("Koridor bitti"), exit.phrases)
        assertNull(exit.zone)
        assertTrue(w.update(6_100.0, 70f, 301_000).phrases.isEmpty())
    }

    @Test fun routeStartsInsideSection_limitWithoutAverage_thenEnd() {
        val w = CameraWatch(listOf(cam("e", 2_000.0, RouteCameraKind.AVERAGE_END, 90, "sec2")))
        val u = w.update(0.0, 80f, 0)
        assertTrue(u.phrases.isEmpty())
        assertEquals(90, u.zone!!.limitKmh)
        assertNull(w.update(500.0, 80f, 30_000).zone!!.averageKmh)
        assertEquals(listOf("Koridor bitti"), w.update(2_000.0, 80f, 90_000).phrases)
    }

    @Test fun reroute_carriesAnnouncedCamerasAndRunningAverage() {
        val old = CameraWatch(
            listOf(cam("s", 100.0, RouteCameraKind.AVERAGE_START, 70, "sec"), cam("e", 5_000.0, RouteCameraKind.AVERAGE_END, 70, "sec"), cam("x", 1_400.0)),
        )
        old.update(110.0, 70f, 0) // enter at t = 0
        assertEquals(1, old.update(950.0, 70f, 40_000).phrases.size) // camera x at 450 m
        val carry = old.carry(1_090.0) // 990 m driven since the section start (100 m)
        // New route starts at the car: same cameras, shorter distances; nothing is said again.
        val fresh = CameraWatch(listOf(cam("e", 3_900.0, RouteCameraKind.AVERAGE_END, 70, "sec"), cam("x", 300.0)), carry)
        val u = fresh.update(0.0, 70f, 50_000)
        assertTrue(u.phrases.isEmpty())
        // 990 m + 10 m in 50 s → 72 km/h.
        assertEquals(72f, fresh.update(10.0, 70f, 50_000).zone!!.averageKmh!!, 0.01f)
    }
}
