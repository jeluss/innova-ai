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
 *   DOWN near the edge opposite to the scroll direction, MOVEs following the deltas, CANCEL after
 *   [SCROLL_IDLE_MS] without further scroll events. If the finger would leave the active area the
 *   drag is cancelled and restarted so long lists keep scrolling.
 *
 *   Why CANCEL and not UP: Android Auto gives no position for a scroll, so the synthetic finger goes down at a fixed
 *   point (e.g. the middle of the bottom area) — on the car keyboard or Home that is a button. A host "scroll" is often
 *   just a tap whose finger wobbled past the host's touch slop; ending it with UP made the button under that fixed
 *   point fire (phantom key presses while typing, a missed real tap). After [SCROLL_IDLE_MS] of stillness an UP would
 *   not fling anything anyway (the velocity is ~0), so a cancel loses nothing for lists and maps.
 * - `onFling(vx, vy)` → ends an ongoing drag with a short tail of MOVEs at the host's velocity and an UP (so the view's
 *   velocity tracker flings at the speed the user flung, not at whatever the binder arrival times of the MOVEs
 *   suggest) or, without a drag, synthesizes a short fast drag in the fling direction. Best effort. A fling's
 *   tail moves the finger well past any button's bounds, so its UP does not click.
 * - `onClick(x, y)` coordinates are surface pixels and go through unchanged: the virtual display has the surface's
 *   pixel size and the Presentation window fills it, so surface px == window px (no scale, no offset).
 *
 * Event times are kept monotonic: synthetic tails lie slightly in the future, and the next gesture never starts
 * before them.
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
    private var lastEventTime = 0L

    private val endDragRunnable = Runnable { endDrag() }

    /** Area that receives synthetic drags (the visible area of the surface, in surface pixels). */
    fun setActiveArea(rect: Rect) {
        area = Rect(rect)
    }

    fun click(px: Float, py: Float) {
        endDrag()
        val t = now()
        send(MotionEvent.ACTION_DOWN, t, t, px, py)
        send(MotionEvent.ACTION_UP, t, t + TAP_DURATION_MS, px, py)
    }

    fun scroll(distanceX: Float, distanceY: Float) {
        if (area.isEmpty) return
        val t = now()
        if (!dragging) startDrag(t, distanceX, distanceY)
        var nx = x - distanceX
        var ny = y - distanceY
        if (!inside(nx, ny)) {
            // Re-grab at the opposite edge so the content keeps moving (cancel: never a click where the finger was).
            send(MotionEvent.ACTION_CANCEL, downTime, t, x, y)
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
        if (area.isEmpty || (velocityX == 0f && velocityY == 0f)) {
            endDrag()
            return
        }
        // Fling velocity is in the finger's direction; a scroll distance is the opposite sign.
        val t0 = now()
        val wasDragging = dragging
        if (wasDragging) {
            handler.removeCallbacks(endDragRunnable)
        } else {
            startDrag(t0, -velocityX, -velocityY)
        }
        val steps = if (wasDragging) FLING_TAIL_STEPS else FLING_STEPS
        repeat(steps) { i ->
            val t = t0 + FLING_STEP_MS * (i + 1)
            x = (x + velocityX * FLING_STEP_MS / 1000f).coerceIn(area.left.toFloat(), (area.right - 1).toFloat())
            y = (y + velocityY * FLING_STEP_MS / 1000f).coerceIn(area.top.toFloat(), (area.bottom - 1).toFloat())
            send(MotionEvent.ACTION_MOVE, downTime, t, x, y)
        }
        send(MotionEvent.ACTION_UP, downTime, t0 + FLING_STEP_MS * steps, x, y)
        dragging = false
    }

    /**
     * Ends any ongoing drag (surface gone, click, idle) with ACTION_CANCEL: a synthetic drag never clicks what happens
     * to be under its made-up start point.
     */
    fun endDrag() {
        handler.removeCallbacks(endDragRunnable)
        if (!dragging) return
        dragging = false
        send(MotionEvent.ACTION_CANCEL, downTime, now(), x, y)
    }

    fun cancel() {
        handler.removeCallbacks(endDragRunnable)
        if (dragging) {
            dragging = false
            send(MotionEvent.ACTION_CANCEL, downTime, now(), x, y)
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

    private fun now(): Long = maxOf(clock(), lastEventTime)

    private fun send(action: Int, down: Long, time: Long, px: Float, py: Float) {
        lastEventTime = maxOf(lastEventTime, time)
        val event = MotionEvent.obtain(down, time, action, px, py, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            dispatch(event)
        } finally {
            event.recycle()
        }
    }

    companion object {
        /**
         * A drag stays down this long without a further `onScroll`. Long enough that a hiccup in the host's event
         * delivery does not split one finger drag into several gestures (each new one loses the touch slop).
         */
        const val SCROLL_IDLE_MS = 250L
        const val TAP_DURATION_MS = 40L
        const val FLING_STEP_MS = 10L
        const val FLING_STEPS = 4
        const val FLING_TAIL_STEPS = 3
        private const val EDGE_NEAR = 0.15f
        private const val EDGE_FAR = 0.85f
    }
}
