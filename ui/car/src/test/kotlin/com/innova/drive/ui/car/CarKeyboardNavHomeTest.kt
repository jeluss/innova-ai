package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.navigation.NavigationEngine
import com.innova.drive.ui.car.fakes.CarNavData
import com.innova.drive.ui.car.fakes.FakeFavorites
import com.innova.drive.ui.car.fakes.FakeNavigationRepository
import com.innova.drive.ui.car.fakes.FakeNavigationSession
import com.innova.drive.ui.car.fakes.FakePlaceSearch
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSecrets
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavPhase
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.ui.FoldedMediaWidth
import com.innova.drive.ui.car.ui.FrameInsets
import com.innova.drive.ui.car.ui.LetterRows
import com.innova.drive.ui.car.ui.LocalCarZone
import com.innova.drive.ui.car.ui.NavContent
import com.innova.drive.ui.car.ui.carKeyboardKeyHeight
import com.innova.drive.ui.car.ui.hasHostDock
import com.innova.drive.ui.car.ui.homeGuidanceSplit
import com.innova.drive.ui.car.ui.navOverlay
import com.innova.drive.ui.car.ui.navScreenContent
import java.io.File
import java.util.TimeZone
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-car feedback 2026-12-16 (CN7): car keyboard stability / hit areas, Home while guiding (map split / guidance
 * card), the folded corner media card and navigation-screen fixes. Robolectric only — not real-car verification.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarKeyboardNavHomeTest {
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

    private fun activeSession(): NavSession {
        val p = NavigationEngine.progress(CarNavData.main, CarNavData.main.path[1], 0, CarNavData.now.toEpochMilli())
        return NavSession(CarNavData.dest, CarNavData.main, p, position = CarNavData.main.path[1], headingDegrees = 40f, speedKmh = 54f)
    }

    private fun show(
        nav: CarNavState,
        session: FakeNavigationSession = FakeNavigationSession(),
        search: FakePlaceSearch = FakePlaceSearch(),
        routes: FakeNavigationRepository = FakeNavigationRepository(),
        playing: Boolean = false,
        insets: PaddingValues = PaddingValues(0.dp),
        reserved: DpSize = DpSize.Zero,
    ) {
        rule.setContent {
            TimeZone.setDefault(TimeZone.getTimeZone(TestData.zone))
            CompositionLocalProvider(LocalCarZone provides TestData.zone) {
                CarApp(
                    deps = fakeDeps(
                        navigation = routes, navSession = session, placeSearch = search, secrets = FakeSecrets(),
                        favorites = FakeFavorites(listOf(FavoriteLocation(1, FavoriteKind.HOME, "Ev", CarNavData.destination, "Örnek Mahallesi"))),
                        safety = FakeSafetyController(SafetyStates.parked),
                    ),
                    playback = if (playing) FakePlayback(samplePlaying()) else FakePlayback(),
                    clock = flowOf(TestData.now),
                    visibleInsets = insets,
                    nav = nav,
                    showStatusClock = reserved == DpSize.Zero,
                    topEndReserved = reserved,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()
    private fun keyBounds(label: String) = rule.onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()

    private fun openKeyboard() {
        rule.onNodeWithTag("navi_search").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("car_keyboard").assertIsDisplayed()
    }

    // ---------------- keyboard

    @Test fun keyboardLayoutDoesNotMoveWhileTypingOrWhenResultsArrive() {
        val search = FakePlaceSearch(listOf(SearchResult("a", "Örnek Caddesi", "Kadıköy", CarNavData.destination, 2_000.0, false)))
        show(CarNavState(CarSection.NAV), search = search)
        openKeyboard()
        val board = bounds("car_keyboard")
        val a = keyBounds("a")
        val space = bounds("car_kb_space")
        "örnek ".forEach { c -> if (c == ' ') rule.onNodeWithTag("car_kb_space").performClick() else rule.onNodeWithText(c.toString(), useUnmergedTree = true).performClick() }
        rule.waitForIdle()
        assertEquals(board, bounds("car_keyboard"))
        assertEquals(a, keyBounds("a"))
        assertEquals(space, bounds("car_kb_space"))
        rule.onNodeWithTag("car_kb_submit").performClick()
        rule.waitForIdle()
        assertEquals(listOf("örnek"), search.queries)
    }

    @Test fun lettersAndSymbolsKeepTheSameKeyboardHeight() {
        show(CarNavState(CarSection.NAV))
        openKeyboard()
        val letters = bounds("car_keyboard")
        rule.onNodeWithTag("car_kb_mode").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(letters, bounds("car_keyboard"))
    }

    @Test fun turkishLettersPresent() {
        show(CarNavState(CarSection.NAV))
        openKeyboard()
        listOf("ç", "ğ", "ı", "ö", "ş", "ü", "i").forEach { rule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
    }

    /** Keys are ≥ 56 dp tall on an 800×480 frame and on the CN7 compact frame (800×314 dp). */
    @Test fun keysAtLeast56dpOn800x480() = assertKeyHeight(56.dp)

    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun keysAtLeast56dpOnCompactFrame() = assertKeyHeight(56.dp)

    private fun assertKeyHeight(min: androidx.compose.ui.unit.Dp) {
        show(CarNavState(CarSection.NAV))
        openKeyboard()
        val cell = bounds("car_kb_space")
        assertTrue("key ${cell.bottom - cell.top} < $min", cell.bottom - cell.top >= min - 0.5.dp)
        val board = bounds("car_keyboard")
        val root = rule.onRoot().getBoundsInRoot()
        assertTrue("keyboard leaves the screen", board.bottom <= root.bottom + 0.5.dp && board.top >= root.top)
    }

    /** Hit areas of neighbouring keys touch: a tap between two key faces still lands on a key. */
    @Test fun keyHitAreasHaveNoGaps() {
        show(CarNavState(CarSection.NAV))
        openKeyboard()
        val row = LetterRows[0].map { it.toString() }
        // The clickable cell is the Text's parent; compare via the cells' semantics bounds (merged tree).
        val cells = row.map { rule.onNodeWithText(it).getBoundsInRoot() }
        cells.zipWithNext().forEach { (l, r) -> assertEquals(0f, (r.left - l.right).value, 0.6f) }
        val q = cells.first()
        val a = rule.onNodeWithText("a").getBoundsInRoot()
        assertEquals(0f, (a.top - q.bottom).value, 0.6f)
    }

    /** Before: the typing layer only painted a background, taps around the keys reached the list / map underneath. */
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun tapsAroundTheKeyboardNeverReachTheListUnderIt() {
        val routes = FakeNavigationRepository()
        show(CarNavState(CarSection.NAV), routes = routes)
        val home = bounds("navi_home")
        openKeyboard()
        val board = bounds("car_keyboard_overlay")
        assertTrue("overlay must cover the Ev row", home.top >= board.top && home.bottom <= board.bottom)
        rule.onRoot().performTouchInput { click(Offset(((home.left + home.right) / 2).toPx(), ((home.top + home.bottom) / 2).toPx())) }
        rule.waitForIdle()
        assertTrue(routes.requests.isEmpty())
        rule.onNodeWithTag("car_keyboard").assertIsDisplayed()
    }

    @Test fun carBackClosesKeyboardFirst() {
        val nav = CarNavState(CarSection.NAV)
        show(nav)
        openKeyboard()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag("car_keyboard").assertDoesNotExist()
        assertEquals(CarSection.NAV, nav.section)
    }

    @Test fun keyHeightRule() {
        assertEquals(64.dp, carKeyboardKeyHeight(400.dp))
        assertEquals(59.5.dp, carKeyboardKeyHeight(238.dp))
        assertEquals(44.dp, carKeyboardKeyHeight(120.dp))
    }

    // ---------------- navigation screen

    @Test fun navContentOrder() {
        val preview = CarNavPhase.Planning(CarNavData.dest)
        assertEquals(NavContent.StopPicker, navScreenContent(true, true, true, preview))
        // "Yol tarifi" while guiding: the new plan is shown, not hidden behind the guidance.
        assertEquals(NavContent.Phase(preview), navScreenContent(false, true, true, preview))
        assertEquals(NavContent.Guidance, navScreenContent(false, true, true, CarNavPhase.Pick))
        assertEquals(NavContent.MissingKey, navScreenContent(false, false, false, preview))
        assertEquals(NavContent.Phase(CarNavPhase.Pick), navScreenContent(false, false, true, CarNavPhase.Pick))
    }

    @Test fun hostDockRule() {
        assertFalse(hasHostDock(FrameInsets(0.dp, 0.dp, 0.dp, 0.dp)))
        assertFalse(hasHostDock(FrameInsets(0.dp, 60.dp, 0.dp, 0.dp))) // top band = "Menü" strip, not a dock
        assertTrue(hasHostDock(FrameInsets(0.dp, 0.dp, 0.dp, 56.dp)))
        assertTrue(hasHostDock(FrameInsets(72.dp, 0.dp, 0.dp, 0.dp)))
    }

    @Test fun foldedMediaCardIsSmallAndToggles() {
        val o = navOverlay(700.dp, 400.dp, DpSize.Zero, compact = false, mediaHeight = 64.dp, hasMedia = true, mediaFolded = true)
        assertEquals(FoldedMediaWidth, o.mediaWidth)
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true)
        rule.onNodeWithTag("navi_media_fold", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("navi_media_folded", useUnmergedTree = true).assertIsDisplayed()
        val w = bounds("navi_media_folded")
        assertTrue(w.right - w.left <= FoldedMediaWidth + 1.dp)
        rule.onNodeWithTag("navi_media_unfold", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("navi_media_open", useUnmergedTree = true).assertIsDisplayed()
    }

    /** Android Auto draws its own dock (here: 64 dp at the bottom) → the guidance media card starts folded. */
    @Test fun mediaCardFoldedByDefaultUnderHostDock() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true, insets = PaddingValues(bottom = 64.dp))
        rule.onNodeWithTag("navi_media_folded", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_eta").assertIsDisplayed()
        capture("navi_active_dock_folded_800x480")
    }

    // ---------------- Home while guiding

    @Test fun splitRule() {
        // 800×480 head unit content (~656×396 dp): map ≈ 60 %.
        val s = homeGuidanceSplit(656.dp, 396.dp, 12.dp)
        assertTrue(s.sideBySide)
        assertTrue(s.mapWidth / 656.dp in 0.58f..0.66f)
        // 1920×720: map 60–70 %, panel capped.
        val u = homeGuidanceSplit(1776.dp, 636.dp, 12.dp)
        assertTrue(u.sideBySide)
        assertEquals(640.dp, u.panelWidth)
        // Split window / portrait: stacked guidance card.
        assertFalse(homeGuidanceSplit(416.dp, 396.dp, 12.dp).sideBySide)
        assertFalse(homeGuidanceSplit(520.dp, 900.dp, 12.dp).sideBySide)
    }

    private fun assertHomeGuidance(name: String, sideBySide: Boolean) {
        val nav = CarNavState(CarSection.HOME)
        show(nav, session = FakeNavigationSession(activeSession()), playing = true)
        rule.onNodeWithTag("home_guidance").assertIsDisplayed()
        // The small status-row chip is gone on Home: the card / pane shows the guidance.
        rule.onAllNodesWithTag("navi_chip").assertCountEquals(0)
        rule.onNodeWithTag("home_nav_distance", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("home_nav_street", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("home_nav_eta", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("home_hero", useUnmergedTree = true).assertExists()
        if (sideBySide) {
            val map = bounds("home_nav_map")
            val root = bounds("home_guidance")
            val share = (map.right - map.left) / (root.right - root.left)
            assertTrue("$name: map share $share", share in 0.55f..0.72f)
            // Drawn route preview, no second map (GL map or its Robolectric sketch) on Home.
            rule.onNodeWithTag("home_route_preview", useUnmergedTree = true).assertIsDisplayed()
            rule.onNodeWithTag("route_sketch", useUnmergedTree = true).assertDoesNotExist()
            capture("home_nav_$name")
            rule.onNodeWithTag("home_nav_open").performClick()
        } else {
            capture("home_nav_$name")
            rule.onNodeWithTag("home_nav_card_active").performClick()
        }
        rule.waitForIdle()
        assertEquals(CarSection.NAV, nav.section)
    }

    @Test fun homeGuidance_800x480() = assertHomeGuidance("800x480", sideBySide = true)
    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun homeGuidance_800x314() = assertHomeGuidance("800x314", sideBySide = true)
    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun homeGuidance_1280x720() = assertHomeGuidance("1280x720", sideBySide = true)
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun homeGuidance_1920x720() = assertHomeGuidance("1920x720", sideBySide = true)
    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun homeGuidance_split_560x480() = assertHomeGuidance("split_560x480", sideBySide = false)
    @Test @Config(qualifiers = "w540dp-h960dp-port-mdpi") fun homeGuidance_portrait_540x960() = assertHomeGuidance("portrait_540x960", sideBySide = false)

    @Test fun homeWithoutGuidanceKeepsDashboard() {
        show(CarNavState(CarSection.HOME), playing = true)
        rule.onNodeWithTag("home_guidance").assertDoesNotExist()
        rule.onNodeWithTag("home_v5").assertIsDisplayed()
    }

    // ---------------- screenshots of the guidance screen next to Home's split

    @Test fun shot_nav_800() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true, reserved = DpSize(228.dp, 76.dp))
        capture("navi_active_v2_800x480")
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") fun shot_nav_1280() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true, reserved = DpSize(228.dp, 76.dp))
        capture("navi_active_v2_1280x720")
    }

    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun shot_nav_1920() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true, reserved = DpSize(228.dp, 76.dp))
        capture("navi_active_v2_1920x720")
    }

    @Test fun shot_keyboard_800() {
        show(CarNavState(CarSection.NAV))
        openKeyboard()
        "kadıköy".forEach { rule.onNodeWithText(it.toString(), useUnmergedTree = true).performClick() }
        capture("navi_keyboard_800x480")
    }

    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun shot_keyboard_compact() {
        show(CarNavState(CarSection.NAV))
        openKeyboard()
        capture("navi_keyboard_800x314")
    }

}
