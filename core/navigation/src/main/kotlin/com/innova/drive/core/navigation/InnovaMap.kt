package com.innova.drive.core.navigation

import android.animation.ValueAnimator
import android.content.Context
import android.os.SystemClock
import android.view.animation.LinearInterpolator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import com.innova.drive.core.common.SurfaceGestures
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import kotlin.math.cos
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** What the map shows; everything comes from real state (no demo routes). */
data class MapModel(
    val here: GeoPoint?,
    val headingDegrees: Float?,
    val routes: List<Route> = emptyList(),
    val selected: Int = 0,
    val destination: GeoPoint? = null,
    /** True during guidance: camera follows the car, tilted and rotated with the heading. */
    val follow: Boolean = false,
    /** Parts of the map covered by panels (fractions of width/height) so routes are framed in the free area. */
    val insets: MapInsets = MapInsets.PHONE,
    /** Guidance only: distance driven along the selected route (the driven part is drawn grey). */
    val progressMeters: Double? = null,
    /** Guidance only: the next maneuver, drawn as a white arrow on the junction. */
    val nextManeuver: RouteInstruction? = null,
    val distanceToNextMeters: Double? = null,
    val speedKmh: Float? = null,
    /** Night palette (default) or TomTom's light driving style. */
    val dark: Boolean = true,
    /** Extrude buildings that have a real height in the tiles. */
    val buildings3d: Boolean = true,
    /** A recorded trip path (trip history); framed when there is no route. */
    val track: List<GeoPoint> = emptyList(),
    /** Stops on the selected route (numbered markers). */
    val stops: List<GeoPoint> = emptyList(),
)

data class MapInsets(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    companion object {
        /** Phone: top bar + bottom panel. */
        val PHONE = MapInsets(0.10f, 0.16f, 0.10f, 0.45f)
        /** Car / split screen: the map has its own area beside the panel. */
        val PANEL_BESIDE = MapInsets(0.08f, 0.12f, 0.08f, 0.12f)
    }
}

/** INNOVA navigation palette (docs/NAVIGATION.md › Design). */
object MapPalette {
    val canvas = Color(0xFF11141A)
    val land = Color(0xFF161A21)
    val water = Color(0xFF15263A)
    val building = Color(0xFF232933)
    val building3d = Color(0xFF2B3340)
    /** 3D buildings in the night style: low blocks dark, towers lighter (reads as depth, not as a flat slab). */
    val building3dLow = Color(0xFF262D39)
    val building3dMid = Color(0xFF2F3847)
    val building3dHigh = Color(0xFF3B4658)
    val building3dTower = Color(0xFF4A586E)
    val roadMinor = Color(0xFF2A303A)
    val roadMajor = Color(0xFF384150)
    val roadMotorway = Color(0xFF4A5566)
    val casing = Color(0xFF0B0D11)
    val label = Color(0xFFC9CED6)
    /** Selected route: INNOVA blue; traffic recolours parts of it. */
    val route = Color(0xFF3D8BFF)
    val routeCasing = Color(0xFF0E2E66)
    val travelled = Color(0xFF5A6372)
    val trafficSlow = Color(0xFFFFB020)
    val trafficQueue = Color(0xFFFF6A3D)
    val trafficStop = Color(0xFFE5383B)
    val alternative = Color(0xFF6B7585)
    val alternativeCasing = Color(0xFF262C36)
    val maneuver = Color(0xFFFFFFFF)
    val destination = Color(0xFFFF4D6D)
    val start = Color(0xFFFFFFFF)
    val puck = Color(0xFF3D8BFF)
}

/**
 * TomTom Orbis Maps Assets styles (MapLibre spec) incl. live traffic flow + incidents. Documented form: path ends in
 * `style.json`, `apiVersion=1`, map `basic_street-dark` / `basic_street-light`. The key is added by the HTTP client.
 */
const val TOMTOM_STYLE_URL = "https://api.tomtom.com/maps/orbis/assets/styles/0.*/style.json?apiVersion=1" +
    "&map=basic_street-dark&trafficFlow=flow_relative-dark&trafficIncidents=incidents_dark"
const val TOMTOM_STYLE_URL_LIGHT = "https://api.tomtom.com/maps/orbis/assets/styles/0.*/style.json?apiVersion=1" +
    "&map=basic_street-light&trafficFlow=flow_relative-light&trafficIncidents=incidents_light"

/**
 * MapLibre setup. The app registers the TomTom map HTTP client (key header + monthly tile budget) at start with
 * [install]; MapLibre itself is initialised lazily when the first map is created.
 */
object InnovaMapSetup {
    @Volatile private var http: (() -> OkHttpClient)? = null
    @Volatile private var keyRefresher: (suspend () -> Boolean)? = null
    @Volatile private var done = false

    /**
     * Cheap; call from Application.onCreate. [refreshKey] loads the TomTom key into the map HTTP client; it runs before
     * every style load, so a key entered or replaced in Ayarlar works without restarting the app.
     */
    fun install(provider: () -> OkHttpClient, refreshKey: (suspend () -> Boolean)? = null) {
        http = provider
        keyRefresher = refreshKey
    }

    /** True when a key is available to the map client (or nothing to refresh, e.g. tests). */
    suspend fun refreshKey(): Boolean = runCatching { keyRefresher?.invoke() ?: true }.getOrDefault(false)

    fun ensure(context: Context) {
        if (done) return
        synchronized(this) {
            if (done) return
            MapLibre.getInstance(context.applicationContext)
            http?.invoke()?.let { HttpRequestUtil.setOkHttpClient(it) }
            done = true
        }
    }
}

/**
 * The navigation map: MapLibre Native rendering TomTom Orbis vector tiles in the INNOVA palette, with a road-like route
 * (casing, traffic colours, driven part grey, direction chevrons), a white maneuver arrow on the next junction, 3D
 * buildings where the tiles carry heights, and a car marker that glides between GPS fixes.
 *
 * Performance: the style loads once per view; GeoJSON sources change only when their own data changes (routes on a new
 * route, the gradient every ≥ 20 m, the marker per animation frame as one point). During guidance the camera is moved
 * per frame by one animator (no stacked camera animations); a pan/zoom by the user pauses following for 15 s and shows
 * "recenter". Outside guidance the camera frames the route only when the route changes, so it never fights the user.
 * [textureMode] is needed inside the car VirtualDisplay; the phone uses the faster SurfaceView.
 */
@Composable
fun InnovaMap(
    model: MapModel,
    onLongPress: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
    onError: (() -> Unit)? = null,
    textureMode: Boolean = true,
    maxFps: Int = 60,
    /** Car screen: take Android Auto drags/pinches directly ([SurfaceGestures]); drags only when [capturesScroll]. */
    carSurfaceGestures: Boolean = false,
    capturesScroll: Boolean = false,
    /** Car: floating cards cover the bottom of the map — keep the recenter button above [MapModel.insets] bottom. */
    recenterAboveInsets: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentLongPress by rememberUpdatedState(onLongPress)
    val currentError by rememberUpdatedState(onError)
    val currentModel by rememberUpdatedState(model)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var loadedDark by remember { mutableStateOf<Boolean?>(null) }
    /** Style load attempt counter: bumping it reloads the style (retry). */
    var loadToken by remember { mutableStateOf(0) }
    var failures by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val follower = remember { CameraFollower() }
    val mapView = remember {
        InnovaMapSetup.ensure(context)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(textureMode)
            // While the style loads the view shows the map canvas colour, not MapLibre's light default.
            .foregroundLoadColor(MapPalette.canvas.toArgb())
        MapView(context, options).also {
            it.onCreate(null)
            runCatching { it.setMaximumFps(maxFps) }
        }
    }
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        // Already started (e.g. composed into a running Presentation): bring the view up to the current state.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        val failListener = MapView.OnDidFailLoadingMapListener {
            // Light style failing falls back to dark; otherwise retried twice (key just entered, network hiccup)
            // before the error state with "Tekrar dene".
            failures += 1
            when {
                loadedDark == false -> { loadedDark = true; loadToken += 1 }
                failures <= AUTO_RETRIES -> loadToken += 1
                else -> { failed = true; currentError?.invoke() }
            }
        }
        mapView.addOnDidFailLoadingMapListener(failListener)
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isRotateGesturesEnabled = true
            m.uiSettings.isTiltGesturesEnabled = true
            m.addOnMapLongClickListener { p -> currentLongPress(GeoPoint(p.latitude, p.longitude)); true }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) follower.userMoved()
            }
            loadedDark = currentModel.dark
        }
        onDispose {
            follower.stop()
            lifecycle.removeObserver(observer)
            mapView.removeOnDidFailLoadingMapListener(failListener)
            style = null
            map = null
            runCatching { mapView.onPause() }
            runCatching { mapView.onStop() }
            runCatching { mapView.onDestroy() }
        }
    }
    // Day/night switch: reload the style only when the mode really changes.
    LaunchedEffect(map, model.dark) {
        val cur = loadedDark ?: return@LaunchedEffect
        if (cur != model.dark) {
            loadedDark = model.dark
            loadToken += 1
        }
    }
    // Style load: key first (the map HTTP client needs it), then the style; again on every retry / theme change.
    LaunchedEffect(map, loadToken) {
        val m = map ?: return@LaunchedEffect
        val dark = loadedDark ?: currentModel.dark
        if (loadToken > 0) kotlinx.coroutines.delay(if (failures == 0) 0L else RETRY_DELAY_MS * failures)
        InnovaMapSetup.refreshKey()
        style = null
        failed = false
        runCatching { loadStyle(context, m, dark) { s -> style = s; failures = 0 } }
    }
    // Guidance: POI icons, house numbers and jam pills step back; street names stay.
    LaunchedEffect(style, model.follow) {
        val s = style ?: return@LaunchedEffect
        runCatching { setGuidanceDeclutter(s, model.follow) }
    }
    LaunchedEffect(style, model.buildings3d) {
        val s = style ?: return@LaunchedEffect
        runCatching { setBuildings3d(s, model.buildings3d) }
    }
    // Route geometry: only when the routes or the selection change.
    LaunchedEffect(style, model.routes, model.selected) {
        val s = style ?: return@LaunchedEffect
        runCatching { updateRoutes(s, model) }
    }
    // Traffic colours + driven part: re-evaluated every 20 m of progress, not every frame.
    val progressStep = model.progressMeters?.let { (it / 20).toInt() } ?: -1
    LaunchedEffect(style, model.routes, model.selected, progressStep) {
        val s = style ?: return@LaunchedEffect
        runCatching { updateRouteGradient(s, model) }
    }
    LaunchedEffect(style, model.track) {
        val s = style ?: return@LaunchedEffect
        runCatching {
            val f = if (model.track.size >= 2) Feature.fromGeometry(LineString.fromLngLats(model.track.map(::point))) else null
            s.getSourceAs<GeoJsonSource>(SRC_TRACK)?.setGeoJson(f?.let { FeatureCollection.fromFeatures(listOf(it)) } ?: FeatureCollection.fromFeatures(emptyList()))
        }
    }
    LaunchedEffect(map, style, model.track, model.insets) {
        val m = map ?: return@LaunchedEffect
        if (style == null || model.follow || model.routes.isNotEmpty() || model.track.size < 2) return@LaunchedEffect
        runCatching { frameTrack(m, model) }
    }
    LaunchedEffect(style, model.destination, model.routes, model.selected, model.follow, model.stops, model.track) {
        val s = style ?: return@LaunchedEffect
        runCatching { updatePoints(s, model) }
    }
    val maneuverKey = model.nextManeuver?.takeIf { (model.distanceToNextMeters ?: Double.MAX_VALUE) <= MANEUVER_ARROW_M }?.routeOffsetMeters
    LaunchedEffect(style, maneuverKey, model.routes, model.selected) {
        val s = style ?: return@LaunchedEffect
        runCatching { updateManeuverArrow(s, model.routes.getOrNull(model.selected), maneuverKey) }
    }
    // Car marker + follow camera: one animator per view.
    LaunchedEffect(map, style) {
        val m = map ?: return@LaunchedEffect
        val s = style ?: return@LaunchedEffect
        follower.attach(m, s)
    }
    LaunchedEffect(map, style, model.here, model.headingDegrees, model.follow, model.speedKmh, model.distanceToNextMeters, model.insets) {
        follower.target(model)
    }
    // Outside guidance: frame the route once per route; centre on the car once when there is nothing else.
    LaunchedEffect(map, style, model.follow, model.routes, model.selected, model.insets) {
        val m = map ?: return@LaunchedEffect
        if (style == null || model.follow) return@LaunchedEffect
        runCatching { frameOnce(m, model) }
    }
    LaunchedEffect(map, style, model.follow, model.routes.isEmpty(), model.here != null) {
        val m = map ?: return@LaunchedEffect
        if (style == null || model.follow || model.routes.isNotEmpty() || model.track.size >= 2) return@LaunchedEffect
        val here = model.here ?: return@LaunchedEffect
        runCatching {
            m.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(here.latitude, here.longitude)).zoom(14.5).tilt(0.0).bearing(0.0).build()), 600)
        }
    }
    val bounds = remember { FloatArray(4) }
    val currentCaptures by rememberUpdatedState(capturesScroll)
    if (carSurfaceGestures) {
        DisposableEffect(map) {
            val m = map
            val target = m?.let {
                object : SurfaceGestures.Target {
                    override val capturesScroll: Boolean get() = currentCaptures
                    override fun contains(x: Float, y: Float) = x >= bounds[0] && y >= bounds[1] && x < bounds[2] && y < bounds[3]
                    override fun scrollBy(dx: Float, dy: Float) {
                        follower.userMoved()
                        runCatching { it.scrollBy(dx, dy) }
                    }
                    override fun fling(velocityX: Float, velocityY: Float) {
                        follower.userMoved()
                        runCatching { it.scrollBy(velocityX * 0.12f, velocityY * 0.12f, 350) }
                    }
                    override fun scaleBy(factor: Float, x: Float, y: Float) {
                        if (factor <= 0f) return
                        follower.userMoved()
                        val amount = Math.log(factor.toDouble()) / Math.log(2.0)
                        val focus = if (x >= 0 && y >= 0) android.graphics.Point((x - bounds[0]).toInt(), (y - bounds[1]).toInt()) else null
                        runCatching {
                            it.moveCamera(if (focus != null) CameraUpdateFactory.zoomBy(amount, focus) else CameraUpdateFactory.zoomBy(amount))
                        }
                    }
                }
            }
            target?.let(SurfaceGestures::register)
            onDispose { target?.let(SurfaceGestures::unregister) }
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.onGloballyPositioned { c ->
        val r = c.boundsInWindow()
        bounds[0] = r.left; bounds[1] = r.top; bounds[2] = r.right; bounds[3] = r.bottom
    }) {
        val recenterBottom = if (recenterAboveInsets) maxHeight * model.insets.bottom.coerceIn(0f, 0.6f) + 4.dp else 0.dp
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize().testTag("innova_map"))
        if (failed) {
            Box(Modifier.fillMaxSize().background(MapPalette.canvas).testTag("map_failed"), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.Text(stringResource(R.string.nav_map_failed), color = MapPalette.label)
                    androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                    Box(
                        Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .background(MapPalette.route)
                            .clickable { failures = 0; loadToken += 1 }
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                            .testTag("map_retry"),
                    ) { androidx.compose.material3.Text(stringResource(R.string.nav_map_retry), color = Color.White) }
                }
            }
        }
        if (model.follow && follower.paused) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 12.dp + recenterBottom)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color(0xE6141820))
                    .clickable { follower.resume() }
                    .testTag("map_recenter"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Navigation, stringResource(R.string.nav_recenter), tint = MapPalette.puck, modifier = Modifier.size(28.dp))
            }
        }
    }
}

private const val SRC_ROUTES = "innova-routes"
private const val SRC_POINTS = "innova-points"
private const val SRC_PUCK = "innova-puck"
private const val SRC_MANEUVER = "innova-maneuver"
private const val SRC_MANEUVER_HEAD = "innova-maneuver-head"
private const val SRC_TRACK = "innova-track"
private const val IMG_PUCK = "innova-puck"
private const val IMG_DOT = "innova-dot"
private const val IMG_CHEVRON = "innova-chevron"
private const val IMG_HEAD = "innova-arrow-head"
private const val IMG_PIN = "innova-pin"
private const val LAYER_ROUTE = "innova-route"
private const val LAYER_BUILDINGS = "innova-buildings-3d"
private const val AUTO_RETRIES = 2
private const val RETRY_DELAY_MS = 2_000L
/** The junction arrow appears this far before the maneuver. */
private const val MANEUVER_ARROW_M = 800.0
private const val ARROW_BEFORE_M = 45.0
private const val ARROW_AFTER_M = 30.0

private fun loadStyle(context: Context, m: MapLibreMap, dark: Boolean, onLoaded: (Style) -> Unit) {
    m.setStyle(Style.Builder().fromUri(if (dark) TOMTOM_STYLE_URL else TOMTOM_STYLE_URL_LIGHT)) { s ->
        if (dark) runCatching { restyle(s) }
        runCatching { setLight(s, dark) }
        runCatching { addImages(context, s) }
        runCatching { addOverlay(s) }
        onLoaded(s)
    }
}

/** Recolours TomTom base layers (not traffic) to the INNOVA palette, by source-layer. */
private fun restyle(style: Style) {
    val roadColor = Expression.match(
        Expression.get("category"), Expression.color(MapPalette.roadMinor.toArgb()),
        Expression.stop("motorway", Expression.color(MapPalette.roadMotorway.toArgb())),
        Expression.stop("motorway_link", Expression.color(MapPalette.roadMotorway.toArgb())),
        Expression.stop("trunk", Expression.color(MapPalette.roadMajor.toArgb())),
        Expression.stop("trunk_link", Expression.color(MapPalette.roadMajor.toArgb())),
        Expression.stop("primary", Expression.color(MapPalette.roadMajor.toArgb())),
        Expression.stop("primary_link", Expression.color(MapPalette.roadMajor.toArgb())),
        Expression.stop("secondary", Expression.color(MapPalette.roadMajor.toArgb())),
    )
    for (layer in style.layers) {
        runCatching { restyleLayer(layer, roadColor) }
    }
}

private fun restyleLayer(layer: Layer, roadColor: Expression) {
    when (layer) {
        is BackgroundLayer -> layer.setProperties(PropertyFactory.backgroundColor(MapPalette.canvas.toArgb()))
        is FillLayer -> when (layer.sourceLayer) {
            "water" -> layer.setProperties(PropertyFactory.fillColor(MapPalette.water.toArgb()))
            // The style's drop shadow and underground footprints keep their own (darker) colours.
            "buildings" -> if (!isBuildingShadow(layer.id)) layer.setProperties(PropertyFactory.fillColor(MapPalette.building.toArgb()))
            "land_use", "land_cover", "earth_cover", "built_up_areas" -> layer.setProperties(PropertyFactory.fillColor(MapPalette.land.toArgb()))
        }
        is FillExtrusionLayer -> layer.setProperties(PropertyFactory.fillExtrusionColor(buildingHeightColor()))
        is LineLayer -> if (layer.sourceLayer == "roads") {
            val id = layer.id.lowercase()
            if ("outline" in id || "casing" in id || "border" in id) {
                layer.setProperties(PropertyFactory.lineColor(MapPalette.casing.toArgb()))
            } else {
                layer.setProperties(PropertyFactory.lineColor(roadColor))
            }
        } else if (layer.sourceLayer == "water_lines") {
            layer.setProperties(PropertyFactory.lineColor(MapPalette.water.toArgb()))
        }
        is SymbolLayer -> if (layer.sourceLayer in setOf("roads", "places", "water_lines", "carto_labels")) {
            layer.setProperties(
                PropertyFactory.textColor(MapPalette.label.toArgb()),
                PropertyFactory.textHaloColor(MapPalette.canvas.toArgb()),
                PropertyFactory.textHaloWidth(1.2f),
            )
        }
    }
}

/**
 * 3D buildings: TomTom's own extrusion layers when the style has them; otherwise one extrusion over the building
 * footprints that carry a height attribute (footprints without a height stay flat — no invented heights).
 */
private fun setBuildings3d(style: Style, on: Boolean) {
    val vis = PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE)
    val own = style.layers.filterIsInstance<FillExtrusionLayer>()
    if (own.isNotEmpty()) {
        own.forEach { layer ->
            // TomTom ships "3D - Building" switched off twice: visibility none AND a literal `false` inside its "all"
            // filter (verified on the Orbis style, 2026-12-16). Visibility alone never draws a building.
            if (on) runCatching { layer.setFilter(buildings3dFilter()) }
            layer.setProperties(vis, *BUILDING_LOOK)
        }
        return
    }
    style.getLayer(LAYER_BUILDINGS)?.let { it.setProperties(vis); return }
    if (!on) return
    val footprints = style.layers.filterIsInstance<FillLayer>().firstOrNull { "building" in it.sourceLayer.lowercase() } ?: return
    val height = Expression.coalesce(
        Expression.toNumber(Expression.get("height")),
        Expression.toNumber(Expression.get("render_height")),
        Expression.toNumber(Expression.get("building_height")),
        Expression.literal(0),
    )
    val base = Expression.coalesce(
        Expression.toNumber(Expression.get("min_height")),
        Expression.toNumber(Expression.get("render_min_height")),
        Expression.literal(0),
    )
    val layer = FillExtrusionLayer(LAYER_BUILDINGS, footprints.sourceId)
        .withSourceLayer(footprints.sourceLayer)
        .withFilter(Expression.any(Expression.has("height"), Expression.has("render_height"), Expression.has("building_height")))
        .withProperties(
            PropertyFactory.fillExtrusionColor(buildingHeightColor()),
            PropertyFactory.fillExtrusionHeight(height),
            PropertyFactory.fillExtrusionBase(base),
            *BUILDING_LOOK,
        )
    layer.minZoom = 15f
    val below = style.getLayer("innova-route-alt-casing")?.id
    if (below != null) style.addLayerBelow(layer, below) else style.addLayer(layer)
}

/** Shading shared by every extrusion: nearly opaque, darker at the base (reads as volume in both themes). */
private val BUILDING_LOOK = arrayOf(
    PropertyFactory.fillExtrusionOpacity(0.92f),
    PropertyFactory.fillExtrusionVerticalGradient(true),
)

internal fun isBuildingShadow(layerId: String): Boolean = layerId.lowercase().let { "shadow" in it || "underground" in it }

/** Night building colour by height: low blocks recede, towers catch more light. */
private fun buildingHeightColor(): Expression = Expression.interpolate(
    Expression.linear(),
    Expression.coalesce(Expression.toNumber(Expression.get("height")), Expression.literal(4)),
    Expression.stop(0, Expression.color(MapPalette.building3dLow.toArgb())),
    Expression.stop(20, Expression.color(MapPalette.building3dMid.toArgb())),
    Expression.stop(60, Expression.color(MapPalette.building3dHigh.toArgb())),
    Expression.stop(150, Expression.color(MapPalette.building3dTower.toArgb())),
)

/** Soft key light from the upper left of the screen so extruded walls get distinct shades (no shadows, no cost). */
private fun setLight(style: Style, dark: Boolean) {
    val light = style.light ?: return
    light.anchor = Property.ANCHOR_VIEWPORT
    light.setColor(android.graphics.Color.WHITE)
    light.intensity = if (dark) 0.4f else 0.3f
    light.position = org.maplibre.android.style.light.Position(1.2f, 200f, 40f)
}

/**
 * Layers hidden while guiding so the route, the junction arrow and street names carry the map: POI icons, house
 * numbers, neighbourhood names and TomTom's jam pills (the route itself is coloured by traffic). Matched by source
 * layer first, then by the ids of the Orbis style (verified 2026-12-16). Pure.
 */
internal fun hiddenWhileGuiding(id: String, sourceLayer: String?): Boolean {
    val l = id.lowercase()
    return sourceLayer == "poi" || sourceLayer == "address_points" ||
        (sourceLayer == "places" && "neighbourhood" in l) ||
        ("trafficincidents" in l && "jam" in l && "marker" in l)
}

private fun setGuidanceDeclutter(style: Style, guiding: Boolean) {
    val vis = PropertyFactory.visibility(if (guiding) Property.NONE else Property.VISIBLE)
    for (layer in style.layers) {
        if (layer !is SymbolLayer) continue
        val sourceLayer = runCatching { layer.sourceLayer }.getOrNull()
        if (hiddenWhileGuiding(layer.id, sourceLayer)) runCatching { layer.setProperties(vis) }
    }
}

/**
 * Filter for TomTom's "3D - Building" layer with its literal `false` switch removed. Same conditions the style ships
 * (verified 2026-12-16): above-ground buildings, not split into parts, not marked as non-extruded.
 */
internal fun buildings3dFilter(): Expression = Expression.all(
    Expression.neq(Expression.get("underground"), Expression.literal(true)),
    Expression.neq(Expression.get("has_part"), Expression.literal(true)),
    Expression.neq(Expression.get("extrude"), Expression.literal(false)),
)

private fun addImages(context: Context, style: Style) {
    val d = context.resources.displayMetrics.density
    style.addImage(IMG_PUCK, MapIcons.puck(d))
    style.addImage(IMG_DOT, MapIcons.dot(d))
    style.addImage(IMG_CHEVRON, MapIcons.chevron(d))
    style.addImage(IMG_HEAD, MapIcons.arrowHead(d))
    style.addImage(IMG_PIN, MapIcons.pin(d))
}

private fun widthByZoom(z10: Float, z14: Float, z18: Float): Expression = Expression.interpolate(
    Expression.exponential(1.5f), Expression.zoom(),
    Expression.stop(10, z10), Expression.stop(14, z14), Expression.stop(18, z18),
)

/** Route (alternatives, casing, gradient line, chevrons), maneuver arrow, destination/start, car marker. */
private fun addOverlay(style: Style) {
    style.addSource(GeoJsonSource(SRC_ROUTES, FeatureCollection.fromFeatures(emptyList()), GeoJsonOptions().withLineMetrics(true)))
    style.addSource(GeoJsonSource(SRC_POINTS, FeatureCollection.fromFeatures(emptyList())))
    style.addSource(GeoJsonSource(SRC_PUCK, FeatureCollection.fromFeatures(emptyList())))
    style.addSource(GeoJsonSource(SRC_MANEUVER, FeatureCollection.fromFeatures(emptyList())))
    style.addSource(GeoJsonSource(SRC_MANEUVER_HEAD, FeatureCollection.fromFeatures(emptyList())))
    style.addSource(GeoJsonSource(SRC_TRACK, FeatureCollection.fromFeatures(emptyList())))
    val layers = style.layers
    // Route above every road, bridge and traffic-flow line but under the 3D buildings and labels. (The first symbol
    // layer of the Orbis style is a road-arrow layer far below the traffic lines, which then covered the route.)
    val buildings = layers.firstOrNull { it is FillExtrusionLayer }?.id
    val anchor = buildings ?: layers.getOrNull(layers.indexOfLast { it is LineLayer || it is FillLayer } + 1)?.id
    val round = arrayOf(PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
    val notSelected = Expression.eq(Expression.get("selected"), false)
    val selected = Expression.eq(Expression.get("selected"), true)
    val under = listOf(
        LineLayer("innova-track-casing", SRC_TRACK).withProperties(
            PropertyFactory.lineColor(MapPalette.routeCasing.toArgb()), PropertyFactory.lineWidth(widthByZoom(5f, 9f, 20f)), *round,
        ),
        LineLayer("innova-track", SRC_TRACK).withProperties(
            PropertyFactory.lineColor(MapPalette.route.toArgb()), PropertyFactory.lineWidth(widthByZoom(3f, 6f, 14f)), *round,
        ),
        LineLayer("innova-route-alt-casing", SRC_ROUTES).withFilter(notSelected).withProperties(
            PropertyFactory.lineColor(MapPalette.alternativeCasing.toArgb()), PropertyFactory.lineWidth(widthByZoom(5f, 10f, 22f)), *round,
        ),
        LineLayer("innova-route-alt", SRC_ROUTES).withFilter(notSelected).withProperties(
            PropertyFactory.lineColor(MapPalette.alternative.toArgb()), PropertyFactory.lineWidth(widthByZoom(3f, 7f, 16f)), *round,
        ),
        LineLayer("innova-route-casing", SRC_ROUTES).withFilter(selected).withProperties(
            PropertyFactory.lineColor(MapPalette.routeCasing.toArgb()), PropertyFactory.lineWidth(widthByZoom(8f, 15f, 34f)), *round,
        ),
        LineLayer(LAYER_ROUTE, SRC_ROUTES).withFilter(selected).withProperties(
            PropertyFactory.lineColor(MapPalette.route.toArgb()),
            PropertyFactory.lineGradient(Expression.interpolate(Expression.linear(), Expression.lineProgress(), Expression.stop(0, Expression.color(MapPalette.route.toArgb())), Expression.stop(1, Expression.color(MapPalette.route.toArgb())))),
            PropertyFactory.lineWidth(widthByZoom(5f, 10f, 26f)), *round,
        ),
        SymbolLayer("innova-route-chevrons", SRC_ROUTES).withFilter(selected).withProperties(
            PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            PropertyFactory.symbolSpacing(90f),
            PropertyFactory.iconImage(IMG_CHEVRON),
            PropertyFactory.iconSize(widthByZoom(0.35f, 0.55f, 1.1f)),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconOpacity(0.85f),
        ).also { it.minZoom = 13.5f },
    )
    for (l in under) if (anchor != null) style.addLayerBelow(l, anchor) else style.addLayer(l)
    // Junction arrow above the buildings: a tall corner building must never hide the turn.
    val arrowCasing = LineLayer("innova-maneuver-casing", SRC_MANEUVER).withProperties(
        PropertyFactory.lineColor(MapPalette.routeCasing.toArgb()), PropertyFactory.lineWidth(widthByZoom(7f, 13f, 30f)), *round,
    )
    val arrow = LineLayer("innova-maneuver", SRC_MANEUVER).withProperties(
        PropertyFactory.lineColor(MapPalette.maneuver.toArgb()), PropertyFactory.lineWidth(widthByZoom(4f, 8f, 20f)), *round,
    )
    if (buildings != null) {
        style.addLayerAbove(arrowCasing, buildings)
        style.addLayerAbove(arrow, arrowCasing.id)
    } else {
        for (l in listOf(arrowCasing, arrow)) if (anchor != null) style.addLayerBelow(l, anchor) else style.addLayer(l)
    }
    // Above the labels: the arrow head, the destination/start markers and the car.
    style.addLayer(
        SymbolLayer("innova-maneuver-head", SRC_MANEUVER_HEAD).withProperties(
            PropertyFactory.iconImage(IMG_HEAD),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconSize(widthByZoom(0.5f, 0.75f, 1.6f)),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
        ),
    )
    style.addLayer(
        CircleLayer("innova-stop", SRC_POINTS).withFilter(Expression.eq(Expression.get("kind"), "stop")).withProperties(
            PropertyFactory.circleRadius(9f),
            PropertyFactory.circleColor(MapPalette.trafficSlow.toArgb()),
            PropertyFactory.circleStrokeColor(Color.White.toArgb()),
            PropertyFactory.circleStrokeWidth(3f),
        ),
    )
    style.addLayer(
        CircleLayer("innova-start", SRC_POINTS).withFilter(Expression.eq(Expression.get("kind"), "start")).withProperties(
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleColor(MapPalette.start.toArgb()),
            PropertyFactory.circleStrokeColor(MapPalette.routeCasing.toArgb()),
            PropertyFactory.circleStrokeWidth(3f),
        ),
    )
    style.addLayer(
        SymbolLayer("innova-destination", SRC_POINTS).withFilter(Expression.eq(Expression.get("kind"), "destination")).withProperties(
            PropertyFactory.iconImage(IMG_PIN),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
    style.addLayer(
        SymbolLayer("innova-puck", SRC_PUCK).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
        ),
    )
}

private fun point(p: GeoPoint): Point = Point.fromLngLat(p.longitude, p.latitude)

private fun updateRoutes(style: Style, model: MapModel) {
    val routes = model.routes.mapIndexed { i, r ->
        Feature.fromGeometry(LineString.fromLngLats(r.path.map(::point))).also { it.addBooleanProperty("selected", i == model.selected) }
    }.sortedBy { it.getBooleanProperty("selected") } // selected drawn last
    style.getSourceAs<GeoJsonSource>(SRC_ROUTES)?.setGeoJson(FeatureCollection.fromFeatures(routes))
}

/** line-gradient over the selected route: driven part grey, then traffic colours on the INNOVA blue. */
private fun updateRouteGradient(style: Style, model: MapModel) {
    val layer = style.getLayerAs<LineLayer>(LAYER_ROUTE) ?: return
    val r = model.routes.getOrNull(model.selected) ?: return
    layer.setProperties(PropertyFactory.lineGradient(RouteColors.gradient(r, model.progressMeters)))
}

private fun updatePoints(style: Style, model: MapModel) {
    val points = buildList {
        model.routes.getOrNull(model.selected)?.path?.firstOrNull()?.takeIf { !model.follow }?.let {
            add(Feature.fromGeometry(point(it)).also { f -> f.addStringProperty("kind", "start") })
        }
        model.destination?.let { add(Feature.fromGeometry(point(it)).also { f -> f.addStringProperty("kind", "destination") }) }
        model.stops.forEach { add(Feature.fromGeometry(point(it)).also { f -> f.addStringProperty("kind", "stop") }) }
        // Trip history: start (white) and end (pin) of the recorded path.
        if (model.routes.isEmpty() && model.track.size >= 2) {
            add(Feature.fromGeometry(point(model.track.first())).also { f -> f.addStringProperty("kind", "start") })
            add(Feature.fromGeometry(point(model.track.last())).also { f -> f.addStringProperty("kind", "destination") })
        }
    }
    style.getSourceAs<GeoJsonSource>(SRC_POINTS)?.setGeoJson(FeatureCollection.fromFeatures(points))
}

private fun updateManeuverArrow(style: Style, route: Route?, offset: Double?) {
    val line = style.getSourceAs<GeoJsonSource>(SRC_MANEUVER) ?: return
    val head = style.getSourceAs<GeoJsonSource>(SRC_MANEUVER_HEAD) ?: return
    if (route == null || offset == null || route.path.size < 2) {
        line.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        head.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        return
    }
    val pts = RouteGeometry.slice(route, offset - ARROW_BEFORE_M, offset + ARROW_AFTER_M)
    if (pts.size < 2) return
    line.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(pts.map(::point))))
    val tip = pts.last()
    val bearing = RouteGeometry.bearing(pts[pts.size - 2], tip)
    head.setGeoJson(Feature.fromGeometry(point(tip)).also { it.addNumberProperty("bearing", bearing) })
}

/** Frames the selected route (or the car) inside the free part of the map; called only when the route changes. */
private fun frameOnce(map: MapLibreMap, model: MapModel) {
    val r = model.routes.getOrNull(model.selected.coerceIn(0, (model.routes.size - 1).coerceAtLeast(0))) ?: return
    val b = LatLngBounds.Builder()
    r.path.forEach { b.include(LatLng(it.latitude, it.longitude)) }
    val w = map.width.toInt().coerceAtLeast(1)
    val h = map.height.toInt().coerceAtLeast(1)
    val i = model.insets
    map.animateCamera(
        CameraUpdateFactory.newLatLngBounds(b.build(), (w * i.left).toInt(), (h * i.top).toInt(), (w * i.right).toInt(), (h * i.bottom).toInt()),
        700,
    )
}

private fun frameTrack(map: MapLibreMap, model: MapModel) {
    val b = LatLngBounds.Builder()
    model.track.forEach { b.include(LatLng(it.latitude, it.longitude)) }
    val w = map.width.toInt().coerceAtLeast(1)
    val h = map.height.toInt().coerceAtLeast(1)
    val i = model.insets
    map.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), (w * i.left).toInt(), (h * i.top).toInt(), (w * i.right).toInt(), (h * i.bottom).toInt()))
}

/**
 * Glides the car marker between GPS fixes and, in guidance, moves the camera with it (one frame callback, linear in
 * time, so 1 Hz fixes look continuous). Zoom follows speed (city close, motorway wider) and closes in before a turn.
 */
@Stable
internal class CameraFollower {
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var animator: ValueAnimator? = null
    private var fromLat = Double.NaN
    private var fromLon = 0.0
    private var fromBearing = 0f
    private var toLat = Double.NaN
    private var toLon = 0.0
    private var toBearing = 0f
    private var hasHeading = false
    private var follow = false
    private var zoom = 16.5
    private var targetZoom = 16.5
    private var insets = MapInsets.PHONE
    private var pausedUntil = 0L
    private var lastFixAt = 0L
    var paused by mutableStateOf(false)
        private set

    fun attach(m: MapLibreMap, s: Style) {
        map = m
        style = s
        if (!toLat.isNaN()) draw(toLat, toLon, toBearing)
    }

    fun stop() {
        animator?.cancel()
        animator = null
        map = null
        style = null
    }

    fun userMoved() {
        if (!follow) return
        pausedUntil = SystemClock.uptimeMillis() + PAUSE_MS
        paused = true
    }

    fun resume() {
        pausedUntil = 0
        paused = false
        val m = map ?: return
        if (!toLat.isNaN()) runCatching { m.moveCamera(CameraUpdateFactory.newCameraPosition(position(m, toLat, toLon, toBearing))) }
    }

    fun target(model: MapModel) {
        follow = model.follow
        insets = model.insets
        if (!follow) {
            pausedUntil = 0
            paused = false
        }
        targetZoom = zoomFor(model.speedKmh, model.distanceToNextMeters)
        val here = model.here
        if (here == null) {
            style?.getSourceAs<GeoJsonSource>(SRC_PUCK)?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
            toLat = Double.NaN
            return
        }
        hasHeading = model.headingDegrees != null
        val bearing = model.headingDegrees ?: toBearing
        val now = SystemClock.uptimeMillis()
        if (toLat.isNaN() || map == null) {
            fromLat = here.latitude; fromLon = here.longitude; fromBearing = bearing
            toLat = here.latitude; toLon = here.longitude; toBearing = bearing
            lastFixAt = now
            draw(toLat, toLon, toBearing)
            return
        }
        // Start from where the marker is now (mid-animation included), glide to the new fix over the fix interval.
        val cur = current()
        fromLat = cur.first; fromLon = cur.second; fromBearing = cur.third
        toLat = here.latitude; toLon = here.longitude; toBearing = bearing
        val duration = (now - lastFixAt).coerceIn(250L, 1_200L)
        lastFixAt = now
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = LinearInterpolator()
            addUpdateListener { a -> frame(a.animatedFraction) }
            start()
        }
    }

    private var fraction = 1f
    private fun current(): Triple<Double, Double, Float> {
        val f = fraction.toDouble()
        return Triple(fromLat + (toLat - fromLat) * f, fromLon + (toLon - fromLon) * f, lerpAngle(fromBearing, toBearing, fraction))
    }

    private fun frame(f: Float) {
        fraction = f
        val (lat, lon, b) = current()
        draw(lat, lon, b)
    }

    private fun draw(lat: Double, lon: Double, bearing: Float) {
        val s = style ?: return
        val feature = Feature.fromGeometry(Point.fromLngLat(lon, lat)).also {
            it.addStringProperty("icon", if (hasHeading) IMG_PUCK else IMG_DOT)
            it.addNumberProperty("bearing", bearing)
        }
        runCatching { s.getSourceAs<GeoJsonSource>(SRC_PUCK)?.setGeoJson(feature) }
        val m = map ?: return
        if (!follow) return
        if (pausedUntil != 0L) {
            if (SystemClock.uptimeMillis() < pausedUntil) return
            pausedUntil = 0
            paused = false
        }
        zoom += (targetZoom - zoom) * 0.06
        runCatching { m.moveCamera(CameraUpdateFactory.newCameraPosition(position(m, lat, lon, bearing))) }
    }

    private fun position(m: MapLibreMap, lat: Double, lon: Double, bearing: Float): CameraPosition {
        val p = followPadding(m.width.toDouble(), m.height.toDouble(), insets)
        return CameraPosition.Builder()
            .target(LatLng(lat, lon))
            .zoom(zoom)
            .tilt(TILT)
            .bearing(bearing.toDouble())
            .padding(p[0], p[1], p[2], p[3])
            .build()
    }

    companion object {
        const val PAUSE_MS = 15_000L
        const val TILT = 58.0

        /**
         * Camera padding (left, top, right, bottom px) while following: the car sits in the lower part of the free map
         * area (more road ahead) and horizontally in the middle of the part not covered by side panels, so the route
         * ahead never runs under the maneuver card. Pure.
         */
        fun followPadding(w: Double, h: Double, insets: MapInsets): DoubleArray {
            val top = h * (insets.top + 0.30).coerceAtMost(0.7)
            val bottom = h * insets.bottom.toDouble().coerceAtMost(0.45)
            val left = w * insets.left.toDouble().coerceIn(0.0, 0.6)
            val right = w * insets.right.toDouble().coerceIn(0.0, 0.6)
            return doubleArrayOf(left, top, right, bottom)
        }

        /** City close in, motorway wider; closer again in the last 200 m before a maneuver. Pure. */
        fun zoomFor(speedKmh: Float?, toNextMeters: Double?): Double {
            val v = speedKmh ?: 0f
            val z = when {
                v < 25f -> 17.3
                v < 50f -> 16.8
                v < 80f -> 16.3
                v < 100f -> 15.9
                // Motorway: still above the 3D building min zoom (15), so towns along the road keep their volume.
                else -> 15.5
            }
            return if (toNextMeters != null && toNextMeters < 200.0) maxOf(z, 17.0) else z
        }

        fun lerpAngle(a: Float, b: Float, f: Float): Float {
            var d = ((b - a) % 360f + 540f) % 360f - 180f
            if (d < -180f) d += 360f
            return ((a + d * f) % 360f + 360f) % 360f
        }
    }
}

/**
 * Offline sketch of the same model (no tiles): graphite canvas, grey alternatives, the route with its driven part and
 * traffic colours, the junction arrow, destination pin and car marker. Used where the GL map cannot run (unit-test
 * screenshots) — it draws only what the route really is.
 */
@Composable
fun RouteSketch(model: MapModel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(MapPalette.canvas).testTag("route_sketch")) {
        Canvas(Modifier.fillMaxSize()) {
            val all = model.routes.flatMap { it.path } + model.track + listOfNotNull(model.here, model.destination)
            if (all.isEmpty()) return@Canvas
            val minLat = all.minOf { it.latitude }; val maxLat = all.maxOf { it.latitude }
            val minLon = all.minOf { it.longitude }; val maxLon = all.maxOf { it.longitude }
            val kx = cos(Math.toRadians((minLat + maxLat) / 2))
            val w = ((maxLon - minLon) * kx).coerceAtLeast(1e-6)
            val h = (maxLat - minLat).coerceAtLeast(1e-6)
            val pad = size.minDimension * 0.15f
            val scale = minOf((size.width - 2 * pad) / w, (size.height * 0.55f - 2 * pad) / h).toFloat()
            val ox = (size.width - w.toFloat() * scale) / 2
            val oy = size.height * 0.2f
            fun off(p: GeoPoint) = Offset(ox + ((p.longitude - minLon) * kx).toFloat() * scale, oy + ((maxLat - p.latitude).toFloat()) * scale)
            fun path(pts: List<GeoPoint>) = Path().apply { pts.forEachIndexed { i, p -> val o = off(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
            val round = { wpx: Float -> Stroke(wpx, cap = StrokeCap.Round, join = StrokeJoin.Round) }
            if (model.track.size >= 2) {
                drawPath(path(model.track), MapPalette.routeCasing, style = round(18f))
                drawPath(path(model.track), MapPalette.route, style = round(10f))
                drawCircle(Color.White, 10f, off(model.track.first()))
                drawCircle(MapPalette.destination, 12f, off(model.track.last()))
            }
            model.stops.forEach { drawCircle(Color.White, 14f, off(it)); drawCircle(MapPalette.trafficSlow, 10f, off(it)) }
            model.routes.forEachIndexed { i, r ->
                if (i != model.selected) {
                    drawPath(path(r.path), MapPalette.alternativeCasing, style = round(16f))
                    drawPath(path(r.path), MapPalette.alternative, style = round(10f))
                }
            }
            model.routes.getOrNull(model.selected)?.let { r ->
                drawPath(path(r.path), MapPalette.routeCasing, style = round(24f))
                drawPath(path(r.path), MapPalette.route, style = round(14f))
                val len = r.cumulativeMeters.lastOrNull() ?: 0.0
                RouteColors.bands(r, model.progressMeters).forEach { b ->
                    drawPath(path(RouteGeometry.slice(r, b.from * len, b.to * len)), b.color, style = round(14f))
                }
                val off = model.nextManeuver?.routeOffsetMeters
                if (off != null && (model.distanceToNextMeters ?: Double.MAX_VALUE) <= 800.0) {
                    val pts = RouteGeometry.slice(r, off - ARROW_BEFORE_M, off + ARROW_AFTER_M)
                    drawPath(path(pts), MapPalette.routeCasing, style = round(14f))
                    drawPath(path(pts), MapPalette.maneuver, style = round(8f))
                }
            }
            model.destination?.let {
                val o = off(it)
                drawCircle(MapPalette.destination, 16f, o.copy(y = o.y - 22f))
                drawCircle(Color.White, 7f, o.copy(y = o.y - 22f))
            }
            model.here?.let {
                val o = off(it)
                drawCircle(Color.White, 20f, o)
                drawCircle(MapPalette.puck, 16f, o)
                val heading = model.headingDegrees
                if (heading != null) {
                    rotate(heading, o) {
                        drawPath(Path().apply { moveTo(o.x, o.y - 11f); lineTo(o.x + 8f, o.y + 9f); lineTo(o.x, o.y + 4f); lineTo(o.x - 8f, o.y + 9f); close() }, Color.White)
                    }
                }
            }
        }
    }
}
