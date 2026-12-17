package com.innova.drive.core.navigation

import android.content.Context
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SpeedCameraRepository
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The app-wide guidance session (phone and car screen show the same one). High-accuracy GPS runs only while a session
 * is active; it ends on [stop] or arrival. Reroutes use [NavigationRepository] at most as often as [NavigationEngine]
 * allows; a failed reroute keeps guiding on the old route.
 *
 * Speed cameras of the route ([SpeedCameraRepository.camerasAlong]) are loaded once per route / reroute and followed by
 * [CameraWatch]. Tunnel mode: without a usable fix the car is carried along the route ([DeadReckoning]; the car's own
 * speed from [SafetyController.state] when known) — display and guidance only, nothing flows back into safety.
 * Fix, tick, reroute and camera results are applied one at a time ([lock]).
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
    private val cameras: SpeedCameraRepository,
    private val safety: SafetyController,
) : NavigationSession {
    /** Routing preferences and voice default (Ayarlar › Navigasyon), always current. */
    private val prefs: StateFlow<AppSettings> = settings.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    private val _session = MutableStateFlow<NavSession?>(null)
    override val session: StateFlow<NavSession?> = _session.asStateFlow()
    override val recents: Flow<List<Destination>> = recentStore.items

    private val lock = Mutex()
    private var job: Job? = null
    private var engine: NavigationEngine? = null
    /** Reroute in flight; cancelled by a newer reroute, a new session and [stop]. */
    private var rerouteJob: Job? = null
    /** "Arrived" hold before guidance ends; cancelled by a new session and [stop]. */
    private var arrivalJob: Job? = null
    /** Dead-reckoning clock while guiding. */
    private var tickJob: Job? = null
    /** Camera download for the current route. */
    private var cameraJob: Job? = null
    private var reckoner: DeadReckoning? = null
    private var cameraWatch: CameraWatch? = null
    /** Camera phrases held back for one update because a turn instruction was spoken (TTS would cut one of them). */
    private val pendingPhrases = ArrayList<String>()

    override fun start(destination: Destination, route: Route) = start(destination, route, emptyList())

    override fun start(destination: Destination, route: Route, stops: List<Destination>) {
        job?.cancel()
        // A reroute or arrival hold of the previous session must never touch this one (before: a slow reroute of the
        // old route replaced the new route and engine; the old arrival hold could end the new guidance).
        rerouteJob?.cancel()
        rerouteJob = null
        arrivalJob?.cancel()
        arrivalJob = null
        tickJob?.cancel()
        val muted = _session.value?.muted ?: !prefs.value.navVoiceGuidance
        val e = NavigationEngine(route, time.nowMillis())
        engine = e
        reckoner = DeadReckoning(route)
        cameraWatch = null
        pendingPhrases.clear()
        _session.value = NavSession(destination, route, muted = muted, stops = stops)
        scope.launch { recentStore.add(destination) }
        if (!muted) route.instructions.firstOrNull()?.message?.let(voice::speak)
        loadCameras(route, carry = null)
        job = scope.launch {
            location.locationUpdates(intervalMs = 1_000, highAccuracy = true).collect { r ->
                val fix = (r as? DataResult.Success)?.data ?: return@collect
                lock.withLock { onFix(fix) }
            }
        }
        tickJob = scope.launch {
            while (true) {
                delay(TICK_MS)
                lock.withLock { onTick() }
            }
        }
    }

    private fun onFix(fix: LocationFix) {
        val eng = engine ?: return
        val now = time.nowMillis()
        val dr = reckoner
        val reliable = (fix.accuracyMeters ?: 0f) <= DeadReckoning.POOR_ACCURACY_M
        // A badly inaccurate fix (tunnel, urban canyon) is no fix while it can be bridged: never off-route / reroute.
        if (!reliable && dr != null && dr.canBridge) return
        val u = eng.update(fix.point, fix.accuracyMeters, fix.speedKmh, now)
        val cur = _session.value ?: return
        // On the route: the car is drawn on the line, pointing along it (no GPS jitter beside the road).
        val onRoute = u.progress.offRouteMeters <= SNAP_M && !u.progress.arrived
        val shown = if (onRoute) RouteGeometry.pointAt(eng.route, u.progress.alongMeters) else fix.point
        val speed = fix.speedKmh
        val heading = when {
            onRoute -> RouteGeometry.bearingAt(eng.route, u.progress.alongMeters + 5)
            speed != null && speed >= 5f && fix.bearingDegrees != null -> fix.bearingDegrees
            else -> cur.headingDegrees
        }
        if (reliable) dr?.onReliableFix(u.progress.alongMeters, speed, u.progress.offRouteMeters <= DeadReckoning.ON_ROUTE_M, now)
        // A stop counts as reached within 60 m; later reroutes no longer pass through it.
        val stops = cur.stops
        val reached = stops.firstOrNull()?.takeIf { it.location.distanceTo(fix.point) <= STOP_REACHED_M }
        if (reached != null && !cur.muted) voice.speak("Durağınıza ulaştınız")
        // Cameras are measured along the route: off it they mean nothing.
        val cams = if (u.progress.offRouteMeters <= NavigationEngine.OFF_ROUTE_MIN_M) cameraWatch?.update(u.progress.alongMeters, speed, now) else null
        _session.value = cur.copy(
            progress = u.progress, position = shown, headingDegrees = heading, speedKmh = speed,
            stops = if (reached != null) stops.drop(1) else stops,
            camera = cams?.ahead, averageSpeed = cams?.zone,
            deadReckoning = false, inTunnel = RouteGeometry.inTunnel(eng.route, u.progress.alongMeters),
        )
        speak(cur.muted, u.announcements, cams?.phrases.orEmpty())
        when {
            u.progress.arrived -> {
                if (!cur.muted) voice.speak("Hedefinize ulaştınız")
                _session.update { it?.copy(arrived = true, camera = null, averageSpeed = null) }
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

    /** No usable fix for a while: carry the car along the route ([DeadReckoning]). */
    private fun onTick() {
        val eng = engine ?: return
        val dr = reckoner ?: return
        val cur = _session.value ?: return
        if (cur.arrived) return
        val now = time.nowMillis()
        val carKmh = carSpeedKmh()
        val est = dr.tick(now, carKmh)
        if (est == null) {
            if (cur.deadReckoning) _session.value = cur.copy(deadReckoning = false)
            return
        }
        val u = eng.deadReckon(est.alongMeters, est.speedKmh, now)
        val along = u.progress.alongMeters
        val cams = cameraWatch?.update(along, est.speedKmh, now)
        _session.value = cur.copy(
            progress = u.progress,
            position = RouteGeometry.pointAt(eng.route, along),
            headingDegrees = RouteGeometry.bearingAt(eng.route, along + 5),
            // Only a measured speed is shown: the car's own, never the estimate.
            speedKmh = carKmh,
            camera = cams?.ahead, averageSpeed = cams?.zone,
            deadReckoning = true, inTunnel = RouteGeometry.inTunnel(eng.route, along),
        )
        speak(cur.muted, u.announcements, cams?.phrases.orEmpty())
    }

    /** Turn instructions first; camera phrases wait one update when a turn was spoken (each phrase flushes the last). */
    private fun speak(muted: Boolean, announcements: List<Announcement>, cameraPhrases: List<String>) {
        if (muted) {
            pendingPhrases.clear()
            return
        }
        val turns = announcements.mapNotNull { spokenText(it) }
        turns.forEach(voice::speak)
        pendingPhrases += cameraPhrases
        if (turns.isEmpty() && pendingPhrases.isNotEmpty()) {
            // Several due at once (rare): the latest is the one that matters.
            voice.speak(pendingPhrases.last())
            pendingPhrases.clear()
        }
    }

    /** The car's own speed (Android Auto), when a recent sample exists. Read only; never changes safety state. */
    private fun carSpeedKmh(): Float? {
        val st = safety.state.value
        if (!st.carConnected || !st.carSpeedAvailable) return null
        val age = st.diagnostics.carSpeedSampleAgeMs
        if (age != null && age > CAR_SPEED_MAX_AGE_MS) return null
        return st.lastCarSpeedKmh?.takeIf { it >= 0f }
    }

    /** Cameras along [route], once; a failed download keeps what the tile cache has. Applied only to that route. */
    private fun loadCameras(route: Route, carry: CameraWatch.Carry?) {
        cameraJob?.cancel()
        cameraJob = scope.launch {
            // Opt-in only (AppSettings.navSpeedCameras, off by default): no download, no badge, no speech when off.
            val list = if (!prefs.value.navSpeedCameras) emptyList() else when (val r = cameras.camerasAlong(route.path)) {
                is DataResult.Success -> r.data
                is DataResult.Error -> r.cached.orEmpty()
            }
            lock.withLock {
                if (engine?.route !== route) return@withLock
                cameraWatch = CameraWatch(list, carry)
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
            lock.withLock {
                // The session may have ended (stop / arrival) while the request ran: nothing to apply then.
                if (_session.value?.destination != destination) return@withLock
                when (r) {
                    is DataResult.Success -> {
                        val route = r.data.routes.firstOrNull()
                        if (route == null) {
                            _session.update { it?.copy(rerouting = false) }
                            return@withLock
                        }
                        val along = _session.value?.progress?.alongMeters ?: 0.0
                        val carry = cameraWatch?.carry(along)
                        engine = NavigationEngine(route, time.nowMillis())
                        reckoner = DeadReckoning(route)
                        cameraWatch = null
                        _session.update { it?.copy(route = route, rerouting = false, progress = null, camera = null, averageSpeed = null, deadReckoning = false, inTunnel = false) }
                        loadCameras(route, carry)
                        if (_session.value?.muted == false) voice.speak("Rota yeniden hesaplandı")
                    }
                    is DataResult.Error -> _session.update { it?.copy(rerouting = false) }
                }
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
        tickJob?.cancel()
        tickJob = null
        cameraJob?.cancel()
        cameraJob = null
        engine = null
        reckoner = null
        cameraWatch = null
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
        /** Dead-reckoning step. */
        const val TICK_MS = 1_000L
        /** A car speed sample older than this is not used for dead reckoning. */
        const val CAR_SPEED_MAX_AGE_MS = 5_000L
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
