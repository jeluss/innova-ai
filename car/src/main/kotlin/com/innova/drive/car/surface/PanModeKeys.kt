package com.innova.drive.car.surface

import android.os.SystemClock
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.sign

/** Focus keys the surface host can send to the Compose car UI. */
enum class FocusKey(val keyCode: Int, val metaState: Int = 0) {
    UP(KeyEvent.KEYCODE_DPAD_UP),
    DOWN(KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT(KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT(KeyEvent.KEYCODE_DPAD_RIGHT),

    /** Tab: Compose moves focus to the next control (also handled by the car UI's own key handler). */
    NEXT(KeyEvent.KEYCODE_TAB),
    PREVIOUS(KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON),

    /** Activates the focused control (`Modifier.clickable` reacts to DPAD_CENTER). */
    SELECT(KeyEvent.KEYCODE_DPAD_CENTER),
    BACK(KeyEvent.KEYCODE_BACK),
}

/**
 * Translates the input the Car App host delivers while the NavigationTemplate is in **pan mode** into focus keys.
 *
 * What the Car App Library actually gives a surface app (developer.android.com/training/cars/apps/library/interact-map):
 * apps never receive raw key events. In pan mode the host converts non-touch input (rotary nudge, touchpad) into
 * `SurfaceCallback.onScroll` ("template host determines distance factor"). Rotary *rotation* is not listed; hosts
 * that report it do so through `onScale` (zoom), which is mapped to next / previous focus here (best effort).
 *
 * - The first `onScroll` of a burst (gap > [GESTURE_GAP_MS]) always yields exactly one key in the dominant direction,
 *   so a single rotary nudge moves focus by one control whatever distance the host reports.
 * - Further events of the same burst (touchpad drags) yield one key per [stepPx] of accumulated distance.
 * - Distances follow the GestureDetector convention used by the host for panning: positive Y = viewport moves down.
 *
 * Pure logic (no Android views), unit-tested; main thread only.
 */
class PanModeKeyTranslator(
    private val stepPx: () -> Float,
    private val clock: () -> Long = SystemClock::uptimeMillis,
) {
    private var lastScrollAt: Long? = null
    private var accX = 0f
    private var accY = 0f

    fun onScroll(distanceX: Float, distanceY: Float): List<FocusKey> {
        if (distanceX.isNaN() || distanceY.isNaN()) return emptyList()
        val now = clock()
        val previous = lastScrollAt
        lastScrollAt = now
        if (distanceX == 0f && distanceY == 0f) return emptyList()
        if (previous == null || now - previous > GESTURE_GAP_MS) {
            accX = 0f
            accY = 0f
            return listOf(keyFor(distanceX, distanceY, vertical = abs(distanceY) >= abs(distanceX)))
        }
        accX += distanceX
        accY += distanceY
        val step = stepPx().coerceAtLeast(1f)
        val vertical = abs(accY) >= abs(accX)
        val acc = if (vertical) accY else accX
        val count = (abs(acc) / step).toInt().coerceAtMost(MAX_KEYS_PER_EVENT)
        if (count == 0) return emptyList()
        val key = keyFor(accX, accY, vertical)
        if (vertical) {
            accY -= sign(accY) * count * step
            accX = 0f
        } else {
            accX -= sign(accX) * count * step
            accY = 0f
        }
        return List(count) { key }
    }

    /** One key per scale event: > 1 (zoom in / clockwise) = next control, < 1 = previous. */
    fun onScale(scaleFactor: Float): FocusKey? = when {
        scaleFactor.isNaN() -> null
        scaleFactor > 1f + SCALE_EPSILON -> FocusKey.NEXT
        scaleFactor < 1f - SCALE_EPSILON -> FocusKey.PREVIOUS
        else -> null
    }

    fun reset() {
        lastScrollAt = null
        accX = 0f
        accY = 0f
    }

    private fun keyFor(dx: Float, dy: Float, vertical: Boolean): FocusKey = if (vertical) {
        if (dy > 0f) FocusKey.DOWN else FocusKey.UP
    } else {
        if (dx > 0f) FocusKey.RIGHT else FocusKey.LEFT
    }

    companion object {
        const val GESTURE_GAP_MS = 250L
        const val MAX_KEYS_PER_EVENT = 3
        /** Touchpad distance per focus step, in dp (converted with the surface density). */
        const val STEP_DP = 64f
        private const val SCALE_EPSILON = 0.01f
    }
}
