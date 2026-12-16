package com.innova.drive.core.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.innova.drive.core.model.RouteInstruction
import kotlin.math.cos
import kotlin.math.sin

/** One road at a junction: [angle] in degrees clockwise from straight ahead (−180..180); [onRoute] = the one to take. */
@Immutable
data class JunctionBranch(val angle: Float, val onRoute: Boolean)

/**
 * What the junction diagram draws: a plain junction ([branches]) or a roundabout ([exits] = angles of the exits passed
 * and taken, in driving order; the last one is the exit to take, numbered [exitNumber]).
 */
@Immutable
data class JunctionShape(
    val branches: List<JunctionBranch>,
    val roundabout: Boolean = false,
    val exits: List<Float> = emptyList(),
    val exitNumber: Int? = null,
    val uTurn: Boolean = false,
)

/**
 * Junction view rules shared by the guidance screens, the voice and the camera: when the diagram shows (≤ 300 m in
 * town, ≤ 800 m on fast roads), how far the car has come ([closeness]: fills the distance bar, zooms the camera in) and
 * when the maneuver after the next is "chained" (within 150 m / 400 m: "Sonra" chip and "…, ardından …" in the voice).
 * Geometry comes from TomTom's `maneuverView` angles, else from the maneuver code. Pure, unit tested.
 */
object Junctions {
    const val FAST_KMH = 70f
    const val SHOW_CITY_M = 300.0
    const val SHOW_FAST_M = 800.0
    const val CHAIN_CITY_M = 150.0
    const val CHAIN_FAST_M = 400.0

    private val Angles = mapOf(
        "straight" to 0f, "slightRight" to 45f, "right" to 90f, "sharpRight" to 135f,
        "back" to 180f, "sharpLeft" to -135f, "left" to -90f, "slightLeft" to -45f,
    )

    fun fast(speedKmh: Float?): Boolean = (speedKmh ?: 0f) >= FAST_KMH

    /** Distance before a maneuver from which the junction diagram shows. */
    fun showFrom(speedKmh: Float?): Double = if (fast(speedKmh)) SHOW_FAST_M else SHOW_CITY_M

    /** 0 at [showFrom] (or farther) … 1 at the junction. */
    fun closeness(distanceMeters: Double?, speedKmh: Float?): Float {
        val d = distanceMeters ?: return 0f
        return (1.0 - d / showFrom(speedKmh)).coerceIn(0.0, 1.0).toFloat()
    }

    /** The diagram shows for this maneuver at this distance (turns, keeps, U-turns, roundabouts; not depart / arrive). */
    fun showDiagram(instruction: RouteInstruction?, distanceMeters: Double?, speedKmh: Float?): Boolean {
        val m = instruction?.maneuver ?: return false
        val d = distanceMeters ?: return false
        if (d < 0 || d > showFrom(speedKmh)) return false
        if (m == "exitRoundabout") return false
        if (isRoundabout(m)) return true
        val dir = maneuverDirection(m) ?: return false
        return dir != "straight" || instruction.junction?.offRoute?.isNotEmpty() == true
    }

    /**
     * The maneuver after the next ([then]) follows within [gapMeters] closely enough to be shown and said together.
     * "Leave the roundabout" right after a roundabout instruction is part of it, never chained.
     */
    fun chained(then: RouteInstruction?, gapMeters: Double, speedKmh: Float?): Boolean {
        val m = then?.maneuver ?: return false
        if (m == "exitRoundabout" || m.startsWith("arrive") || m.startsWith("waypoint") || m == "passTollgate") return false
        return gapMeters >= 0 && gapMeters <= (if (fast(speedKmh)) CHAIN_FAST_M else CHAIN_CITY_M)
    }

    fun isRoundabout(m: String?): Boolean = m != null && (m.startsWith("roundabout") || m == "exitRoundabout")

    /** Geometry for [instruction]. */
    fun shape(instruction: RouteInstruction): JunctionShape {
        val m = instruction.maneuver
        if (isRoundabout(m)) {
            val exitAngle = Angles[roundaboutDirectionOf(m)] ?: 90f
            val n = (instruction.roundaboutExit ?: 1).coerceIn(1, 8)
            return JunctionShape(
                branches = listOf(JunctionBranch(exitAngle, true)),
                roundabout = true,
                exits = roundaboutExits(exitAngle, n),
                exitNumber = instruction.roundaboutExit,
            )
        }
        val on = instruction.junction?.onRoute ?: maneuverDirection(m) ?: "straight"
        val onAngle = Angles[on] ?: 0f
        // Without TomTom's view a keep / exit still leaves a road going on straight.
        val implied = if (instruction.junction == null && on in setOf("slightRight", "slightLeft")) listOf("straight") else emptyList()
        val others = (instruction.junction?.offRoute ?: implied).mapNotNull { Angles[it] }.filter { it != onAngle }.distinct()
        return JunctionShape(branches = others.map { JunctionBranch(it, false) } + JunctionBranch(onAngle, true), uTurn = on == "back")
    }

    /**
     * Angles of exits 1..[n] on a roundabout driven counter-clockwise (right-hand traffic) from the entry at the bottom
     * (180°) to the exit taken at [exitAngle]; earlier exits are spread evenly on the way. The last one is the exit taken.
     */
    fun roundaboutExits(exitAngle: Float, n: Int): List<Float> {
        val sweep = roundaboutSweep(exitAngle)
        return (1..n.coerceAtLeast(1)).map { k -> normalize(180f - sweep * k / n.coerceAtLeast(1)) }
    }

    /** Degrees driven round the ring from the entry (bottom) to an exit at [exitAngle], counter-clockwise, (0, 360]. */
    fun roundaboutSweep(exitAngle: Float): Float {
        var sweep = 180f - exitAngle
        while (sweep <= 0f) sweep += 360f
        while (sweep > 360f) sweep -= 360f
        return sweep
    }

    private fun normalize(a: Float): Float {
        var x = a
        while (x > 180f) x -= 360f
        while (x <= -180f) x += 360f
        return x
    }

    private fun roundaboutDirectionOf(m: String): String = when (m) {
        "roundaboutStraight", "roundaboutCross" -> "straight"
        "roundaboutRight" -> "right"
        "roundaboutSharpRight" -> "sharpRight"
        "roundaboutSlightRight" -> "slightRight"
        "roundaboutLeft" -> "left"
        "roundaboutSharpLeft" -> "sharpLeft"
        "roundaboutSlightLeft" -> "slightLeft"
        "roundaboutBack" -> "back"
        else -> "right"
    }

    /** Unit vector of [angle] on screen (y down). */
    fun direction(angle: Float): Offset {
        val r = Math.toRadians(angle.toDouble())
        return Offset(sin(r).toFloat(), -cos(r).toFloat())
    }
}

/**
 * Large junction diagram of the maneuver card: the road you come in on from the bottom, the other roads of the junction
 * thin in [dim], the road to take thick in [color] with an arrow head; a roundabout as a ring with its exits and the taken
 * one numbered. Same white as the junction arrow drawn on the map ([MapPalette.maneuver]).
 */
@Composable
fun JunctionDiagram(
    instruction: RouteInstruction,
    modifier: Modifier = Modifier,
    color: Color = MapPalette.maneuver,
    dim: Color = GuidanceColors.junctionDim,
    road: Color = GuidanceColors.junctionRoad,
) {
    val shape = remember(instruction) { Junctions.shape(instruction) }
    val measurer = rememberTextMeasurer()
    Box(modifier.testTag("junction_diagram")) {
        Canvas(Modifier.fillMaxSize()) {
            if (shape.roundabout) drawRoundaboutDiagram(shape, color, dim, road, measurer) else drawJunctionDiagram(shape, color, dim, road)
        }
    }
}

private fun DrawScope.arrow(tip: Offset, d: Offset, s: Float, color: Color) {
    val n = Offset(-d.y, d.x)
    val back = tip - d * s
    drawPath(
        Path().apply {
            moveTo(tip.x, tip.y)
            lineTo(back.x + n.x * s * 0.8f, back.y + n.y * s * 0.8f)
            lineTo(back.x - n.x * s * 0.8f, back.y - n.y * s * 0.8f)
            close()
        },
        color,
    )
}

private fun DrawScope.drawJunctionDiagram(shape: JunctionShape, color: Color, dim: Color, road: Color) {
    val w = size.minDimension
    val c = Offset(size.width / 2, size.height * 0.6f)
    val len = w * 0.4f
    val wide = w * 0.12f
    val thin = w * 0.05f
    // Road bed: every arm wide and faint, so the junction reads as streets, not as lines.
    drawLine(road, Offset(c.x, size.height), c, wide * 2f, StrokeCap.Round)
    shape.branches.forEach { b -> drawLine(road, c, c + Junctions.direction(b.angle) * len, wide * 2f, StrokeCap.Round) }
    shape.branches.filter { !it.onRoute }.forEach { b -> drawLine(dim, c, c + Junctions.direction(b.angle) * len, thin, StrokeCap.Round) }
    val on = shape.branches.firstOrNull { it.onRoute } ?: return
    val st = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val head = wide * 1.5f
    if (shape.uTurn) {
        val r = w * 0.14f
        val top = c.y - w * 0.16f
        drawPath(
            Path().apply {
                moveTo(c.x + r, size.height * 0.97f)
                lineTo(c.x + r, top)
                cubicTo(c.x + r, top - r * 1.4f, c.x - r, top - r * 1.4f, c.x - r, top)
                lineTo(c.x - r, c.y + w * 0.06f)
            },
            color,
            style = st,
        )
        arrow(Offset(c.x - r, c.y + w * 0.06f + head), Offset(0f, 1f), head, color)
        return
    }
    val d = Junctions.direction(on.angle)
    val end = c + d * (len - head * 0.6f)
    drawPath(Path().apply { moveTo(c.x, size.height * 0.97f); lineTo(c.x, c.y); lineTo(end.x, end.y) }, color, style = st)
    arrow(c + d * (len + head * 0.4f), d, head, color)
}

private fun DrawScope.drawRoundaboutDiagram(shape: JunctionShape, color: Color, dim: Color, road: Color, measurer: TextMeasurer) {
    val w = size.minDimension
    val c = Offset(size.width / 2, size.height * 0.54f)
    val r = w * 0.19f
    val wide = w * 0.1f
    val thin = w * 0.045f
    val armEnd = w * 0.44f
    // Ring and arms (entry + every exit) as faint road bed; passed exits thin.
    drawCircle(road, r, c, style = Stroke(wide * 1.8f))
    drawLine(road, Offset(c.x, size.height), Offset(c.x, c.y + r), wide * 1.8f, StrokeCap.Round)
    shape.exits.forEach { a -> drawLine(road, c + Junctions.direction(a) * r, c + Junctions.direction(a) * armEnd, wide * 1.8f, StrokeCap.Round) }
    shape.exits.dropLast(1).forEach { a -> drawLine(dim, c + Junctions.direction(a) * r, c + Junctions.direction(a) * (armEnd - w * 0.04f), thin, StrokeCap.Round) }
    val exit = shape.exits.lastOrNull() ?: return
    val d = Junctions.direction(exit)
    // Driven path: in from the bottom, counter-clockwise round the ring to the exit, then out.
    drawLine(color, Offset(c.x, size.height * 0.97f), Offset(c.x, c.y + r), wide, StrokeCap.Round)
    // Canvas angles: 0° = east, clockwise; the entry (bottom) is 90°; counter-clockwise = negative sweep.
    drawArc(
        color, startAngle = 90f, sweepAngle = -Junctions.roundaboutSweep(exit), useCenter = false,
        topLeft = c - Offset(r, r), size = Size(r * 2, r * 2), style = Stroke(wide, cap = StrokeCap.Round),
    )
    val head = wide * 1.5f
    drawLine(color, c + d * r, c + d * (armEnd - head * 0.6f), wide, StrokeCap.Round)
    arrow(c + d * (armEnd + head * 0.4f), d, head, color)
    shape.exitNumber?.let { n ->
        val layout = measurer.measure(n.toString(), TextStyle(color = color, fontSize = (w * 0.17f / density / fontScale).sp, fontWeight = FontWeight.Bold))
        drawText(layout, topLeft = c - Offset(layout.size.width / 2f, layout.size.height / 2f))
    }
}
