package com.innova.drive.core.navigation

import android.content.Context
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteRequest
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.AppSettings
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The app-wide guidance session (phone and car screen show the same one). High-accuracy GPS runs only while a session
 * is active; it ends on [stop] or arrival. Reroutes use [NavigationRepository] at most as often as [NavigationEngine]
 * allows; a failed reroute keeps guiding on the old route.
 */
@Singleton
class NavigationSessionImpl @Inject constructor(
    private val location: LocationProvider,
    private val navigation: NavigationRepository,
    private val voice: VoiceGuide,
    private val time: TimeSource,
    @ApplicationScope private val scope: CoroutineScope,
    private val recentStore: RecentDestinations,
    settings: SettingsRepository,
) : NavigationSession {
    /** Routing preferences and voice default (Ayarlar › Navigasyon), always current. */
    private val prefs: StateFlow<AppSettings> = settings.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    private val _session = MutableStateFlow<NavSession?>(null)
    override val session: StateFlow<NavSession?> = _session.asStateFlow()
    override val recents: Flow<List<Destination>> = recentStore.items

    private var job: Job? = null
    private var engine: NavigationEngine? = null
    /** Reroute in flight; cancelled by a newer reroute, a new session and [stop]. */
    private var rerouteJob: Job? = null
    /** "Arrived" hold before guidance ends; cancelled by a new session and [stop]. */
    private var arrivalJob: Job? = null

    override fun start(destination: Destination, route: Route) = start(destination, route, emptyList())

    override fun start(destination: Destination, route: Route, stops: List<Destination>) {
        job?.cancel()
        // A reroute or arrival hold of the previous session must never touch this one (before: a slow reroute of the
        // old route replaced the new route and engine; the old arrival hold could end the new guidance).
        rerouteJob?.cancel()
        rerouteJob = null
        arrivalJob?.cancel()
        arrivalJob = null
        val muted = _session.value?.muted ?: !prefs.value.navVoiceGuidance
        val e = NavigationEngine(route, time.nowMillis())
        engine = e
        _session.value = NavSession(destination, route, muted = muted, stops = stops)
        scope.launch { recentStore.add(destination) }
        if (!muted) route.instructions.firstOrNull()?.message?.let(voice::speak)
        job = scope.launch {
            location.locationUpdates(intervalMs = 1_000, highAccuracy = true).collect { r ->
                val fix = (r as? DataResult.Success)?.data ?: return@collect
                val eng = engine ?: return@collect
                val u = eng.update(fix.point, fix.accuracyMeters, fix.speedKmh, time.nowMillis())
                val cur = _session.value ?: return@collect
                // On the route: the car is drawn on the line, pointing along it (no GPS jitter beside the road).
                val onRoute = u.progress.offRouteMeters <= SNAP_M && !u.progress.arrived
                val shown = if (onRoute) RouteGeometry.pointAt(eng.route, u.progress.alongMeters) else fix.point
                val speed = fix.speedKmh
                val heading = when {
                    onRoute -> RouteGeometry.bearingAt(eng.route, u.progress.alongMeters + 5)
                    speed != null && speed >= 5f && fix.bearingDegrees != null -> fix.bearingDegrees
                    else -> cur.headingDegrees
                }
                // A stop counts as reached within 60 m; later reroutes no longer pass through it.
                val stops = cur.stops
                val reached = stops.firstOrNull()?.takeIf { it.location.distanceTo(fix.point) <= STOP_REACHED_M }
                if (reached != null && !cur.muted) voice.speak("Durağa ulaştınız")
                _session.value = cur.copy(
                    progress = u.progress, position = shown, headingDegrees = heading, speedKmh = speed,
                    stops = if (reached != null) stops.drop(1) else stops,
                )
                if (!cur.muted) u.announcements.forEach { a -> spokenText(a)?.let(voice::speak) }
                when {
                    u.progress.arrived -> {
                        if (!cur.muted) voice.speak("Varış noktanıza ulaştınız")
                        _session.update { it?.copy(arrived = true) }
                        // Arrival stays on screen briefly, then guidance (and GPS) ends.
                        arrivalJob?.cancel()
                        arrivalJob = scope.launch {
                            delay(ARRIVED_HOLD_MS)
                            if (_session.value?.arrived == true) stop()
                        }
                        engine = null
                    }
                    u.rerouteNeeded -> reroute(cur.destination, fix.point, fix.bearingDegrees)
                }
            }
        }
    }

    private fun reroute(destination: Destination, from: GeoPoint, heading: Float?) {
        val cur = _session.value ?: return
        if (cur.rerouting) return
        _session.value = cur.copy(rerouting = true)
        rerouteJob?.cancel()
        rerouteJob = scope.launch {
            val stops = _session.value?.stops.orEmpty()
            val req = RouteRequest(from, destination.location, heading, alternatives = 0, waypoints = stops.map { it.location }).withPreferences(prefs.value)
            val r = navigation.calculate(req)
            // The session may have ended (stop / arrival) while the request ran: nothing to apply then.
            if (_session.value?.destination != destination) return@launch
            when (r) {
                is DataResult.Success -> {
                    val route = r.data.routes.firstOrNull()
                    if (route == null) {
                        _session.update { it?.copy(rerouting = false) }
                        return@launch
                    }
                    engine = NavigationEngine(route, time.nowMillis())
                    _session.update { it?.copy(route = route, rerouting = false, progress = null) }
                    if (_session.value?.muted == false) voice.speak("Rota yeniden hesaplandı")
                }
                is DataResult.Error -> _session.update { it?.copy(rerouting = false) }
            }
        }
    }

    override fun addStop(stop: Destination) {
        val cur = _session.value ?: return
        _session.value = cur.copy(stops = cur.stops + stop)
        val from = cur.position ?: return
        forceReroute(cur.destination, from, cur.headingDegrees)
    }

    override fun removeStop(index: Int) {
        val cur = _session.value ?: return
        if (index !in cur.stops.indices) return
        _session.value = cur.copy(stops = cur.stops.filterIndexed { i, _ -> i != index })
        val from = cur.position ?: return
        forceReroute(cur.destination, from, cur.headingDegrees)
    }

    /** New route through the current stops now (user changed them), even while a reroute is pending. */
    private fun forceReroute(destination: Destination, from: GeoPoint, heading: Float?) {
        _session.update { it?.copy(rerouting = false) }
        reroute(destination, from, heading)
    }

    override fun stop() {
        job?.cancel()
        job = null
        rerouteJob?.cancel()
        rerouteJob = null
        arrivalJob?.cancel()
        arrivalJob = null
        engine = null
        _session.value = null
        voice.stop()
    }

    override fun setMuted(muted: Boolean) {
        _session.update { it?.copy(muted = muted) }
        if (muted) voice.stop()
    }

    companion object {
        const val ARRIVED_HOLD_MS = 20_000L
        /** Within this distance of the route line the car is drawn on the line. */
        const val SNAP_M = 25.0
        const val STOP_REACHED_M = 60.0
    }
}

/** Last navigated destinations (max 8), in an app-private file. */
@Singleton
class RecentDestinations @Inject constructor(@ApplicationContext context: Context) {
    @Serializable
    private data class Item(val name: String, val lat: Double, val lon: Double, val address: String? = null)

    private val file = File(context.filesDir, "innova-nav-recents.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Item.serializer())
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<Destination>> = _items.asStateFlow()

    private fun load(): List<Destination> = runCatching {
        if (!file.exists()) emptyList() else json.decodeFromString(serializer, file.readText()).mapNotNull { i ->
            runCatching { Destination(i.name, GeoPoint(i.lat, i.lon), i.address) }.getOrNull()
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun add(d: Destination) {
        val list = (listOf(d) + _items.value.filterNot { it.location.distanceTo(d.location) < 50.0 }).take(MAX)
        _items.value = list
        runCatching {
            file.writeText(json.encodeToString(serializer, list.map { Item(it.name, it.location.latitude, it.location.longitude, it.address) }))
        }
    }

    companion object {
        const val MAX = 8
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NavigationSessionModule {
    @Binds @Singleton abstract fun session(impl: NavigationSessionImpl): NavigationSession
    @Binds abstract fun voice(impl: AndroidVoiceGuide): VoiceGuide
}
