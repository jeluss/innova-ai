package com.innova.drive.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.navigation.NavigationEngine
import com.innova.drive.ui.car.fakes.CarNavData
import com.innova.drive.ui.car.fakes.FakeExternalMedia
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
import com.innova.drive.ui.car.state.MediaTab
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** INNOVA navigation on the car screen + split-screen sizes (Android Auto gives the app a narrower window). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
class CarNavTest {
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

    private val spotify = ExternalPlayback(
        packageName = "com.spotify.music", appName = "Spotify", title = "Gece Yolu (Akustik)", artist = "Örnek Sanatçı",
        album = "Örnek Albüm", durationMs = 214_000, positionMs = 61_000, isPlaying = true, canPlayPause = true,
        canSkipNext = true, canSkipPrevious = true, artworkKey = null,
    )

    private fun activeSession(): NavSession {
        val p = NavigationEngine.progress(CarNavData.main, CarNavData.main.path[1], 0, CarNavData.now.toEpochMilli())
        return NavSession(CarNavData.dest, CarNavData.main, p, position = CarNavData.main.path[1], headingDegrees = 40f, speedKmh = 54f)
    }

    private fun show(
        nav: CarNavState,
        session: FakeNavigationSession = FakeNavigationSession(),
        search: FakePlaceSearch = FakePlaceSearch(),
        routes: FakeNavigationRepository = FakeNavigationRepository(),
        secrets: FakeSecrets = FakeSecrets(),
        external: FakeExternalMedia = FakeExternalMedia(),
        playing: Boolean = false,
        moving: Boolean = false,
        favorites: FakeFavorites = FakeFavorites(listOf(FavoriteLocation(1, FavoriteKind.HOME, "Ev", CarNavData.destination, "Örnek Mahallesi"))),
    ) {
        rule.setContent {
            TestCarApp(
                fakeDeps(
                    navigation = routes, navSession = session, placeSearch = search, secrets = secrets, external = external,
                    favorites = favorites, safety = FakeSafetyController(if (moving) SafetyStates.moving else SafetyStates.parked),
                ),
                nav,
                if (playing) FakePlayback(samplePlaying()) else FakePlayback(),
            )
        }
    }

    // ---------------- behaviour

    @Test fun railHasNavigationAndTrip() {
        show(CarNavState(CarSection.HOME))
        rule.onNodeWithContentDescription("Navigasyon").assertIsDisplayed()
        rule.onNodeWithContentDescription("Yolculuk").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun railKeepsTripOnShortScreens() {
        show(CarNavState(CarSection.HOME))
        rule.onNodeWithContentDescription("Yolculuk").assertIsDisplayed()
    }

    @Test fun searchPlansAndStartsSharedSession() {
        val session = FakeNavigationSession()
        val search = FakePlaceSearch(listOf(SearchResult("a", "Örnek Caddesi", "Kadıköy", CarNavData.destination, 2_000.0, false)))
        val routes = FakeNavigationRepository()
        val nav = CarNavState(CarSection.NAV)
        show(nav, session, search, routes)
        rule.onNodeWithTag("navi_search").performClick()
        "örnek".forEach { c -> rule.onNodeWithText(c.toString(), useUnmergedTree = true).performClick() }
        rule.onNodeWithText("Ara", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("örnek"), search.queries)
        rule.onNodeWithTag("navi_result_a").performClick()
        rule.waitForIdle()
        assertEquals(1, routes.requests.size)
        rule.onNodeWithTag("navi_route_1").assertIsDisplayed()
        rule.onNodeWithTag("navi_start").performClick()
        rule.waitForIdle()
        assertNotNull(session.session.value)
        rule.onNodeWithTag("navi_active").assertIsDisplayed()
    }

    @Test fun keyboardLockedWhileMovingButFavoritesWork() {
        val routes = FakeNavigationRepository()
        show(CarNavState(CarSection.NAV), routes = routes, moving = true)
        rule.onNodeWithText("Araç dururken yazılabilir", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_home").performClick()
        rule.waitForIdle()
        assertEquals(1, routes.requests.size)
    }

    @Test fun missingKeyShowsSettingsHint() {
        show(CarNavState(CarSection.NAV), secrets = FakeSecrets(null))
        rule.onNodeWithText("TomTom anahtarı gerekli").assertIsDisplayed()
    }

    @Test fun navChipOnOtherScreensWhileGuiding() {
        val nav = CarNavState(CarSection.WEATHER)
        show(nav, session = FakeNavigationSession(activeSession()))
        rule.onNodeWithTag("navi_chip").performClick()
        assertEquals(CarSection.NAV, nav.section)
    }

    @Test fun spotifyControlsInMediaBarOutsideMediaTab() {
        val ext = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify)
        show(CarNavState(CarSection.FUEL), external = ext)
        rule.onNodeWithTag("media_bar_external").assertIsDisplayed()
    }

    @Test fun guidancePanelHasMediaAndStop() {
        val session = FakeNavigationSession(activeSession())
        show(CarNavState(CarSection.NAV), session = session, playing = true)
        rule.onNodeWithTag("navi_maneuver").assertIsDisplayed()
        rule.onNodeWithTag("maneuver_glyph", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_signpost", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_speed", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_progress", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("navi_media_own").assertIsDisplayed()
        rule.onNodeWithTag("navi_stop").performClick()
        assertTrue(session.session.value == null)
    }

    @Test fun addStopDuringGuidanceFromCategory() {
        val session = FakeNavigationSession(activeSession())
        show(CarNavState(CarSection.NAV), session = session)
        rule.onNodeWithTag("navi_add_stop").performClick()
        rule.onNodeWithTag("navi_stop_cat_FUEL").performClick()
        rule.waitForIdle()
        val first = TestData.places.first()
        rule.onNodeWithTag("navi_stop_place_${first.id}").performClick()
        rule.waitForIdle()
        assertEquals(listOf(first.name), session.addedStops.map { it.name })
        rule.onNodeWithTag("navi_next_stop", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun previewStopIsReplannedThroughWaypoint() {
        val routes = FakeNavigationRepository()
        show(CarNavState(CarSection.NAV), routes = routes)
        rule.onNodeWithTag("navi_home").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("navi_add_stop").performClick()
        rule.onNodeWithTag("navi_stop_cat_CAFE").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("navi_stop_place_${TestData.places.first().id}").performClick()
        rule.waitForIdle()
        assertEquals(2, routes.requests.size)
        assertEquals(listOf(TestData.places.first().location), routes.requests.last().waypoints)
        rule.onNodeWithTag("navi_stop_0").assertIsDisplayed()
    }

    @Test fun savedPlacesListedAndVoiceButtonShown() {
        val saved = com.innova.drive.ui.car.fakes.FakeSavedPlaces(listOf(com.innova.drive.core.model.SavedPlace(7, "Annem", CarNavData.destination)))
        rule.setContent {
            TestCarApp(
                fakeDeps(navigation = FakeNavigationRepository(), navSession = FakeNavigationSession(), secrets = FakeSecrets(), savedPlaces = saved,
                    safety = FakeSafetyController(SafetyStates.moving)),
                CarNavState(CarSection.NAV),
            )
        }
        rule.onNodeWithTag("navi_saved_7").assertIsDisplayed()
        // Voice search is the way to search while moving.
        rule.onNodeWithTag("navi_voice").assertIsDisplayed()
    }

    /** CN7 + Android Auto dock: the Spotify tab must still show previous / play / next. */
    @Test @Config(qualifiers = "w800dp-h300dp-land-mdpi") fun spotifyControlsVisibleOnShortFrame() {
        rule.setContent {
            TestCarApp(
                fakeDeps(
                    spotify = com.innova.drive.ui.car.fakes.FakeSpotifyController(com.innova.drive.core.model.SpotifyConnectionState.NOT_CONFIGURED),
                    external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify),
                ),
                CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY),
            )
        }
        rule.waitForIdle()
        rule.onNodeWithTag("ext_transport").assertIsDisplayed()
        rule.onNodeWithContentDescription("Sonraki", useUnmergedTree = true).assertIsDisplayed()
        capture("spotify_short_800x300")
    }

    // ---------------- map-first layout: cards vs. Android Auto's "Menü" pill, the media card and each other

    private val pill = androidx.compose.ui.unit.DpSize(228.dp, 76.dp)

    private fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()

    private fun overlaps(a: androidx.compose.ui.unit.DpRect, b: androidx.compose.ui.unit.DpRect) =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    /** Guidance with music playing and the host pill: no card under the pill, no card on another, all inside. */
    private fun assertGuidanceLayout(name: String) {
        val session = FakeNavigationSession(activeSession())
        rule.setContent {
            TestCarApp(
                fakeDeps(navigation = FakeNavigationRepository(), navSession = session, secrets = FakeSecrets(), safety = FakeSafetyController(SafetyStates.moving)),
                CarNavState(CarSection.NAV), FakePlayback(samplePlaying()), showStatusClock = false, topEndReserved = pill,
            )
        }
        rule.waitForIdle()
        val root = rule.onRoot().getBoundsInRoot()
        val box = androidx.compose.ui.unit.DpRect(root.right - pill.width, root.top, root.right, root.top + pill.height)
        val cards = listOf("navi_maneuver", "navi_eta", "navi_media_own", "navi_speed").associateWith { bounds(it) }
        cards.forEach { (tag, r) ->
            assertTrue("$name: $tag under the host pill", !overlaps(r, box))
            assertTrue("$name: $tag outside the screen", r.left >= root.left && r.right <= root.right + 0.5.dp && r.bottom <= root.bottom + 0.5.dp)
        }
        val tags = cards.keys.toList()
        for (i in tags.indices) for (j in i + 1 until tags.size) {
            assertTrue("$name: ${tags[i]} overlaps ${tags[j]}", !overlaps(cards.getValue(tags[i]), cards.getValue(tags[j])))
        }
        capture("navi_active_pill_$name")
    }

    @Test @Config(qualifiers = "w800dp-h314dp-land-mdpi") fun guidanceLayout_800x314() = assertGuidanceLayout("800x314")
    @Test @Config(qualifiers = "w800dp-h390dp-land-mdpi") fun guidanceLayout_800x390() = assertGuidanceLayout("800x390")
    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun guidanceLayout_800x480() = assertGuidanceLayout("800x480")
    @Test @Config(qualifiers = "w700dp-h480dp-land-mdpi") fun guidanceLayout_cn7_700x480() = assertGuidanceLayout("700x480")
    @Test @Config(qualifiers = "w1024dp-h600dp-land-mdpi") fun guidanceLayout_1024x600() = assertGuidanceLayout("1024x600")
    @Test fun guidanceLayout_1280x720() = assertGuidanceLayout("1280x720")
    @Test @Config(qualifiers = "w1920dp-h720dp-land-mdpi") fun guidanceLayout_1920x720() = assertGuidanceLayout("1920x720")
    @Test @Config(qualifiers = "w2560dp-h720dp-land-mdpi") fun guidanceLayout_2560x720() = assertGuidanceLayout("2560x720")
    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun guidanceLayout_split_560x480() = assertGuidanceLayout("split_560x480")
    @Test @Config(qualifiers = "w540dp-h960dp-port-mdpi") fun guidanceLayout_portrait_540x960() = assertGuidanceLayout("portrait_540x960")

    @Test fun mediaCardOpensNowPlayingAndControlsPlayback() {
        val nav = CarNavState(CarSection.NAV)
        val playback = FakePlayback(samplePlaying())
        rule.setContent {
            TestCarApp(fakeDeps(navigation = FakeNavigationRepository(), navSession = FakeNavigationSession(activeSession()), secrets = FakeSecrets()), nav, playback)
        }
        rule.onNodeWithTag("navi_media_open", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(CarSection.MEDIA, nav.section)
        assertTrue(nav.nowPlayingOpen)
    }

    @Test fun noMediaCardWhenNothingPlays() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()))
        rule.onNodeWithTag("navi_maneuver").assertIsDisplayed()
        rule.onNodeWithTag("navi_media_own").assertDoesNotExist()
        rule.onNodeWithTag("navi_media_external").assertDoesNotExist()
    }

    @Test fun mapFirstScreenHasNoStatusRowTitle() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()))
        // No status row: the maneuver card floats at the top edge of the map.
        assertTrue(bounds("navi_maneuver").top <= 16.dp)
    }

    @Test fun editedQueryHidesOldResults() {
        val search = FakePlaceSearch(listOf(SearchResult("a", "Örnek Caddesi", "Kadıköy", CarNavData.destination, 2_000.0, false)))
        show(CarNavState(CarSection.NAV), search = search)
        rule.onNodeWithTag("navi_search").performClick()
        "örnek".forEach { c -> rule.onNodeWithText(c.toString(), useUnmergedTree = true).performClick() }
        rule.onNodeWithText("Ara", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("navi_result_a").assertIsDisplayed()
        // Back to the keyboard, one more letter, keyboard hidden without "Ara": the old result must not stay listed.
        rule.onNodeWithTag("navi_search").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("k", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Klavyeyi kapat", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("navi_result_a").assertDoesNotExist()
        rule.onNodeWithTag("navi_home").assertIsDisplayed()
    }

    @Test fun oneLetterSearchKeepsKeyboardOpen() {
        val search = FakePlaceSearch()
        show(CarNavState(CarSection.NAV), search = search)
        rule.onNodeWithTag("navi_search").performClick()
        rule.onNodeWithText("k", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Ara", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue(search.queries.isEmpty())
        rule.onNodeWithText("Ara", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun shot_pick_800() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(recentList = listOf(CarNavData.dest)), playing = true)
        capture("navi_pick_800x480")
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun shot_preview_800() {
        show(CarNavState(CarSection.NAV), playing = true)
        rule.onNodeWithTag("navi_home").performClick()
        rule.waitForIdle()
        capture("navi_preview_800x480")
    }

    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun shot_preview_split() {
        show(CarNavState(CarSection.NAV), playing = true)
        rule.onNodeWithTag("navi_home").performClick()
        rule.waitForIdle()
        capture("navi_preview_split_560x480")
    }

    // ---------------- screenshots

    @Test fun shot_pick_1280() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(recentList = listOf(CarNavData.dest)))
        capture("navi_pick_1280x720")
    }

    @Test fun shot_preview_1280() {
        val nav = CarNavState(CarSection.NAV)
        show(nav)
        rule.runOnUiThread { } // composition ready
        rule.onNodeWithTag("navi_home").performClick()
        rule.waitForIdle()
        capture("navi_preview_1280x720")
    }

    @Test fun shot_active_1280() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify))
        capture("navi_active_1280x720")
    }

    @Test @Config(qualifiers = "w800dp-h480dp-land-mdpi") fun shot_active_800() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true)
        capture("navi_active_800x480")
    }

    /** Android Auto split screen on a wide unit: the app gets roughly 2/3 of the width. */
    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun shot_active_split() {
        show(CarNavState(CarSection.NAV), session = FakeNavigationSession(activeSession()), playing = true)
        capture("navi_active_split_560x480")
    }

    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun shot_home_split() {
        show(CarNavState(CarSection.HOME), playing = true)
        capture("split_home_560x480")
    }

    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun shot_media_split() {
        show(CarNavState(CarSection.MEDIA, MediaTab.RADIO), playing = true)
        capture("split_media_560x480")
    }

    @Test @Config(qualifiers = "w560dp-h480dp-land-mdpi") fun shot_trip_split() {
        show(CarNavState(CarSection.TRIP), playing = true)
        capture("split_trip_560x480")
    }

    @Test @Config(qualifiers = "w914dp-h411dp-land-mdpi") fun shot_fuel_with_spotify_bar() {
        show(CarNavState(CarSection.FUEL), external = FakeExternalMedia(MediaSessionAccess.GRANTED, spotify))
        capture("fuel_spotify_bar_914x411")
    }

    @Test fun shot_failed_quota() {
        val routes = FakeNavigationRepository(com.innova.drive.core.model.DataResult.Error(com.innova.drive.core.model.AppError.RateLimited(null)))
        show(CarNavState(CarSection.NAV), routes = routes)
        rule.onNodeWithTag("navi_home").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Bu ayki ücretsiz TomTom kullanımı doldu").assertIsDisplayed()
        capture("navi_error_1280x720")
        CarNavPhase.Pick.hashCode()
    }
}
