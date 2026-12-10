package com.innova.drive.car

import com.innova.drive.car.surface.FocusKey
import com.innova.drive.car.surface.PanModeKeyTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanModeKeyTranslatorTest {

    private var now = 1_000L
    private val translator = PanModeKeyTranslator(stepPx = { 100f }, clock = { now })

    private fun later(ms: Long) {
        now += ms
    }

    @Test
    fun singleNudgeIsOneKeyWhateverTheDistance() {
        assertEquals(listOf(FocusKey.DOWN), translator.onScroll(0f, 3f))
        later(1_000)
        assertEquals(listOf(FocusKey.UP), translator.onScroll(0f, -900f))
        later(1_000)
        assertEquals(listOf(FocusKey.RIGHT), translator.onScroll(40f, 10f))
        later(1_000)
        assertEquals(listOf(FocusKey.LEFT), translator.onScroll(-40f, 10f))
    }

    @Test
    fun touchpadDragStepsByDistance() {
        assertEquals(listOf(FocusKey.DOWN), translator.onScroll(0f, 10f))
        later(16)
        assertTrue(translator.onScroll(0f, 60f).isEmpty())
        later(16)
        assertEquals(listOf(FocusKey.DOWN), translator.onScroll(0f, 60f)) // 120 accumulated → one step, 20 left
        later(16)
        assertEquals(listOf(FocusKey.DOWN, FocusKey.DOWN), translator.onScroll(0f, 190f)) // 210 → two steps
    }

    @Test
    fun largeJumpsAreCapped() {
        translator.onScroll(0f, 1f)
        later(16)
        assertEquals(PanModeKeyTranslator.MAX_KEYS_PER_EVENT, translator.onScroll(0f, 10_000f).size)
    }

    @Test
    fun pauseStartsANewGesture() {
        translator.onScroll(0f, 10f)
        later(16)
        translator.onScroll(0f, 90f) // 90 accumulated, below the step
        later(PanModeKeyTranslator.GESTURE_GAP_MS + 1)
        assertEquals(listOf(FocusKey.UP), translator.onScroll(0f, -5f))
    }

    @Test
    fun zeroAndNanAreIgnored() {
        assertTrue(translator.onScroll(0f, 0f).isEmpty())
        assertTrue(translator.onScroll(Float.NaN, 1f).isEmpty())
        assertNull(translator.onScale(Float.NaN))
        assertNull(translator.onScale(1f))
    }

    @Test
    fun scaleMapsToNextAndPrevious() {
        assertEquals(FocusKey.NEXT, translator.onScale(1.2f))
        assertEquals(FocusKey.PREVIOUS, translator.onScale(0.8f))
    }

    @Test
    fun resetForgetsTheGesture() {
        translator.onScroll(0f, 10f)
        translator.reset()
        assertEquals(listOf(FocusKey.UP), translator.onScroll(0f, -1f))
    }
}
