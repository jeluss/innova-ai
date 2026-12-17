package com.innova.drive.ui.car

import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.navigation.MapModel
import com.innova.drive.core.navigation.NavigationEngine
import com.innova.drive.core.navigation.RouteGeometry
import com.innova.drive.ui.car.fakes.CarNavData
import com.innova.drive.ui.car.fakes.FakeNavigationSession
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.ui.LocalCarMap
import com.innova.drive.ui.car.ui.LocalCarPreviewMap
import com.innova.drive.ui.car.ui.LocalCarZone
import com.innova.drive.ui.car.ui.LocalPreviewClock
import com.innova.drive.ui.car.ui.LocalRecompositionProbe
import com.innova.drive.ui.car.ui.RoutePreviewCadence
import com.innova.drive.ui.car.ui.RoutePreviewFrame
import com.innova.drive.ui.car.ui.previewGeometry
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home while guiding draws a static route preview instead of a second live MapLibre map, redrawn at
 * [RoutePreviewCadence] rather than per GPS fix; the navigation screen's GL map exists only while that screen shows.
 * Robolectric only — not on-device / real-car measurement.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarHomeRoutePreviewTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val route = CarNavData.main

    private fun at(meters: Double, heading: Float = 40f, t: Long = CarNavData.now.toEpochMilli()): NavSession {
        val pt = RouteGeometry.pointAt(route, meters)
        val p = NavigationEngine.progress(route, pt, 0, t)
        return NavSession(CarNavData.dest, route, p, position = pt, headingDegrees = heading, speedKmh = 18f)
    }

    private fun frame(meters: Double, ms: Long, heading: Float = 40f) = RoutePreviewFrame.of(at(meters, heading), ms)

    // ---------------- cadence (pure)

    @Test fun cadence_smallMovesAndShortIntervalsDoNotRedraw() {
        val f0 = frame(500.0, 0)
        assertTrue(RoutePreviewCadence.redraw(null, f0))
        assertFalse("< 15 m", RoutePreviewCadence.redraw(f0, frame(510.0, 5_000)))
        assertFalse("< 2 s", RoutePreviewCadence.redraw(f0, frame(560.0, 1_000)))
        assertTrue("≥ 15 m after 2 s", RoutePreviewCadence.redraw(f0, frame(520.0, 2_000)))
        assertTrue("turned", RoutePreviewCadence.redraw(f0, frame(505.0, 2_500, heading = 75f)))
        // Reroute / arrival redraw at once.
        val rerouted = RoutePreviewFrame.of(at(500.0).copy(route = CarNavData.alternative), 100)
        assertTrue(RoutePreviewCadence.redraw(f0, rerouted))
        assertTrue(RoutePreviewCadence.redraw(f0, RoutePreviewFrame.of(at(500.0).copy(arrived = true), 100)))
    }

    // ---------------- projection (pure)

    @Test fun geometry_headingUpFitsTheStretchAhead() {
        val w = 600f
        val h = 400f
        val g = requireNotNull(previewGeometry(frame(500.0, 0), w, h, insetTop = 100f, insetBottom = 72f, density = 1f))
        val car = requireNotNull(g.car)
        assertTrue("car inside the pane: $car", car.x in 0f..w && car.y in 100f..(h - 72f))
        // Heading-up: the route ahead goes up from the car, the arrow points (almost) up.
        assertTrue(g.line.size >= 2)
        assertTrue("route leaves upwards", g.line.drop(1).first { (it - car).getDistance() > 10f }.y < car.y)
        assertTrue("arrow ~up: ${g.carRotation}", g.carRotation < 30f || g.carRotation > 330f)
        // The fitted stretch stays clear of the cards (within the padded rect, with stroke slack).
        assertTrue(g.line.first().y <= h - 72f + 1f)
        // Driven part is not drawn: the line starts at the car.
        assertTrue((g.line.first() - car).getDistance() < 2f)
        // The whole rest of a short route is framed: the destination pin is in the pane.
        assertNotNull(g.destination)
    }

    @Test fun geometry_handlesEveryPaneSize() {
        for ((w, h) in listOf(380f to 300f, 410f to 314f, 760f to 600f, 1100f to 620f, 520f to 140f)) {
            val g = requireNotNull(previewGeometry(frame(1200.0, 0), w, h, 100f, 72f, 1f))
            assertTrue(g.metersPerPx.isFinite() && g.metersPerPx > 0f)
            val car = requireNotNull(g.car)
            assertTrue("$w×$h car $car", car.x in 0f..w && car.y in 0f..h)
        }
    }

    // ---------------- Compose

    private val counts = mutableMapOf<String, Int>()
    private var activeMaps = 0
    private var clockMs = 0L

    private val mapHost: @Composable (MapModel, Modifier) -> Unit = { _, _ ->
        DisposableEffect(Unit) { activeMaps++; onDispose { activeMaps-- } }
    }

    private fun show(nav: CarNavState, session: FakeNavigationSession) {
        rule.setContent {
            CompositionLocalProvider(
                LocalCarZone provides TestData.zone,
                LocalCarMap provides mapHost,
                LocalCarPreviewMap provides mapHost,
                LocalPreviewClock provides { clockMs },
                LocalRecompositionProbe provides { tag: String -> counts[tag] = (counts[tag] ?: 0) + 1 },
            ) {
                CarApp(deps = fakeDeps(navSession = session), playback = FakePlayback(samplePlaying()), clock = flowOf(TestData.now), nav = nav)
            }
        }
        rule.waitForIdle()
    }

    private fun mapViews(v: View): Int = when {
        v.javaClass.name.startsWith("org.maplibre") || v is TextureView -> 1
        v is ViewGroup -> (0 until v.childCount).sumOf { mapViews(v.getChildAt(it)) }
        else -> 0
    }

    @Test fun homeWhileGuiding_drawsPreview_noMapAndNavMapOnlyOnNavScreen() {
        val nav = CarNavState(CarSection.HOME)
        show(nav, FakeNavigationSession(at(500.0)))
        rule.onNodeWithTag("home_route_preview", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("route_sketch", useUnmergedTree = true).assertDoesNotExist()
        assertEquals("map hosts on Home", 0, activeMaps)
        assertEquals("GL / texture views on Home", 0, mapViews(rule.activity.window.decorView))
        // Navigation screen: its one map; back on Home it is disposed (InnovaMap onPause/onStop/onDestroy), not kept.
        rule.onNodeWithTag("home_nav_open").performClick()
        rule.waitForIdle()
        assertEquals(CarSection.NAV, nav.section)
        assertEquals(1, activeMaps)
        nav.open(CarSection.HOME)
        rule.waitForIdle()
        assertEquals("nav map released on Home", 0, activeMaps)
        rule.onNodeWithTag("home_route_preview", useUnmergedTree = true).assertExists()
    }

    @Test fun gpsTicks_redrawAtCadenceNotPerFix() {
        val session = FakeNavigationSession(at(500.0))
        show(CarNavState(CarSection.HOME), session)
        val base = counts["home_route_preview"] ?: 0
        assertTrue(base > 0)
        // Standing at a light: 10 fixes 1 s apart with ±4 m GPS jitter → no redraw.
        repeat(10) { i ->
            clockMs += 1_000
            session.session.value = at(if (i % 2 == 0) 504.0 else 497.0)
            rule.waitForIdle()
        }
        assertEquals("jitter redrew the preview", base, counts["home_route_preview"] ?: 0)
        // 18 km/h (5 m per fix) for 10 s: ≥ 15 m and ≥ 2 s per redraw → at most 4 redraws for 10 fixes.
        repeat(10) { i ->
            clockMs += 1_000
            session.session.value = at(500.0 + (i + 1) * 5.0)
            rule.waitForIdle()
        }
        val moving = (counts["home_route_preview"] ?: 0) - base
        assertTrue("redraws while moving: $moving", moving in 1..4)
        // The cards still follow every fix.
        rule.onNodeWithTag("home_nav_distance", useUnmergedTree = true).assertExists()
    }
}
