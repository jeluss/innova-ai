package com.innova.drive.car.surface

import android.graphics.Rect
import android.os.Handler
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import kotlin.math.abs

/**
 * Translates Car App Library surface gestures into synthetic touch events for the view hierarchy
 * rendered on the virtual display.
 *
 * - `onClick(x, y)` → ACTION_DOWN + ACTION_UP at (x, y).
 * - `onScroll(dx, dy)` (GestureDetector convention: distance = previous − current) → a drag:
 *   DOWN near the edge opposite to the scroll direction, MOVEs following the deltas, UP after
 *   [SCROLL_IDLE_MS] without further scroll events. If the finger would leave the active area the
 *   drag is lifted and restarted so long lists keep scrolling.
 * - `onFling(vx, vy)` → ends an ongoing drag immediately (the MOVE history yields the velocity) or,
 *   without one, synthesizes a short fast drag in the fling direction. Best effort.
 *
 * Must be used on the main thread.
 */
class TouchInjector(
    private val handler: Handler,
    private val dispatch: (MotionEvent) -> Boolean,
    private val clock: () -> Long = SystemClock::uptimeMillis,
) {
    private var area = Rect()
    private var dragging = false
    private var downTime = 0L
    private var x = 0f
    private var y = 0f

    private val endDragRunnable = Runnable { endDrag() }

    /** Area that receives synthetic drags (the visible area of the surface, in surface pixels). */
    fun setActiveArea(rect: Rect) {
        area = Rect(rect)
    }

    fun click(px: Float, py: Float) {
        endDrag()
        val t = clock()
        send(MotionEvent.ACTION_DOWN, t, t, px, py)
        send(MotionEvent.ACTION_UP, t, t + TAP_DURATION_MS, px, py)
    }

    fun scroll(distanceX: Float, distanceY: Float) {
        if (area.isEmpty) return
        val t = clock()
        if (!dragging) startDrag(t, distanceX, distanceY)
        var nx = x - distanceX
        var ny = y - distanceY
        if (!inside(nx, ny)) {
            // Lift and re-grab at the opposite edge so the content keeps moving.
            send(MotionEvent.ACTION_UP, downTime, t, x, y)
            dragging = false
            startDrag(t, distanceX, distanceY)
            nx = (x - distanceX).coerceIn(area.left.toFloat(), (area.right - 1).toFloat())
            ny = (y - distanceY).coerceIn(area.top.toFloat(), (area.bottom - 1).toFloat())
        }
        x = nx
        y = ny
        send(MotionEvent.ACTION_MOVE, downTime, t, x, y)
        handler.removeCallbacks(endDragRunnable)
        handler.postDelayed(endDragRunnable, SCROLL_IDLE_MS)
    }

    fun fling(velocityX: Float, velocityY: Float) {
        if (dragging) {
            endDrag()
            return
        }
        if (area.isEmpty || (velocityX == 0f && velocityY == 0f)) return
        // Fling velocity is in the finger's direction; a scroll distance is the opposite sign.
        val t0 = clock()
        startDrag(t0, -velocityX, -velocityY)
        val stepMs = FLING_STEP_MS
        repeat(FLING_STEPS) { i ->
            val t = t0 + stepMs * (i + 1)
            x = (x + velocityX * stepMs / 1000f).coerceIn(area.left.toFloat(), (area.right - 1).toFloat())
            y = (y + velocityY * stepMs / 1000f).coerceIn(area.top.toFloat(), (area.bottom - 1).toFloat())
            send(MotionEvent.ACTION_MOVE, downTime, t, x, y)
        }
        send(MotionEvent.ACTION_UP, downTime, t0 + stepMs * FLING_STEPS, x, y)
        dragging = false
    }

    /** Lifts any ongoing drag (surface gone, click, idle). */
    fun endDrag() {
        handler.removeCallbacks(endDragRunnable)
        if (!dragging) return
        dragging = false
        send(MotionEvent.ACTION_UP, downTime, clock(), x, y)
    }

    fun cancel() {
        handler.removeCallbacks(endDragRunnable)
        if (dragging) {
            dragging = false
            send(MotionEvent.ACTION_CANCEL, downTime, clock(), x, y)
        }
    }

    private fun startDrag(t: Long, distanceX: Float, distanceY: Float) {
        // distance > 0 means the finger moves left/up: start near the right/bottom edge.
        val vertical = abs(distanceY) >= abs(distanceX)
        val w = area.width()
        val h = area.height()
        x = area.left + w / 2f
        y = area.top + h / 2f
        if (vertical) {
            y = area.top + h * (if (distanceY > 0) EDGE_FAR else EDGE_NEAR)
        } else {
            x = area.left + w * (if (distanceX > 0) EDGE_FAR else EDGE_NEAR)
        }
        downTime = t
        dragging = true
        send(MotionEvent.ACTION_DOWN, t, t, x, y)
    }

    private fun inside(px: Float, py: Float) =
        px >= area.left && px < area.right && py >= area.top && py < area.bottom

    private fun send(action: Int, down: Long, time: Long, px: Float, py: Float) {
        val event = MotionEvent.obtain(down, time, action, px, py, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            dispatch(event)
        } finally {
            event.recycle()
        }
    }

    companion object {
        const val SCROLL_IDLE_MS = 150L
        const val TAP_DURATION_MS = 40L
        const val FLING_STEP_MS = 10L
        const val FLING_STEPS = 4
        private const val EDGE_NEAR = 0.15f
        private const val EDGE_FAR = 0.85f
    }
}
