package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.TrackPoint
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeTripRepository
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import java.io.File
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Trip screen: live speed, total km, past trips and a trip's recorded path. TEST-ONLY data. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
class CarTripHistoryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val past = listOf(
        TestData.trip.copy(id = 11, endedAt = TestData.now.minusSeconds(3_600), startedAt = TestData.now.minusSeconds(7_200), distanceMeters = 18_400.0, movingDuration = Duration.ofMinutes(31)),
        TestData.trip.copy(id = 12, endedAt = TestData.now.minusSeconds(90_000), startedAt = TestData.now.minusSeconds(93_000), distanceMeters = 6_200.0, movingDuration = Duration.ofMinutes(14)),
    )
    private val track = (0..20).map { i -> TrackPoint(GeoPoint(41.0 + i * 0.002, 29.0 + (i % 5) * 0.001), i * 10_000L, 40f + i) }

    private fun show(repo: FakeTripRepository) {
        rule.setContent { TestCarApp(fakeDeps(trip = repo), CarNavState(CarSection.TRIP), FakePlayback()) }
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun liveSpeedAndTotalKm() {
        show(FakeTripRepository(trip = TestData.trip.copy(currentSpeedKmh = 63f), past = past))
        rule.onNodeWithTag("trip_speed_now", useUnmergedTree = true).assertIsDisplayed()
        // 32,6 (running) + 18,4 + 6,2 = 57,2 km
        rule.onNodeWithText("57,2 km", useUnmergedTree = true).assertIsDisplayed()
        capture("trip_now_1280x720")
    }

    @Test fun historyListAndTripPath() {
        show(FakeTripRepository(past = past, tracks = mapOf(11L to track)))
        rule.onNodeWithText("Geçmiş").performClick()
        rule.onNodeWithTag("trip_row_11").assertIsDisplayed()
        rule.onNodeWithTag("trip_row_12").assertIsDisplayed()
        capture("trip_history_1280x720")
        rule.onNodeWithTag("trip_row_11").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("trip_detail").assertIsDisplayed()
        rule.onNodeWithTag("route_sketch", useUnmergedTree = true).assertIsDisplayed()
        capture("trip_detail_1280x720")
    }

    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun historyDetailSplit() {
        show(FakeTripRepository(past = past, tracks = mapOf(11L to track)))
        rule.onNodeWithText("Geçmiş").performClick()
        rule.onNodeWithTag("trip_row_11").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("trip_detail").assertIsDisplayed()
        capture("trip_detail_split_560x480")
    }
}
