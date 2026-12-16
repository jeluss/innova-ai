package com.innova.drive.core.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.RouteTrafficSection
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-car feedback 2026-12-16 ("bizi gösteren çubuk çok küçük, rotaları saçma çiziyor"): route layer order vs. 3D
 * buildings, trimmed driven part, alternatives only before guidance, car marker size on the car's VirtualDisplay.
 * TEST-ONLY straight route (not a real road). Robolectric — the GL map itself is not rendered here.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class MapRouteLayerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val pts = (0..10).map { GeoPoint(41.0 + it * 0.001, 29.0 + it * 0.0006) }
    private val cum = pts.indices.map { i -> if (i == 0) 0.0 else (1..i).sumOf { pts[it - 1].distanceTo(pts[it]) } }
    private fun route(id: Int, shift: Double = 0.0) = Route(
        id = id, path = pts.map { GeoPoint(it.latitude, it.longitude + shift) }, cumulativeMeters = cum, lengthMeters = cum.last(),
        travelTime = Duration.ofMinutes(3), trafficDelay = Duration.ZERO, departure = null, arrival = null,
        instructions = listOf(RouteInstruction("arrive", "Varış", cum.last(), pts.last(), null, null)),
        speedLimits = emptyList(), traffic = listOf(RouteTrafficSection(6, 8, RouteTrafficLevel.QUEUE, 60)), tolls = emptyList(),
    )

    // ---------------- layer order

    @Test fun routeGoesAboveTheTopmost3dBuildingLayerAndBelowLabels() {
        val style = listOf(
            "Background" to LayerKind.OTHER, "Water" to LayerKind.FILL, "Roads" to LayerKind.LINE,
            "Traffic flow" to LayerKind.LINE, "Buildings - Fill" to LayerKind.FILL, "3D - Building" to LayerKind.FILL_EXTRUSION,
            "3D - Landmark" to LayerKind.FILL_EXTRUSION, "Road labels" to LayerKind.SYMBOL, "Places" to LayerKind.SYMBOL,
        )
        val p = overlayPlacement(style)
        assertEquals("3D - Landmark", p.above)
        assertNull(p.below)
    }

    @Test fun withoutBuildingsRouteGoesAboveRoadsUnderLabels() {
        val p = overlayPlacement(listOf("Water" to LayerKind.FILL, "Roads" to LayerKind.LINE, "Road arrows" to LayerKind.SYMBOL, "Labels" to LayerKind.SYMBOL))
        assertNull(p.above)
        assertEquals("Road arrows", p.below)
        assertEquals(OverlayPlacement(null, null), overlayPlacement(listOf("Roads" to LayerKind.LINE)))
    }

    @Test fun routeLineIsWideAndRoundWithCasing() {
        assertTrue(ROUTE_LINE_PX[0] >= 6f && ROUTE_LINE_PX[2] >= 22f)
        for (i in 0..2) assertTrue(ROUTE_CASING_PX[i] > ROUTE_LINE_PX[i])
    }

    // ---------------- trimmed geometry

    @Test fun guidanceDrawsOnlyTheSelectedRouteFromJustBehindTheCar() {
        val driven = cum[4]
        val m = MapModel(pts[4], 0f, listOf(route(0), route(1, 0.002)), 0, pts.last(), follow = true, progressMeters = driven)
        val lines = routeLines(m)
        assertEquals(1, lines.size)
        val (drawn, selected) = lines.single()
        assertTrue(selected)
        val start = drawn.first()
        // Starts TRIM_BEHIND_M behind the car, on the route; ends at the destination.
        val expected = RouteGeometry.pointAt(route(0), driven - TRIM_BEHIND_M)
        assertTrue(start.distanceTo(expected) < 0.5)
        assertTrue(drawn.last().distanceTo(pts.last()) < 0.5)
        // Nothing of the driven part before that point.
        assertTrue(drawn.none { p -> pts.take(4).any { it.distanceTo(p) < 1.0 } })
    }

    @Test fun beforeGuidanceAlternativesAreDrawnUnderTheWholeSelectedRoute() {
        val m = MapModel(pts[0], null, listOf(route(0), route(1, 0.002)), 1, pts.last())
        val lines = routeLines(m)
        assertEquals(listOf(false, true), lines.map { it.second })
        assertEquals(pts.size, lines.last().first.size)
    }

    @Test fun trimmedTrafficBandsAreFractionsOfTheRemainingLine() {
        val r = route(0)
        val len = cum.last()
        val from = cum[4]
        val bands = RouteColors.bands(r, null, trimmedFrom = from)
        assertEquals(1, bands.size)
        val b = bands.single()
        assertEquals((cum[6] - from) / (len - from), b.from, 1e-6)
        assertEquals((cum[8] - from) / (len - from), b.to, 1e-6)
        assertTrue(RouteColors.bands(r, null, trimmedFrom = len).isEmpty())
    }

    @Test fun carSitsInTheLowerThirdWhileFollowing() {
        val h = 1000.0
        val p = CameraFollower.followPadding(1000.0, h, MapInsets(0.36f, 0.03f, 0f, 0.25f))
        val focusY = p[1] + (h - p[1] - p[3]) / 2
        assertTrue("focus at ${focusY / h}", focusY / h >= 0.6)
    }

    // ---------------- marker size

    /** MapLibre sizes an image by bitmap.density / 160: the bitmap must carry the density it was drawn for. */
    @Test fun puckCarriesItsDensityAndIsAboutTwiceTheOldSize() {
        listOf(1f, 1.5f, 3.5f).forEach { d ->
            val b = MapIcons.puck(d)
            assertEquals((d * 160).toInt(), b.density)
            val dp = b.width / (b.density / 160f)
            assertTrue("puck $dp dp at $d", dp >= 56f)
            listOf(MapIcons.dot(d), MapIcons.chevron(d), MapIcons.arrowHead(d), MapIcons.pin(d)).forEach { assertEquals((d * 160).toInt(), it.density) }
        }
        assertTrue(MapIcons.ARROW_DP in 44..56)
    }

    @Test fun shot_markerAndTrimmedRoute() {
        val r = route(0)
        val m = MapModel(RouteGeometry.pointAt(r, cum[4]), 25f, listOf(r), 0, pts.last(), follow = true, progressMeters = cum[4])
        rule.setContent { RouteSketch(m, Modifier.fillMaxSize()) }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screenshots").apply { mkdirs() }.resolve("map_route_trimmed_800x480.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // The GL marker bitmap itself, for review.
        File("build/screenshots/map_puck_1x.png").outputStream().use { MapIcons.puck(1f).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
