package com.innova.drive.ui.car.fakes

import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.QuotaStatus
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.RouteSection
import com.innova.drive.core.model.RouteSpeedLimit
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** TEST-ONLY routes (TomTom v3 shapes, not real roads). */
object CarNavData {
    val now: Instant = Instant.parse("2026-01-20T11:26:00Z")
    val origin = GeoPoint(41.0000, 29.0000)
    val destination = GeoPoint(41.0300, 29.0400)

    private fun route(id: Int, pts: List<GeoPoint>, minutes: Long, delayMin: Long, deviation: Int? = null): Route {
        val cum = DoubleArray(pts.size)
        for (k in 1 until pts.size) cum[k] = cum[k - 1] + pts[k - 1].distanceTo(pts[k])
        return Route(
            id = id, path = pts, cumulativeMeters = cum.toList(), lengthMeters = cum.last(),
            travelTime = Duration.ofMinutes(minutes), trafficDelay = Duration.ofMinutes(delayMin),
            departure = now, arrival = now.plus(Duration.ofMinutes(minutes)),
            instructions = listOf(
                RouteInstruction("depart", "Kuzeydoğuya doğru ilerleyin", 0.0, pts.first(), null, null),
                RouteInstruction(
                    "turnRight", "Sağa dönün, Örnek Caddesi", cum[pts.size / 2], pts[pts.size / 2], "Örnek Caddesi", null,
                    signpost = com.innova.drive.core.model.Signpost(null, null, "Örnek Merkez"), roadNumber = "D100",
                    junction = com.innova.drive.core.model.Junction("right", listOf("straight", "left")),
                ),
                RouteInstruction("arrive", "Varış noktanıza ulaştınız", cum.last(), pts.last(), null, null),
            ),
            speedLimits = listOf(RouteSpeedLimit(0, pts.lastIndex, 50)),
            traffic = if (id == 0) listOf(com.innova.drive.core.model.RouteTrafficSection(3, 5, com.innova.drive.core.model.RouteTrafficLevel.QUEUE, 120)) else emptyList(),
            tolls = if (id == 0) listOf(RouteSection(3, 4)) else emptyList(),
            deviationSeconds = deviation,
        )
    }

    val main = route(0, listOf(origin, GeoPoint(41.005, 29.004), GeoPoint(41.010, 29.010), GeoPoint(41.015, 29.020), GeoPoint(41.022, 29.030), GeoPoint(41.027, 29.036), destination), 14, 3)
    val alternative = route(1, listOf(origin, GeoPoint(41.008, 28.998), GeoPoint(41.020, 29.005), GeoPoint(41.028, 29.020), destination), 17, 0, 180)
    val plan = RoutePlan(RouteRequest(origin, destination), listOf(main, alternative), now)
    val dest = Destination("Örnek Hedef", destination, "Kadıköy, İstanbul")
}

class FakeNavigationRepository(var result: DataResult<RoutePlan> = DataResult.Success(CarNavData.plan, DataProvenance("TomTom Routing", CarNavData.now))) : NavigationRepository {
    val requests = mutableListOf<RouteRequest>()
    override suspend fun calculate(request: RouteRequest): DataResult<RoutePlan> { requests += request; return result }
    override suspend fun quota(): List<QuotaStatus> = emptyList()
}

class FakeNavigationSession(initial: NavSession? = null, recentList: List<Destination> = emptyList()) : NavigationSession {
    override val session = MutableStateFlow(initial)
    override val recents: Flow<List<Destination>> = flowOf(recentList)
    override fun start(destination: Destination, route: Route) { session.value = NavSession(destination, route) }
    override fun stop() { session.value = null }
    override fun setMuted(muted: Boolean) { session.value = session.value?.copy(muted = muted) }
    val addedStops = mutableListOf<Destination>()
    override fun start(destination: Destination, route: Route, stops: List<Destination>) { session.value = NavSession(destination, route, stops = stops) }
    override fun addStop(stop: Destination) { addedStops += stop; session.value = session.value?.copy(stops = session.value!!.stops + stop) }
    override fun removeStop(index: Int) { session.value = session.value?.copy(stops = session.value!!.stops.filterIndexed { i, _ -> i != index }) }
}

class FakeSavedPlaces(initial: List<com.innova.drive.core.model.SavedPlace> = emptyList()) : com.innova.drive.core.model.SavedPlacesRepository {
    override val places = MutableStateFlow(initial)
    override suspend fun add(name: String, location: GeoPoint, address: String?) =
        com.innova.drive.core.model.SavedPlace(places.value.size + 1L, name, location, address).also { places.value = places.value + it }
    override suspend fun rename(id: Long, name: String) { places.value = places.value.map { if (it.id == id) it.copy(name = name) else it } }
    override suspend fun remove(id: Long) { places.value = places.value.filterNot { it.id == id } }
}

class FakePlaceSearch(private val results: List<SearchResult> = emptyList()) : PlaceSearchRepository {
    val queries = mutableListOf<String>()
    override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> {
        queries += query
        return DataResult.Success(results, DataProvenance("TomTom Search", CarNavData.now))
    }
}

class FakeSecrets(private val tomtom: String? = "test-key") : SecretStore {
    override suspend fun get(key: SecretKey): String? = if (key == SecretKey.TOMTOM_API_KEY) tomtom else null
    override suspend fun put(key: SecretKey, value: String?) = Unit
    override fun observeConfigured(): Flow<Set<SecretKey>> = flowOf(emptySet())
}
