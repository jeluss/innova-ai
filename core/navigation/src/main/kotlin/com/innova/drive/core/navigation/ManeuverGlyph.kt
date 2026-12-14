package com.innova.drive.core.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.innova.drive.core.model.RouteInstruction
import kotlin.math.cos
import kotlin.math.sin

/** Quantized directions as TomTom's maneuverView uses them, in degrees clockwise from straight ahead. */
private val Angles = mapOf(
    "straight" to 0f, "slightRight" to 45f, "right" to 90f, "sharpRight" to 135f,
    "back" to 180f, "sharpLeft" to -135f, "left" to -90f, "slightLeft" to -45f,
)

/** Direction of the road to take for a TomTom maneuver code (used when TomTom sends no maneuverView). Pure. */
fun maneuverDirection(maneuver: String?): String? = when (maneuver) {
    null -> null
    "turnRight" -> "right"
    "turnSharpRight" -> "sharpRight"
    "turnSlightRight", "keepRight", "exitMotorwayRight", "switchMotorwayRight", "mergeRightLane",
    "enterCarpoolLaneRight", "exitCarpoolLaneRight", "waypointRight", "arriveRight" -> "slightRight"
    "turnLeft" -> "left"
    "turnSharpLeft" -> "sharpLeft"
    "turnSlightLeft", "keepLeft", "exitMotorwayLeft", "switchMotorwayLeft", "mergeLeftLane",
    "enterCarpoolLaneLeft", "exitCarpoolLaneLeft", "waypointLeft", "arriveLeft" -> "slightLeft"
    "makeUTurn" -> "back"
    "depart", "arrive", "arriveAhead", "waypointReached", "waypointAhead" -> null
    else -> if (maneuver.startsWith("roundabout") || maneuver == "exitRoundabout") null else "straight"
}

private fun isRoundabout(m: String?) = m != null && (m.startsWith("roundabout") || m == "exitRoundabout")

/** Exit direction on a roundabout maneuver (roundaboutRight → right, roundaboutBack → back). */
private fun roundaboutDirection(m: String): String = when (m) {
    "roundaboutStraight" -> "straight"
    "roundaboutRight" -> "right"
    "roundaboutSharpRight" -> "sharpRight"
    "roundaboutSlightRight" -> "slightRight"
    "roundaboutLeft" -> "left"
    "roundaboutSharpLeft" -> "sharpLeft"
    "roundaboutSlightLeft" -> "slightLeft"
    "roundaboutBack" -> "back"
    else -> "right"
}

/**
 * Maneuver graphic like a junction sketch: the road you come from and the road to take in [color], other roads at the
 * junction (TomTom maneuverView) in [dim], an arrow head on the way out. Roundabouts show the ring and the exit number;
 * depart/arrive show the flag icon. Drawn in one Canvas (no images).
 */
@Composable
fun ManeuverGlyph(instruction: RouteInstruction?, modifier: Modifier = Modifier, color: Color = Color.White, dim: Color = Color(0x59FFFFFF)) {
    val m = instruction?.maneuver
    if (instruction == null || m in setOf("depart", "arrive", "arriveAhead", "waypointReached", "waypointAhead") || (maneuverDirection(m) == null && !isRoundabout(m))) {
        Icon(maneuverIcon(m), null, tint = color, modifier = modifier.testTag("maneuver_glyph"))
        return
    }
    Box(modifier.testTag("maneuver_glyph"), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.minDimension
            val stroke = w * 0.12f
            if (isRoundabout(m)) {
                drawRoundabout(roundaboutDirection(m!!), w, stroke, color, dim)
            } else {
                val on = instruction.junction?.onRoute ?: maneuverDirection(m) ?: "straight"
                val off = instruction.junction?.offRoute.orEmpty()
                drawJunction(on, off, w, stroke, color, dim)
            }
        }
        val exit = instruction.roundaboutExit
        if (isRoundabout(m) && exit != null) {
            Text(exit.toString(), style = TextStyle(color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold))
        }
    }
}

private fun DrawScope.dir(angle: Float): Offset {
    val r = Math.toRadians(angle.toDouble())
    return Offset(sin(r).toFloat(), -cos(r).toFloat())
}

private fun DrawScope.arrowHead(tip: Offset, d: Offset, w: Float, color: Color) {
    val n = Offset(-d.y, d.x)
    val back = tip - d * (w * 0.16f)
    val p = Path().apply {
        moveTo(tip.x + d.x * w * 0.04f, tip.y + d.y * w * 0.04f)
        lineTo(back.x + n.x * w * 0.13f, back.y + n.y * w * 0.13f)
        lineTo(back.x - n.x * w * 0.13f, back.y - n.y * w * 0.13f)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawJunction(on: String, off: List<String>, w: Float, stroke: Float, color: Color, dim: Color) {
    val c = Offset(size.width / 2, size.height * 0.58f)
    val len = w * 0.36f
    val st = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (o in off) {
        val a = Angles[o] ?: continue
        drawLine(dim, c, c + dir(a) * len, strokeWidth = stroke, cap = StrokeCap.Round)
    }
    val a = Angles[on] ?: 0f
    if (on == "back") {
        // U-turn: up, round to the left, back down.
        val r = w * 0.16f
        val p = Path().apply {
            moveTo(c.x + r, size.height * 0.92f)
            lineTo(c.x + r, c.y - w * 0.12f)
            quadraticTo(c.x + r, c.y - w * 0.12f - r * 1.6f, c.x, c.y - w * 0.12f - r * 1.6f)
            quadraticTo(c.x - r, c.y - w * 0.12f - r * 1.6f, c.x - r, c.y - w * 0.12f)
            lineTo(c.x - r, c.y + w * 0.08f)
        }
        drawPath(p, color, style = st)
        arrowHead(Offset(c.x - r, c.y + w * 0.16f), Offset(0f, 1f), w, color)
        return
    }
    val d = dir(a)
    val end = c + d * (len - w * 0.08f)
    val p = Path().apply {
        moveTo(c.x, size.height * 0.94f)
        lineTo(c.x, c.y)
        lineTo(end.x, end.y)
    }
    drawPath(p, color, style = st)
    arrowHead(c + d * (len + w * 0.04f), d, w, color)
}

private fun DrawScope.drawRoundabout(exit: String, w: Float, stroke: Float, color: Color, dim: Color) {
    val c = Offset(size.width / 2, size.height * 0.52f)
    val r = w * 0.2f
    drawCircle(dim, r, c, style = Stroke(stroke * 0.8f))
    val a = Angles[exit] ?: 90f
    val d = dir(a)
    // In from the bottom, round the ring (counter-clockwise for right-hand traffic) to the exit, then out.
    drawLine(color, Offset(c.x, size.height * 0.96f), Offset(c.x, c.y + r), strokeWidth = stroke, cap = StrokeCap.Round)
    val startDeg = 90f
    val exitDeg = a - 90f
    var sweep = startDeg - exitDeg
    while (sweep <= 0f) sweep += 360f
    while (sweep > 360f) sweep -= 360f
    drawArc(color, startAngle = startDeg, sweepAngle = -sweep, useCenter = false, topLeft = c - Offset(r, r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(stroke * 0.8f, cap = StrokeCap.Round))
    val from = c + d * r
    val to = c + d * (w * 0.40f)
    drawLine(color, from, to - d * (w * 0.06f), strokeWidth = stroke, cap = StrokeCap.Round)
    arrowHead(to + d * (w * 0.04f), d, w, color)
}
