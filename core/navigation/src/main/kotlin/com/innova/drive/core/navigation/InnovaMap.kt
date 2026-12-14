package com.innova.drive.core.navigation

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import kotlin.math.cos
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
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
)

data class MapInsets(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    companion object {
        /** Phone: top bar + bottom panel. */
        val PHONE = MapInsets(0.10f, 0.16f, 0.10f, 0.45f)
        /** Car / split screen: the map has its own area beside the panel. */
        val PANEL_BESIDE = MapInsets(0.08f, 0.12f, 0.08f, 0.12f)
    }
}

/** INNOVA night palette for the map (docs/DESIGN.md › Navigation). */
object MapPalette {
    val canvas = Color(0xFF14161A)
    val land = Color(0xFF181B20)
    val water = Color(0xFF1B2633)
    val building = Color(0xFF22262C)
    val roadMinor = Color(0xFF2C3037)
    val roadMajor = Color(0xFF3A3F48)
    val roadMotorway = Color(0xFF4A505A)
    val casing = Color(0xFF0E1013)
    val label = Color(0xFFC9CDD3)
    val route = Color(0xFFFFB020)
    val routeCasing = Color(0xFF7A4E00)
    val alternative = Color(0xFF6B7280)
    val destination = Color(0xFFFFB020)
    val start = Color(0xFFFFFFFF)
}

/** TomTom Orbis dark driving style (MapLibre spec) incl. live traffic flow + incidents; the key is added by the HTTP client. */
const val TOMTOM_STYLE_URL = "https://api.tomtom.com/maps/orbis/assets/styles/0.*/style?apiVersion=1" +
    "&map=basic_street-dark-driving&trafficFlow=flow_relative-dark&trafficIncidents=incidents_dark"

/**
 * MapLibre setup. The app registers the TomTom map HTTP client (key header + monthly tile budget) at start with
 * [install]; MapLibre itself is initialised lazily when the first map is created.
 */
object InnovaMapSetup {
    @Volatile private var http: (() -> OkHttpClient)? = null
    @Volatile private var done = false

    /** Cheap; call from Application.onCreate. */
    fun install(provider: () -> OkHttpClient) {
        http = provider
    }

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
 * The navigation map: MapLibre Native rendering TomTom Orbis vector tiles, restyled to the INNOVA graphite palette.
 * The style is loaded once per view; route/marker changes only update GeoJSON sources (no tile reloads on recomposition).
 * The view follows the lifecycle (start/stop/destroy) so no surface or observer leaks. Uses a TextureView so Compose
 * overlays, clipping and the car-screen VirtualDisplay compose correctly. A failed style load shows [onError].
 */
@Composable
fun InnovaMap(
    model: MapModel,
    onLongPress: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
    onError: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentLongPress by rememberUpdatedState(onLongPress)
    val currentError by rememberUpdatedState(onError)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val mapView = remember {
        InnovaMapSetup.ensure(context)
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).also { it.onCreate(null) }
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
        val failListener = MapView.OnDidFailLoadingMapListener { currentError?.invoke() }
        mapView.addOnDidFailLoadingMapListener(failListener)
        mapView.getMapAsync { m ->
            map = m
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isRotateGesturesEnabled = true
            m.addOnMapLongClickListener { p -> currentLongPress(GeoPoint(p.latitude, p.longitude)); true }
            m.setStyle(Style.Builder().fromUri(TOMTOM_STYLE_URL)) { s ->
                runCatching { restyle(s) }
                runCatching { addOverlay(s) }
                style = s
            }
        }
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.removeOnDidFailLoadingMapListener(failListener)
            style = null
            map = null
            runCatching { mapView.onPause() }
            runCatching { mapView.onStop() }
            runCatching { mapView.onDestroy() }
        }
    }
    LaunchedEffect(style, model.routes, model.selected, model.destination, model.here) {
        val s = style ?: return@LaunchedEffect
        runCatching { updateOverlay(s, model) }
    }
    LaunchedEffect(map, style, model.follow, model.here, model.headingDegrees, model.routes, model.selected) {
        val m = map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        runCatching { moveCamera(m, model) }
    }
    AndroidView(factory = { mapView }, modifier = modifier.testTag("innova_map"))
}

private const val SRC_ROUTES = "innova-routes"
private const val SRC_POINTS = "innova-points"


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
            "buildings" -> layer.setProperties(PropertyFactory.fillColor(MapPalette.building.toArgb()))
            "land_use", "land_cover", "earth_cover", "built_up_areas" -> layer.setProperties(PropertyFactory.fillColor(MapPalette.land.toArgb()))
        }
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

/** Route lines (alternatives grey, selected amber with a dark casing) under the labels, plus start/destination markers. */
private fun addOverlay(style: Style) {
    style.addSource(GeoJsonSource(SRC_ROUTES, FeatureCollection.fromFeatures(emptyList())))
    style.addSource(GeoJsonSource(SRC_POINTS, FeatureCollection.fromFeatures(emptyList())))
    val firstLabel = style.layers.firstOrNull { it is SymbolLayer }?.id
    val alt = LineLayer("innova-route-alt", SRC_ROUTES).withFilter(Expression.eq(Expression.get("selected"), false)).withProperties(
        PropertyFactory.lineColor(MapPalette.alternative.toArgb()),
        PropertyFactory.lineWidth(6f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    )
    val casing = LineLayer("innova-route-casing", SRC_ROUTES).withFilter(Expression.eq(Expression.get("selected"), true)).withProperties(
        PropertyFactory.lineColor(MapPalette.routeCasing.toArgb()),
        PropertyFactory.lineWidth(11f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    )
    val main = LineLayer("innova-route", SRC_ROUTES).withFilter(Expression.eq(Expression.get("selected"), true)).withProperties(
        PropertyFactory.lineColor(MapPalette.route.toArgb()),
        PropertyFactory.lineWidth(7f),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    )
    for (l in listOf(alt, casing, main)) if (firstLabel != null) style.addLayerBelow(l, firstLabel) else style.addLayer(l)
    style.addLayer(
        CircleLayer("innova-points", SRC_POINTS).withProperties(
            PropertyFactory.circleRadius(Expression.match(Expression.get("kind"), Expression.literal(7f), Expression.stop("here", Expression.literal(8f)))),
            PropertyFactory.circleColor(
                Expression.match(
                    Expression.get("kind"), Expression.color(MapPalette.start.toArgb()),
                    Expression.stop("destination", Expression.color(MapPalette.destination.toArgb())),
                    Expression.stop("here", Expression.color(MapPalette.start.toArgb())),
                ),
            ),
            PropertyFactory.circleStrokeColor(
                Expression.match(
                    Expression.get("kind"), Expression.color(MapPalette.canvas.toArgb()),
                    Expression.stop("here", Expression.color(MapPalette.route.toArgb())),
                ),
            ),
            PropertyFactory.circleStrokeWidth(3f),
        ),
    )
}

private fun point(p: GeoPoint): Point = Point.fromLngLat(p.longitude, p.latitude)

private fun updateOverlay(style: Style, model: MapModel) {
    val routes = model.routes.mapIndexed { i, r ->
        Feature.fromGeometry(LineString.fromLngLats(r.path.map(::point))).also { it.addBooleanProperty("selected", i == model.selected) }
    }.sortedBy { it.getBooleanProperty("selected") } // selected drawn last
    style.getSourceAs<GeoJsonSource>(SRC_ROUTES)?.setGeoJson(FeatureCollection.fromFeatures(routes))
    val points = buildList {
        model.routes.getOrNull(model.selected)?.path?.firstOrNull()?.takeIf { !model.follow }?.let {
            add(Feature.fromGeometry(point(it)).also { f -> f.addStringProperty("kind", "start") })
        }
        model.destination?.let { add(Feature.fromGeometry(point(it)).also { f -> f.addStringProperty("kind", "destination") }) }
        model.here?.let { add(Feature.fromGeometry(point(it)).also { f -> f.addStringProperty("kind", "here") }) }
    }
    style.getSourceAs<GeoJsonSource>(SRC_POINTS)?.setGeoJson(FeatureCollection.fromFeatures(points))
}

private fun moveCamera(map: MapLibreMap, model: MapModel) {
    val here = model.here
    when {
        model.follow && here != null -> map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(here.latitude, here.longitude))
                    .zoom(16.5)
                    .tilt(50.0)
                    .bearing((model.headingDegrees ?: map.cameraPosition.bearing.toFloat()).toDouble())
                    .padding(0.0, map.height * (if (model.insets.bottom > 0.3f) 0.35 else 0.2), 0.0, 0.0)
                    .build(),
            ),
            900,
        )
        model.routes.isNotEmpty() -> {
            val r = model.routes[model.selected.coerceIn(0, model.routes.lastIndex)]
            val b = LatLngBounds.Builder()
            r.path.forEach { b.include(LatLng(it.latitude, it.longitude)) }
            // Padding relative to the view so small car / split-screen windows still fit the route.
            val w = map.width.toInt().coerceAtLeast(1)
            val h = map.height.toInt().coerceAtLeast(1)
            runCatching {
                val i = model.insets
                map.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(b.build(), (w * i.left).toInt(), (h * i.top).toInt(), (w * i.right).toInt(), (h * i.bottom).toInt()),
                    700,
                )
            }
        }
        here != null -> map.animateCamera(
            CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(here.latitude, here.longitude)).zoom(14.5).tilt(0.0).bearing(0.0).build()),
            600,
        )
    }
}

/**
 * Offline sketch of the same model (no tiles): graphite canvas, grey alternatives, amber route, markers. Used where the
 * GL map cannot run (unit-test screenshots, missing key) — it draws only what the route really is.
 */
@Composable
fun RouteSketch(model: MapModel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(MapPalette.canvas).testTag("route_sketch")) {
        Canvas(Modifier.fillMaxSize()) {
            val all = model.routes.flatMap { it.path } + listOfNotNull(model.here, model.destination)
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
            fun path(r: Route) = Path().apply { r.path.forEachIndexed { i, p -> val o = off(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
            model.routes.forEachIndexed { i, r ->
                if (i != model.selected) drawPath(path(r), MapPalette.alternative, style = Stroke(10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            model.routes.getOrNull(model.selected)?.let { r ->
                drawPath(path(r), MapPalette.routeCasing, style = Stroke(20f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path(r), MapPalette.route, style = Stroke(12f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            model.destination?.let { drawCircle(MapPalette.destination, 14f, off(it)); drawCircle(MapPalette.canvas, 6f, off(it)) }
            model.here?.let { drawCircle(MapPalette.route, 16f, off(it)); drawCircle(MapPalette.start, 10f, off(it)) }
        }
    }
}
