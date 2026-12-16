package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.Junction
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RouteSpeedLimit
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.RouteTrafficSection
import com.innova.drive.core.model.Signpost
import com.innova.drive.core.navigation.NavigationEngine
import com.innova.drive.core.navigation.RouteGeometry
import com.innova.drive.ui.car.fakes.CarNavData
import com.innova.drive.ui.car.fakes.FakeNavigationRepository
import com.innova.drive.ui.car.fakes.FakeNavigationSession
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSecrets
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import java.io.File
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Guidance close to a junction: the maneuver card turns into a junction diagram (roundabout with its numbered exit,
 * chained "Sonra" turn), the motorway signpost, the traffic bar and delay, the ETA strip readouts; nothing overlaps or
 * leaves the screen at every head-unit size. TEST-ONLY route (straight segments east of Kadıköy, not a real road).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
class CarNavJunctionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** TEST-ONLY: 3 km east, a roundabout (2nd exit) at 1 200 m, a left turn 90 m after it, a signposted motorway exit. */
    private val route: Route by lazy {
        val pts = (0..30).map { GeoPoint(41.0, 29.0 + it * 0.0012) }
        val cum = DoubleArray(pts.size)
        for (k in 1 until pts.size) cum[k] = cum[k - 1] + pts[k - 1].distanceTo(pts[k])
        fun at(i: Int) = pts[i]
        Route(
            id = 0, path = pts, cumulativeMeters = cum.toList(), lengthMeters = cum.last(),
            travelTime = Duration.ofMinutes(9), trafficDelay = Duration.ofMinutes(4),
            departure = CarNavData.now, arrival = CarNavData.now.plus(Duration.ofMinutes(9)),
            instructions = listOf(
                RouteInstruction("depart", "Başlayın", 0.0, at(0), "Örnek Caddesi", null),
                RouteInstruction("roundaboutStraight", "Dönel kavşakta ikinci çıkıştan çıkın.", cum[12], at(12), "Örnek Bulvarı", 2, junction = Junction("straight", listOf("left", "right"))),
                RouteInstruction("turnLeft", "Sola dönün.", cum[13], at(13), "Deneme Sokak", null, junction = Junction("left", listOf("straight", "right"))),
                RouteInstruction("exitMotorwayRight", "Çıkışa girin.", cum[24], at(24), null, null, signpost = Signpost("12", null, "Örnek Merkez"), roadNumber = "O-4"),
                RouteInstruction("arrive", "Varış.", cum.last(), pts.last(), null, null),
            ),
            speedLimits = listOf(RouteSpeedLimit(0, pts.lastIndex, 50)),
            traffic = listOf(
                RouteTrafficSection(14, 18, RouteTrafficLevel.QUEUE, 180),
                RouteTrafficSection(20, 22, RouteTrafficLevel.SLOW, 60),
            ),
            tolls = emptyList(),
        )
    }

    private fun sessionAt(meters: Double, speed: Float = 38f): NavSession {
        val p = NavigationEngine.progress(route, RouteGeometry.pointAt(route, meters), 0, CarNavData.now.toEpochMilli())
        return NavSession(CarNavData.dest, route, p, position = RouteGeometry.pointAt(route, meters), headingDegrees = 90f, speedKmh = speed)
    }

    private val pill = DpSize(228.dp, 76.dp)

    private fun show(session: NavSession, music: Boolean = true, topEnd: DpSize = pill) {
        rule.setContent {
            TestCarApp(
                fakeDeps(navigation = FakeNavigationRepository(), navSession = FakeNavigationSession(session), secrets = FakeSecrets(), safety = FakeSafetyController(SafetyStates.moving)),
                CarNavState(CarSection.NAV), if (music) FakePlayback(samplePlaying()) else FakePlayback(), showStatusClock = false, topEndReserved = topEnd,
            )
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()
    private fun overlaps(a: DpRect, b: DpRect) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    private fun assertLayout(name: String) {
        val root = rule.onRoot().getBoundsInRoot()
        val box = DpRect(root.right - pill.width, root.top, root.right, root.top + pill.height)
        val tags = listOf("navi_maneuver", "navi_eta", "navi_media_own", "navi_speed")
        val cards = tags.associateWith { bounds(it) }
        cards.forEach { (tag, r) ->
            assertTrue("$name: $tag under the host pill", !overlaps(r, box))
            assertTrue("$name: $tag outside the screen $r", r.left >= root.left && r.right <= root.right + 0.5.dp && r.bottom <= root.bottom + 0.5.dp)
        }
        for (i in tags.indices) for (j in i + 1 until tags.size) {
            assertTrue("$name: ${tags[i]} overlaps ${tags[j]}", !overlaps(cards.getValue(tags[i]), cards.getValue(tags[j])))
        }
        capture("navi_junction_$name")
    }

    /** 150 m before the roundabout: diagram, junction bar, chained left turn, ETA readouts. */
    private fun junction(name: String) {
        show(sessionAt(route.cumulativeMeters[12] - 150))
        rule.onNodeWithTag("junction_diagram", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_junction_bar", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_then", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_delay", useUnmergedTree = true).assertTextEquals("+4 dk")
        assertLayout(name)
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun junction_800x480() = junction("800x480")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun junction_800x314() = junction("800x314")
    @Test fun junction_1280x720() {
        junction("1280x720")
        rule.onNodeWithTag("navi_traffic_bar", useUnmergedTree = true).assertIsDisplayed()
    }
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun junction_1920x720() = junction("1920x720")
    @Test @Config(qualifiers = "w540dp-h960dp-port-mdpi") fun junction_portrait_540x960() = junction("portrait_540x960")

    /** Far from any junction: plain glyph, no diagram; the chained left turn is already announced; readouts. */
    @Test fun farFromJunction_plainCardAndReadouts() {
        show(sessionAt(100.0), music = false)
        rule.onNodeWithTag("junction_diagram", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("navi_then", useUnmergedTree = true).assertIsDisplayed()
        // 9 min route (4 min of it traffic delay, all ahead), 100 m of 3 036 m driven at 14:26:00 local:
        // 300 s × 2936/3036 + 240 s = 530 s → arrival 14:34:50 → "14:34", 8 dk, 2,9 km.
        rule.onNodeWithTag("navi_remaining", useUnmergedTree = true).assertTextEquals("8 dk · 2,9 km")
        rule.onNodeWithTag("navi_arrival", useUnmergedTree = true).assertTextEquals("14:34")
    }

    /** Motorway exit 600 m ahead at 100 km/h: green "Çıkış 12 · Örnek Merkez" sign and the diagram from 800 m. */
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun motorwayExitSign_800x480() {
        show(sessionAt(route.cumulativeMeters[24] - 600, speed = 100f))
        rule.onNodeWithTag("navi_signpost", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("junction_diagram", useUnmergedTree = true).assertIsDisplayed()
        assertLayout("exit_800x480")
    }

    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun motorwayExitSign_1920x720() {
        show(sessionAt(route.cumulativeMeters[24] - 600, speed = 100f))
        assertLayout("exit_1920x720")
    }

    /** No progress yet (first fix pending / just rerouted): totals from now, not the planning-time arrival. */
    @Test fun noProgressYet_showsRouteTotalsFromNow() {
        show(NavSession(CarNavData.dest, route.copy(arrival = CarNavData.now.minus(Duration.ofHours(2)))), music = false)
        rule.onNodeWithTag("navi_arrival", useUnmergedTree = true).assertTextEquals("14:35")
        rule.onNodeWithTag("navi_remaining", useUnmergedTree = true).assertTextEquals("9 dk · 3,0 km")
    }
}
