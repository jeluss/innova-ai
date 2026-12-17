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
import com.innova.drive.core.model.AverageSpeedZone
import com.innova.drive.core.model.CameraAhead
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RouteCamera
import com.innova.drive.core.model.RouteCameraKind
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.RouteSection
import com.innova.drive.core.model.RouteSpeedLimit
import com.innova.drive.core.navigation.NavigationEngine
import com.innova.drive.core.navigation.RouteGeometry
import com.innova.drive.core.navigation.cameraDistanceText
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Speed camera badge, average-speed chip and the tunnel pill on the guidance screen: shown, inside the screen, clear of
 * the host's top-end pill and of every other card at each head-unit size. TEST-ONLY route and cameras (not real places).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
class CarNavCameraTest {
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

    /** TEST-ONLY: 3.6 km east, one right turn at 2 km, a tunnel from 1 to 1.4 km. */
    private val route: Route by lazy {
        val pts = (0..30).map { GeoPoint(41.0, 29.0 + it * 0.0014) }
        val cum = DoubleArray(pts.size)
        for (k in 1 until pts.size) cum[k] = cum[k - 1] + pts[k - 1].distanceTo(pts[k])
        Route(
            id = 0, path = pts, cumulativeMeters = cum.toList(), lengthMeters = cum.last(),
            travelTime = Duration.ofMinutes(5), trafficDelay = Duration.ZERO,
            departure = CarNavData.now, arrival = CarNavData.now.plus(Duration.ofMinutes(5)),
            instructions = listOf(
                RouteInstruction("depart", "Başlayın", 0.0, pts[0], "Örnek Caddesi", null),
                RouteInstruction("turnRight", "Sağa dönün.", cum[17], pts[17], "Deneme Bulvarı", null),
                RouteInstruction("arrive", "Varış.", cum.last(), pts.last(), null, null),
            ),
            speedLimits = listOf(RouteSpeedLimit(0, pts.lastIndex, 70)),
            traffic = emptyList(), tolls = emptyList(), tunnels = listOf(RouteSection(9, 12)),
        )
    }

    private fun camera(kind: RouteCameraKind = RouteCameraKind.FIXED, limit: Int? = 70) =
        RouteCamera("test-cam", GeoPoint(41.0, 29.01), kind, limit, null, 900.0)

    private fun sessionAt(meters: Double, speed: Float, build: (NavSession) -> NavSession): NavSession {
        val p = NavigationEngine.progress(route, RouteGeometry.pointAt(route, meters), 0, CarNavData.now.toEpochMilli())
        return build(NavSession(CarNavData.dest, route, p, position = RouteGeometry.pointAt(route, meters), headingDegrees = 90f, speedKmh = speed))
    }

    private val pill = DpSize(228.dp, 76.dp)

    private fun show(session: NavSession) {
        rule.setContent {
            TestCarApp(
                fakeDeps(navigation = FakeNavigationRepository(), navSession = FakeNavigationSession(session), secrets = FakeSecrets(), safety = FakeSafetyController(SafetyStates.moving)),
                CarNavState(CarSection.NAV), FakePlayback(samplePlaying()), showStatusClock = false, topEndReserved = pill,
            )
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()
    private fun overlaps(a: DpRect, b: DpRect) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    private fun assertLayout(name: String, tags: List<String>) {
        val root = rule.onRoot().getBoundsInRoot()
        val box = DpRect(root.right - pill.width, root.top, root.right, root.top + pill.height)
        val cards = tags.associateWith { bounds(it) }
        cards.forEach { (tag, r) ->
            assertTrue("$name: $tag under the host pill", !overlaps(r, box))
            assertTrue("$name: $tag outside the screen $r", r.left >= root.left && r.top >= root.top && r.right <= root.right + 0.5.dp && r.bottom <= root.bottom + 0.5.dp)
        }
        for (i in tags.indices) for (j in i + 1 until tags.size) {
            assertTrue("$name: ${tags[i]} overlaps ${tags[j]}", !overlaps(cards.getValue(tags[i]), cards.getValue(tags[j])))
        }
        capture("navi_camera_$name")
    }

    private val cardTags = listOf("navi_maneuver", "navi_eta", "navi_media_own", "navi_speed")

    /** 450 m before a 70 camera at 82 km/h: badge with limit and distance, red (over the limit). */
    private fun cameraBadge(name: String) {
        show(sessionAt(500.0, 82f) { it.copy(camera = CameraAhead(camera(), 450.0)) })
        rule.onNodeWithTag("navi_camera", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_camera_limit", useUnmergedTree = true).assertTextEquals("70")
        rule.onNodeWithTag("navi_camera_distance", useUnmergedTree = true).assertTextEquals("450 m")
        assertLayout(name, cardTags + "navi_camera")
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun camera_800x480() = cameraBadge("800x480")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun camera_800x314() = cameraBadge("800x314")
    @Test fun camera_1280x720() = cameraBadge("1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun camera_1920x720() = cameraBadge("1920x720")
    @Test @Config(qualifiers = "w540dp-h960dp-port-mdpi") fun camera_portrait_540x960() = cameraBadge("portrait_540x960")

    /** Inside an average-speed section: limit sign and the running average; no separate camera badge. */
    private fun averageChip(name: String) {
        show(sessionAt(1_600.0, 74f) { it.copy(averageSpeed = AverageSpeedZone("test-sec", 70, 68.4f, 2_400.0), camera = CameraAhead(camera(), 300.0)) })
        rule.onNodeWithTag("navi_average", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_average_value", useUnmergedTree = true).assertTextEquals("68 km/sa")
        rule.onNodeWithTag("navi_camera", useUnmergedTree = true).assertDoesNotExist()
        assertLayout("average_$name", cardTags + "navi_average")
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun average_800x480() = averageChip("800x480")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun average_800x314() = averageChip("800x314")
    @Test fun average_1280x720() = averageChip("1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun average_1920x720() = averageChip("1920x720")

    /** GPS lost in the tunnel: "Tünel" pill over the map, clear of the cards. Speed hidden (nothing measured). */
    private fun tunnel(name: String) {
        show(sessionAt(1_200.0, 0f) { it.copy(deadReckoning = true, inTunnel = true, speedKmh = null, camera = CameraAhead(camera(), 700.0)) })
        rule.onNodeWithTag("navi_tunnel", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_speed", useUnmergedTree = true).assertDoesNotExist()
        assertLayout("tunnel_$name", listOf("navi_maneuver", "navi_eta", "navi_media_own", "navi_camera", "navi_tunnel"))
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun tunnel_800x480() = tunnel("800x480")
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun tunnel_800x314() = tunnel("800x314")
    @Test fun tunnel_1280x720() = tunnel("1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun tunnel_1920x720() = tunnel("1920x720")

    /** Offline with a reroute pending (and in a tunnel): status pill over the map, clear of every card and the host pill. */
    private fun offline(name: String, tunnel: Boolean) {
        show(
            sessionAt(1_200.0, 40f) {
                it.copy(offline = true, reroutePending = true, deadReckoning = tunnel, inTunnel = tunnel, speedKmh = if (tunnel) null else 40f)
            },
        )
        rule.onNodeWithTag("navi_offline", useUnmergedTree = true).assertIsDisplayed()
        // Guidance goes on: the maneuver and the arrival time from the loaded route stay on screen.
        rule.onNodeWithTag("navi_maneuver", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_arrival", useUnmergedTree = true).assertIsDisplayed()
        val tags = listOf("navi_maneuver", "navi_eta", "navi_media_own", "navi_offline") + (if (tunnel) listOf("navi_tunnel") else listOf("navi_speed"))
        assertLayout("offline_${name}_${if (tunnel) "tunnel" else "road"}", tags)
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun offline_800x480() = offline("800x480", tunnel = false)
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun offlineInTunnel_800x480() = offline("800x480", tunnel = true)
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun offline_800x314() = offline("800x314", tunnel = false)
    @Test fun offline_1280x720() = offline("1280x720", tunnel = true)
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun offline_1920x720() = offline("1920x720", tunnel = false)

    @Test fun online_noOfflinePill() {
        show(sessionAt(500.0, 50f) { it })
        rule.onNodeWithTag("navi_offline", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun noCameraNoZone_noBadge_noPill() {
        show(sessionAt(500.0, 50f) { it })
        rule.onNodeWithTag("navi_camera", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("navi_average", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("navi_tunnel", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun distanceText() {
        assertEquals("450 m", cameraDistanceText(447.0))
        assertEquals("10 m", cameraDistanceText(2.0))
        assertEquals("1,0 km", cameraDistanceText(1_000.0))
        assertEquals("1,3 km", cameraDistanceText(1_260.0))
    }
}
