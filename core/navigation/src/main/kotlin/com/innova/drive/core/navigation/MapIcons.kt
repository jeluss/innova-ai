package com.innova.drive.core.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.toArgb

/** Map marker bitmaps drawn in code (density-scaled, no image assets). Up = north/forward before rotation. */
internal object MapIcons {
    private fun paint(color: Int, stroke: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        if (stroke > 0f) { style = Paint.Style.STROKE; strokeWidth = stroke; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    }

    /** Car marker: blue disc, white rim, white arrow pointing forward, soft shadow ring. */
    fun puck(d: Float): Bitmap {
        val s = (56 * d).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val cx = s / 2f
        c.drawCircle(cx, cx, s * 0.48f, paint(0x33000000))
        c.drawCircle(cx, cx, s * 0.40f, paint(android.graphics.Color.WHITE))
        c.drawCircle(cx, cx, s * 0.34f, paint(MapPalette.puck.toArgb()))
        val arrow = Path().apply {
            moveTo(cx, s * 0.24f)
            lineTo(cx + s * 0.16f, s * 0.68f)
            lineTo(cx, s * 0.58f)
            lineTo(cx - s * 0.16f, s * 0.68f)
            close()
        }
        c.drawPath(arrow, paint(android.graphics.Color.WHITE))
        return b
    }

    /** Position without heading: blue dot with white rim. */
    fun dot(d: Float): Bitmap {
        val s = (32 * d).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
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
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Path().apply { moveTo(s * 0.32f, s * 0.22f); lineTo(s * 0.66f, s * 0.5f); lineTo(s * 0.32f, s * 0.78f) }
        c.drawPath(p, paint(android.graphics.Color.WHITE, stroke = 3.2f * d))
        return b
    }

    /** Maneuver arrow head (points up; rotated by the last segment's bearing). */
    fun arrowHead(d: Float): Bitmap {
        val s = (40 * d).toInt()
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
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
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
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
