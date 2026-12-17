package com.innova.drive.ui.car.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.navigation.MapPalette
import com.innova.drive.core.navigation.RouteColors
import com.innova.drive.core.navigation.RouteGeometry
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/**
 * What Home's route preview draws, sampled from the guidance session at [RoutePreviewCadence] (not per GPS tick).
 * Plain class on purpose: equality is identity, so an unchanged sample skips the preview without comparing route paths.
 */
@Immutable
internal class RoutePreviewFrame(
    val route: Route,
    /** Metres along [route] of the car (snapped by the engine); null before the first progress. */
    val alongMeters: Double?,
    /** Car on the route line (snapped) or the raw position; null when unknown. */
    val car: GeoPoint?,
    val headingDegrees: Float?,
    val destination: GeoPoint,
    val stops: List<GeoPoint>,
    /** Next maneuver, metres along [route]. */
    val maneuverMeters: Double?,
    val distanceToNextMeters: Double?,
    val arrived: Boolean,
    val atMillis: Long,
) {
    companion object {
        fun of(s: NavSession, atMillis: Long): RoutePreviewFrame {
            val along = s.progress?.alongMeters
            val car = when {
                along != null && s.route.path.size >= 2 -> RouteGeometry.pointAt(s.route, along)
                else -> s.position
            }
            return RoutePreviewFrame(
                route = s.route, alongMeters = along, car = car, headingDegrees = s.headingDegrees,
                destination = s.destination.location, stops = s.stops.map { it.location },
                maneuverMeters = s.progress?.next?.routeOffsetMeters, distanceToNextMeters = s.progress?.distanceToNextMeters,
                arrived = s.arrived, atMillis = atMillis,
            )
        }
    }
}

/**
 * When Home's route preview is redrawn. Each GPS fix (~1 s) would otherwise recompose and redraw it; the pane is a
 * glance at the route, so a new picture is taken when the car moved ≥ [MIN_MOVE_M] (or turned ≥ [MIN_TURN_DEG]) and at
 * most every [MIN_INTERVAL_MS]. A new route (reroute), arrival or changed stops redraw at once. Pure, unit tested.
 */
internal object RoutePreviewCadence {
    const val MIN_MOVE_M = 15.0
    const val MIN_TURN_DEG = 20f
    const val MIN_INTERVAL_MS = 2_000L

    fun redraw(last: RoutePreviewFrame?, next: RoutePreviewFrame): Boolean {
        if (last == null) return true
        // Identity first: the engine keeps the same Route object between fixes, so paths are compared only on change.
        if (last.route !== next.route && last.route != next.route) return true
        if (last.arrived != next.arrived || last.stops != next.stops || last.destination != next.destination) return true
        if ((last.car == null) != (next.car == null)) return true
        if (next.atMillis - last.atMillis < MIN_INTERVAL_MS) return false
        val moved = if (last.car != null && next.car != null) last.car.distanceTo(next.car) else 0.0
        if (moved >= MIN_MOVE_M) return true
        val a = last.headingDegrees
        val b = next.headingDegrees
        return a != null && b != null && angleDelta(a, b) >= MIN_TURN_DEG
    }

    private fun angleDelta(a: Float, b: Float): Float {
        val d = abs(((b - a) % 360f + 360f) % 360f)
        return if (d > 180f) 360f - d else d
    }
}

/** Clock of [RoutePreviewCadence] (elapsed ms). Tests provide a manual one. */
internal val LocalPreviewClock = staticCompositionLocalOf<() -> Long> { { SystemClock.elapsedRealtime() } }

/** Session → preview frames, thinned by [RoutePreviewCadence] against the last frame emitted (seeded with [seed]). */
internal fun previewFrames(source: StateFlow<NavSession?>, seed: RoutePreviewFrame?, clock: () -> Long): Flow<RoutePreviewFrame> = flow {
    var last = seed
    source.collect { s ->
        if (s == null) return@collect
        val next = RoutePreviewFrame.of(s, clock())
        if (RoutePreviewCadence.redraw(last, next)) {
            last = next
            emit(next)
        }
    }
}

/**
 * Home's guidance pane picture: the route still ahead drawn on a plain canvas, heading-up, auto-fitted to the next
 * stretch (up to the next maneuver and a bit beyond; the whole rest near the end), traffic colours, the next maneuver
 * point, stops, destination and the car arrow. No map engine — the live map lives only on the navigation screen, so Home
 * costs one small redraw every few seconds instead of a second GL map at 30 fps. [insetTop] / [insetBottom] keep the
 * route clear of the cards floating over the pane.
 */
@Composable
internal fun HomeRoutePreview(source: StateFlow<NavSession?>, insetTop: Dp, insetBottom: Dp, modifier: Modifier = Modifier) {
    val clock = LocalPreviewClock.current
    val (seed, frames) = remember(source, clock) {
        val seed = source.value?.let { RoutePreviewFrame.of(it, clock()) }
        seed to previewFrames(source, seed, clock)
    }
    val frame by frames.collectAsState(initial = seed)
    RoutePreviewCanvas(frame, insetTop, insetBottom, modifier)
}

@Composable
private fun RoutePreviewCanvas(frame: RoutePreviewFrame?, insetTop: Dp, insetBottom: Dp, modifier: Modifier) {
    RecompositionProbe("home_route_preview")
    Spacer(
        modifier
            .fillMaxSize()
            .testTag("home_route_preview")
            .drawWithCache {
                // Built when the frame or the pane size changes; drawn from the cache otherwise.
                val g = frame?.let { previewGeometry(it, size.width, size.height, insetTop.toPx(), insetBottom.toPx(), density) }
                val dot = 1.2.dp.toPx()
                val step = 28.dp.toPx()
                val paneW = size.width
                val paneH = size.height
                val grid = buildList {
                    var y = step / 2
                    while (y < paneH) {
                        var x = step / 2
                        while (x < paneW) { add(Offset(x, y)); x += step }
                        y += step
                    }
                }
                val casing = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val line = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val linePath = g?.line?.toPath()
                val bands = g?.bands?.map { it.first.toPath() to it.second }.orEmpty()
                onDrawBehind {
                    drawRect(MapPalette.canvas)
                    drawPoints(grid, PointMode.Points, PreviewGrid, strokeWidth = dot * 2, cap = StrokeCap.Round)
                    if (g == null) return@onDrawBehind
                    if (linePath != null) {
                        drawPath(linePath, MapPalette.routeCasing, style = casing)
                        drawPath(linePath, MapPalette.route, style = line)
                    }
                    bands.forEach { (p, c) -> drawPath(p, c, style = line) }
                    g.maneuver?.let {
                        drawCircle(MapPalette.routeCasing, 7.dp.toPx(), it)
                        drawCircle(MapPalette.maneuver, 4.5.dp.toPx(), it)
                    }
                    g.stops.forEach {
                        drawCircle(Color.White, 7.dp.toPx(), it)
                        drawCircle(MapPalette.trafficSlow, 5.dp.toPx(), it)
                    }
                    g.destination?.let { pin(it) }
                    g.car?.let { arrow(it, g.carRotation) }
                }
            },
    )
}

private val PreviewGrid = Color.White.copy(alpha = 0.08f)

private fun List<Offset>.toPath(): Path = Path().apply {
    forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
}

private fun DrawScope.pin(o: Offset) {
    val r = 8.dp.toPx()
    val c = o.copy(y = o.y - r * 1.4f)
    val tail = Path().apply { moveTo(o.x, o.y); lineTo(c.x - r * 0.62f, c.y + r * 0.55f); lineTo(c.x + r * 0.62f, c.y + r * 0.55f); close() }
    drawPath(tail, MapPalette.destination)
    drawCircle(MapPalette.destination, r, c)
    drawCircle(Color.White, r * 0.42f, c)
}

private fun DrawScope.arrow(o: Offset, degrees: Float) {
    val half = 14.dp.toPx()
    fun shape(dy: Float) = Path().apply {
        moveTo(o.x, o.y - half + dy); lineTo(o.x + half * 0.78f, o.y + half + dy)
        lineTo(o.x, o.y + half * 0.48f + dy); lineTo(o.x - half * 0.78f, o.y + half + dy); close()
    }
    rotate(degrees, o) {
        drawPath(shape(1.5.dp.toPx()), MapPalette.puckShadow, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
        drawPath(shape(0f), Color.White, style = Stroke(3.5.dp.toPx(), join = StrokeJoin.Round))
        drawPath(shape(0f), MapPalette.puck)
    }
}

/** Projected preview in pane pixels. */
internal class PreviewGeometry(
    val line: List<Offset>,
    val bands: List<Pair<List<Offset>, Color>>,
    val car: Offset?,
    /** Screen rotation of the car arrow (0 = up). */
    val carRotation: Float,
    val destination: Offset?,
    val maneuver: Offset?,
    val stops: List<Offset>,
    /** Metres per pixel of the fit. */
    val metersPerPx: Float,
)

/** Metres ahead framed by the preview: to the next maneuver and a bit beyond, within these bounds. */
internal const val PREVIEW_AHEAD_MIN_M = 1_200.0
internal const val PREVIEW_AHEAD_MAX_M = 5_000.0
/** Smallest stretch the fit zooms to (close to the destination). */
internal const val PREVIEW_MIN_SPAN_M = 300.0

/**
 * Heading-up projection of [f] into a [w]×[h] pane: the route ahead points up, the car sits low, the next stretch
 * (car → next maneuver + 600 m, [PREVIEW_AHEAD_MIN_M]..[PREVIEW_AHEAD_MAX_M]; the whole rest when little is left) is
 * fitted between [insetTop] and [insetBottom]. The driven part is not drawn. Pure, unit tested.
 */
internal fun previewGeometry(f: RoutePreviewFrame, w: Float, h: Float, insetTop: Float, insetBottom: Float, density: Float): PreviewGeometry? {
    val route = f.route
    val len = route.cumulativeMeters.lastOrNull() ?: return null
    if (route.path.size < 2 || w <= 0f || h <= 0f) return null
    val along = (f.alongMeters ?: 0.0).coerceIn(0.0, len)
    val rest = len - along
    var ahead = ((f.distanceToNextMeters ?: 0.0) + 600.0).coerceIn(PREVIEW_AHEAD_MIN_M, PREVIEW_AHEAD_MAX_M)
    if (rest <= ahead * 1.4) ahead = rest
    val origin = f.car ?: RouteGeometry.pointAt(route, along)
    // View direction: car → a point ~150 m ahead on the route (steadier than one segment's bearing or the GPS heading).
    val viewBearing = if (rest > 1.0) RouteGeometry.bearing(origin, RouteGeometry.pointAt(route, along + minOf(150.0, rest))) else (f.headingDegrees ?: 0f)
    val th = Math.toRadians(viewBearing.toDouble())
    val sinT = sin(th)
    val cosT = cos(th)
    val kx = 111_320.0 * cos(Math.toRadians(origin.latitude))
    fun local(p: GeoPoint): Pair<Double, Double> {
        val x = (p.longitude - origin.longitude) * kx
        val y = (p.latitude - origin.latitude) * 110_540.0
        // (right, down) in metres, heading-up.
        return (x * cosT - y * sinT) to -(x * sinT + y * cosT)
    }
    val fit = RouteGeometry.slice(route, along, along + ahead).map(::local) + (0.0 to 0.0)
    var minX = fit.minOf { it.first }
    var maxX = fit.maxOf { it.first }
    var minY = fit.minOf { it.second }
    var maxY = fit.maxOf { it.second }
    fun widen(lo: Double, hi: Double): Pair<Double, Double> {
        val span = hi - lo
        if (span >= PREVIEW_MIN_SPAN_M) return lo to hi
        val c = (lo + hi) / 2
        return (c - PREVIEW_MIN_SPAN_M / 2) to (c + PREVIEW_MIN_SPAN_M / 2)
    }
    widen(minX, maxX).let { minX = it.first; maxX = it.second }
    widen(minY, maxY).let { minY = it.first; maxY = it.second }
    val pad = 28f * density
    val left = pad
    val right = w - pad
    val top = insetTop + pad * 0.6f
    val bottom = h - insetBottom - pad * 0.6f
    val availW = (right - left).coerceAtLeast(1f)
    val availH = (bottom - top).coerceAtLeast(1f)
    val scale = minOf(availW / (maxX - minX), availH / (maxY - minY)).toFloat()
    val ox = left + (availW - (maxX - minX).toFloat() * scale) / 2f - minX.toFloat() * scale
    val oy = top + (availH - (maxY - minY).toFloat() * scale) / 2f - minY.toFloat() * scale
    fun px(p: GeoPoint): Offset = local(p).let { (x, y) -> Offset(ox + x.toFloat() * scale, oy + y.toFloat() * scale) }
    // Draw a few screens' worth past the fitted stretch (it leaves the pane anyway); thin points closer than 1.5 px.
    fun projected(pts: List<GeoPoint>): List<Offset> {
        val out = ArrayList<Offset>(pts.size)
        val min2 = (1.5f * density).let { it * it }
        for (p in pts) {
            val o = px(p)
            val l = out.lastOrNull()
            if (l == null || (o - l).getDistanceSquared() >= min2) out += o
        }
        if (pts.isNotEmpty()) px(pts.last()).let { if (out.last() != it) out += it }
        return out
    }
    val drawTo = minOf(len, along + ahead * 3)
    val line = projected(RouteGeometry.slice(route, along, drawTo))
    val bands = RouteColors.bands(route, null, trimmedFrom = along).mapNotNull { b ->
        val a = along + b.from * rest
        val e = minOf(along + b.to * rest, drawTo)
        if (e <= a) null else projected(RouteGeometry.slice(route, a, e)) to b.color
    }
    val inPane = { o: Offset -> o.x in -pad..(w + pad) && o.y in -pad..(h + pad) }
    val maneuver = f.maneuverMeters?.takeIf { it > along && it < len - 1.0 }?.let { px(RouteGeometry.pointAt(route, it)) }?.takeIf(inPane)
    val car = if (f.arrived) null else Offset(ox, oy)
    val heading = f.headingDegrees ?: viewBearing
    return PreviewGeometry(
        line = line,
        bands = bands,
        car = car,
        carRotation = ((heading - viewBearing) % 360f + 360f) % 360f,
        destination = px(f.destination).takeIf(inPane),
        maneuver = maneuver,
        stops = f.stops.map(::px).filter(inPane),
        metersPerPx = 1f / scale,
    )
}
