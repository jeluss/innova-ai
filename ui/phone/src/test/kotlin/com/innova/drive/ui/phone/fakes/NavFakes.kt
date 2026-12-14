package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.RouteSection
import com.innova.drive.core.model.RouteSpeedLimit
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.RouteTrafficSection
import java.time.Duration

/** TEST-ONLY routes (shapes like a TomTom v3 response; not real roads). */
object NavTestData {
    private fun route(id: Int, pts: List<GeoPoint>, minutes: Long, delayMin: Long, deviation: Int? = null): Route {
        val cum = DoubleArray(pts.size)
        for (k in 1 until pts.size) cum[k] = cum[k - 1] + pts[k - 1].distanceTo(pts[k])
        val turn = pts[pts.size / 2]
        return Route(
            id = id,
            path = pts,
            cumulativeMeters = cum.toList(),
            lengthMeters = cum.last(),
            travelTime = Duration.ofMinutes(minutes),
            trafficDelay = Duration.ofMinutes(delayMin),
            departure = TestData.now,
            arrival = TestData.now.plus(Duration.ofMinutes(minutes)),
            instructions = listOf(
                RouteInstruction("depart", "Kuzeydoğuya doğru ilerleyin", 0.0, pts.first(), null, null),
                RouteInstruction("turnRight", "Sağa dönün, Örnek Caddesi", cum[pts.size / 2], turn, "Örnek Caddesi", null),
                RouteInstruction("arrive", "Varış noktanıza ulaştınız", cum.last(), pts.last(), null, null),
            ),
            speedLimits = listOf(RouteSpeedLimit(0, pts.size / 2, 50), RouteSpeedLimit(pts.size / 2, pts.lastIndex, 82)),
            traffic = listOf(RouteTrafficSection(1, 2, RouteTrafficLevel.QUEUE, (delayMin * 60).toInt())).filter { delayMin > 0 },
            tolls = if (id == 0) listOf(RouteSection(3, 4)) else emptyList(),
            deviationSeconds = deviation,
        )
    }

    val origin = GeoPoint(41.0000, 29.0000)
    val destination = GeoPoint(41.0300, 29.0400)

    val main = route(
        0,
        listOf(origin, GeoPoint(41.005, 29.004), GeoPoint(41.010, 29.010), GeoPoint(41.015, 29.020), GeoPoint(41.022, 29.030), GeoPoint(41.027, 29.036), destination),
        minutes = 14, delayMin = 3,
    )
    val alternative = route(
        1,
        listOf(origin, GeoPoint(41.008, 28.998), GeoPoint(41.020, 29.005), GeoPoint(41.028, 29.020), destination),
        minutes = 17, delayMin = 0, deviation = 180,
    )
    val plan = RoutePlan(RouteRequest(origin, destination), listOf(main, alternative), TestData.now)
}
