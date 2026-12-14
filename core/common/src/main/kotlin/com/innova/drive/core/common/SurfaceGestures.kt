package com.innova.drive.core.common

/**
 * Bridge from the Android Auto surface host to a map drawn inside it. Android Auto reports drags and pinches on the
 * car screen as `onScroll` / `onScale` without a touch-down position, so synthetic touches cannot start on the map
 * reliably; a visible map registers here and receives them directly (pan, fling, zoom at the pinch focus).
 * Main thread only.
 */
object SurfaceGestures {
    interface Target {
        /** True while drags anywhere on the screen should move the map (guidance: the panel beside it never scrolls). */
        val capturesScroll: Boolean
        /** [x]/[y] in surface pixels. */
        fun contains(x: Float, y: Float): Boolean
        fun scrollBy(dx: Float, dy: Float)
        fun fling(velocityX: Float, velocityY: Float)
        fun scaleBy(factor: Float, x: Float, y: Float)
    }

    @Volatile var target: Target? = null
        private set

    fun register(t: Target) {
        target = t
    }

    fun unregister(t: Target) {
        if (target === t) target = null
    }
}
