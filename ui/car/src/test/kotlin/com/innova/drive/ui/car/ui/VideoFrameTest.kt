package com.innova.drive.ui.car.ui

import androidx.compose.ui.unit.IntSize
import com.innova.drive.ui.car.state.VideoScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Full-screen picture geometry: whole picture as large as possible (FIT) or covering the area (FILL), never stretched. */
class VideoFrameTest {

    private val wide = 16f / 9f

    @Test
    fun aspect_followsDecodedSize_andPixelRatio() {
        assertEquals(16f / 9f, videoAspect(1920, 1080), 1e-4f)
        assertEquals(4f / 3f, videoAspect(640, 480), 1e-4f)
        // Anamorphic SD: 720×576 with 64:45 pixels is 16:9.
        assertEquals(16f / 9f, videoAspect(720, 576, 64f / 45f), 1e-2f)
    }

    @Test
    fun aspect_unknownOrBroken_isSixteenByNine() {
        assertEquals(DefaultVideoAspect, videoAspect(0, 0), 0f)
        assertEquals(DefaultVideoAspect, videoAspect(1, 1000), 0f)
        assertEquals(16f / 9f, videoAspect(1920, 1080, Float.NaN), 1e-4f)
    }

    @Test
    fun fit_onWideHeadUnits_isFullHeight() {
        // 1920×720 / 1280×720 / 800×480 car canvases: 16:9 picture touches top and bottom.
        assertEquals(IntSize(1280, 720), videoFrameSize(1920, 720, wide, VideoScale.FIT))
        assertEquals(IntSize(1280, 720), videoFrameSize(1280, 720, wide, VideoScale.FIT))
        assertEquals(IntSize(800, 450), videoFrameSize(800, 480, wide, VideoScale.FIT))
        assertEquals(IntSize(731, 411), videoFrameSize(914, 411, wide, VideoScale.FIT))
    }

    @Test
    fun fit_onPortrait_isFullWidth() {
        assertEquals(IntSize(360, 203), videoFrameSize(360, 640, wide, VideoScale.FIT))
        assertEquals(IntSize(360, 270), videoFrameSize(360, 640, 4f / 3f, VideoScale.FIT))
    }

    @Test
    fun fill_coversTheArea() {
        val ultraWide = videoFrameSize(1920, 720, wide, VideoScale.FILL)
        assertEquals(1920, ultraWide.width)
        assertTrue(ultraWide.height >= 720)
        val portrait = videoFrameSize(360, 640, wide, VideoScale.FILL)
        assertEquals(640, portrait.height)
        assertTrue(portrait.width >= 360)
    }

    @Test
    fun fit_neverExceedsArea_fillNeverSmaller() {
        val areas = listOf(800 to 480, 914 to 411, 1280 to 720, 1920 to 720, 2560 to 720, 640 to 360, 520 to 300, 411 to 914)
        val aspects = listOf(16f / 9f, 4f / 3f, 21f / 9f, 1f)
        for ((w, h) in areas) for (a in aspects) {
            val fit = videoFrameSize(w, h, a, VideoScale.FIT)
            assertTrue("fit $w×$h @$a = $fit", fit.width <= w && fit.height <= h)
            assertTrue("fit touches an edge $w×$h @$a", fit.width == w || fit.height == h)
            val fill = videoFrameSize(w, h, a, VideoScale.FILL)
            assertTrue("fill $w×$h @$a = $fill", fill.width >= w && fill.height >= h)
        }
    }

    @Test
    fun immersiveRequests_countNestedRequests() {
        val r = ImmersiveRequests()
        assertFalse(r.active)
        r.acquire()
        r.acquire()
        r.release()
        assertTrue(r.active)
        r.release()
        assertFalse(r.active)
        r.release() // never negative
        r.acquire()
        assertTrue(r.active)
    }
}
