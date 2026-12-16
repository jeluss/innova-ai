package com.innova.drive.core.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.toArgb

/**
 * Map marker bitmaps drawn in code (density-scaled, no image assets). Up = north/forward before rotation.
 *
 * Every bitmap carries the density it was drawn for ([d] × 160 dpi). MapLibre sizes an image by
 * `bitmap.density / 160`; a fresh bitmap carries the PHONE's density, so on the car's VirtualDisplay (density ≈ 1,
 * phone ≈ 3.5) every marker came out ~3.5× too small — the tiny car marker seen on the CN7.
 */
internal object MapIcons {
    /** Car marker size (dp): a navigation arrow ~2× the old one. */
    const val PUCK_DP = 64
    /** Arrow length inside [PUCK_DP] (dp). */
    const val ARROW_DP = 52

    private fun bitmap(w: Int, h: Int, d: Float): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.density = (d * 160f).toInt().coerceAtLeast(1) }

    private fun paint(color: Int, stroke: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        if (stroke > 0f) { style = Paint.Style.STROKE; strokeWidth = stroke; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    }

    /**
     * Car marker: a navigation arrow ([ARROW_DP] long) in the route blue with a white outline over a soft shadow.
     * Drawn flat on the map (pitch- and rotation-aligned by the layer), so it tilts with the 3D view.
     */
    fun puck(d: Float): Bitmap {
        val s = (PUCK_DP * d).toInt()
        val b = bitmap(s, s, d)
        val c = Canvas(b)
        val cx = s / 2f
        val half = ARROW_DP * d / 2f
        fun arrow(dy: Float) = Path().apply {
            moveTo(cx, cx - half + dy)
            lineTo(cx + half * 0.78f, cx + half + dy)
            lineTo(cx, cx + half * 0.48f + dy)
            lineTo(cx - half * 0.78f, cx + half + dy)
            close()
        }
        // Soft shadow under the arrow (offset down), then white outline, then the fill.
        c.drawPath(arrow(2.5f * d), paint(MapPalette.puckShadow.toArgb(), stroke = 7f * d))
        c.drawPath(arrow(0f), paint(android.graphics.Color.WHITE, stroke = 5f * d))
        c.drawPath(arrow(0f), paint(MapPalette.puck.toArgb()))
        return b
    }

    /** Position without heading: blue dot with white rim. */
    fun dot(d: Float): Bitmap {
        val s = (36 * d).toInt()
        val b = bitmap(s, s, d)
        val c = Canvas(b)
        val cx = s / 2f
        c.drawCircle(cx, cx, s * 0.48f, paint(0x33000000))
        c.drawCircle(cx, cx, s * 0.38f, paint(android.graphics.Color.WHITE))
        c.drawCircle(cx, cx, s * 0.28f, paint(MapPalette.puck.toArgb()))
        return b
    }

    /** Direction chevron along the route line (points along +x, the line direction). */
    fun chevron(d: Float): Bitmap {
        val s = (24 * d).toInt()
        val b = bitmap(s, s, d)
        val c = Canvas(b)
        val p = Path().apply { moveTo(s * 0.32f, s * 0.22f); lineTo(s * 0.66f, s * 0.5f); lineTo(s * 0.32f, s * 0.78f) }
        c.drawPath(p, paint(android.graphics.Color.WHITE, stroke = 3.2f * d))
        return b
    }

    /** Maneuver arrow head (points up; rotated by the last segment's bearing). */
    fun arrowHead(d: Float): Bitmap {
        val s = (40 * d).toInt()
        val b = bitmap(s, s, d)
        val c = Canvas(b)
        val p = Path().apply { moveTo(s * 0.5f, s * 0.06f); lineTo(s * 0.94f, s * 0.62f); lineTo(s * 0.06f, s * 0.62f); close() }
        c.drawPath(p, paint(MapPalette.routeCasing.toArgb(), stroke = 4f * d))
        c.drawPath(p, paint(MapPalette.maneuver.toArgb()))
        return b
    }

    /** Destination pin: rounded head with a white centre, tip at the bottom (anchor bottom). */
    fun pin(d: Float): Bitmap {
        val w = (36 * d).toInt()
        val h = (46 * d).toInt()
        val b = bitmap(w, h, d)
        val c = Canvas(b)
        val cx = w / 2f
        val r = w * 0.42f
        val body = Path().apply {
            moveTo(cx, h.toFloat() - d)
            lineTo(cx - r * 0.62f, r * 1.75f)
            lineTo(cx + r * 0.62f, r * 1.75f)
            close()
        }
        c.drawPath(body, paint(MapPalette.destination.toArgb()))
        c.drawCircle(cx, r + d * 2, r, paint(MapPalette.destination.toArgb()))
        c.drawCircle(cx, r + d * 2, r * 0.42f, paint(android.graphics.Color.WHITE))
        return b
    }
}
