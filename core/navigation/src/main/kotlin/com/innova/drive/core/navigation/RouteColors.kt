package com.innova.drive.core.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteTrafficLevel
import org.maplibre.android.style.expressions.Expression

/** Colour bands along a route: driven part, then TomTom traffic sections over the route blue. Pure, unit tested. */
object RouteColors {
    data class Band(val from: Double, val to: Double, val color: Color)

    fun trafficColor(level: RouteTrafficLevel): Color? = when (level) {
        RouteTrafficLevel.SLOW -> MapPalette.trafficSlow
        RouteTrafficLevel.QUEUE -> MapPalette.trafficQueue
        RouteTrafficLevel.STANDSTILL, RouteTrafficLevel.CLOSED -> MapPalette.trafficStop
        RouteTrafficLevel.FREE, RouteTrafficLevel.UNKNOWN -> null
    }

    /**
     * Non-overlapping bands as fractions 0..1 of the route length, sorted, covering only coloured parts. With
     * [trimmedFrom] the line drawn starts there (guidance trims the driven part): no driven band, fractions of the
     * remaining line.
     */
    fun bands(route: Route, drivenMeters: Double?, trimmedFrom: Double? = null): List<Band> {
        val len = route.cumulativeMeters.lastOrNull()?.takeIf { it > 0 } ?: return emptyList()
        if (trimmedFrom != null) {
            val start = trimmedFrom.coerceIn(0.0, len)
            val rest = len - start
            if (rest <= 0.0) return emptyList()
            return bands(route, start, null).filter { it.color != MapPalette.travelled }.map { b ->
                Band(((b.from * len - start) / rest).coerceIn(0.0, 1.0), ((b.to * len - start) / rest).coerceIn(0.0, 1.0), b.color)
            }.filter { it.to > it.from }
        }
        val cum = route.cumulativeMeters
        fun frac(i: Int) = cum[i.coerceIn(0, cum.lastIndex)] / len
        val driven = ((drivenMeters ?: 0.0) / len).coerceIn(0.0, 1.0)
        val out = ArrayList<Band>()
        if (driven > 0.0) out += Band(0.0, driven, MapPalette.travelled)
        route.traffic.sortedBy { it.startIndex }.forEach { t ->
            val c = trafficColor(t.level) ?: return@forEach
            val a = maxOf(frac(t.startIndex), driven)
            val b = frac(t.endIndex)
            if (b > a) out += Band(a, b, c)
        }
        return out
    }

    /** `line-gradient` for MapLibre: sharp band edges via paired stops on line-progress. */
    fun gradient(route: Route, drivenMeters: Double?, trimmedFrom: Double? = null): Expression {
        val base = MapPalette.route
        val stops = ArrayList<Pair<Double, Color>>()
        stops += 0.0 to base
        for (b in bands(route, drivenMeters, trimmedFrom)) {
            stops += b.from to base
            stops += b.from + EPS to b.color
            stops += b.to to b.color
            stops += b.to + EPS to base
        }
        stops += 1.0 to base
        // Strictly increasing inputs (MapLibre rejects equal stops).
        val clean = ArrayList<Pair<Double, Color>>()
        for ((x, c) in stops.sortedBy { it.first }) {
            val v = x.coerceIn(0.0, 1.0)
            if (clean.isEmpty() || v > clean.last().first + 1e-9) clean += v to c else clean[clean.lastIndex] = clean.last().first to c
        }
        // Edges collapsed by clamping: the band colour must win at its start.
        return Expression.interpolate(
            Expression.linear(),
            Expression.lineProgress(),
            *clean.map { (x, c) -> Expression.stop(x, Expression.color(c.toArgb())) }.toTypedArray(),
        )
    }

    private const val EPS = 1e-6
}
