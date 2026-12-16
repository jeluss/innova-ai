package com.innova.drive.core.navigation

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.innova.drive.core.model.Route

/**
 * Traffic along the REST of the route as a slim bar: the car at the start (bottom when [vertical], left otherwise), the
 * destination at the end, TomTom's traffic sections coloured on the route blue. Positions follow [alongMeters], read in
 * the draw phase only. Callers show it only when [hasTraffic] (no invented data: a route without traffic sections gets
 * no bar).
 */
@Composable
fun RouteTrafficBar(route: Route, alongMeters: () -> Double, vertical: Boolean, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val metrics = remember(route) { RouteMetrics.of(route) }
    Canvas(
        modifier
            .testTag("navi_traffic_bar")
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
    ) {
        val thick = if (vertical) size.width else size.height
        val track = thick * 0.5f
        val len = if (vertical) size.height else size.width
        val inset = thick / 2
        val usable = (len - inset * 2).coerceAtLeast(1f)
        val along = alongMeters().coerceIn(0.0, metrics.pathLength)
        val r = CornerRadius(track / 2, track / 2)
        fun rect(from: Float, to: Float, color: androidx.compose.ui.graphics.Color) {
            // Fractions of the remaining route; 0 = the car.
            val a = inset + usable * from
            val b = inset + usable * to
            if (vertical) {
                drawRoundRect(color, Offset((size.width - track) / 2, size.height - b), Size(track, b - a), r)
            } else {
                drawRoundRect(color, Offset(a, (size.height - track) / 2), Size(b - a, track), r)
            }
        }
        rect(0f, 1f, MapPalette.route)
        RouteColors.bands(route, null, trimmedFrom = along).forEach { b -> rect(b.from.toFloat(), b.to.toFloat(), b.color) }
        // Car (start) and destination (end) markers.
        val car = if (vertical) Offset(size.width / 2, size.height - inset) else Offset(inset, size.height / 2)
        val dest = if (vertical) Offset(size.width / 2, inset) else Offset(size.width - inset, size.height / 2)
        drawCircle(MapPalette.casing, thick / 2, dest)
        drawCircle(MapPalette.destination, thick / 2 - thick * 0.14f, dest)
        drawCircle(MapPalette.casing, thick / 2, car)
        drawCircle(MapPalette.puck, thick / 2 - thick * 0.14f, car)
    }
}

/** The route has traffic sections that colour the bar (anything other than free flow). Pure. */
fun hasTraffic(route: Route): Boolean = route.traffic.any { RouteColors.trafficColor(it.level) != null }
