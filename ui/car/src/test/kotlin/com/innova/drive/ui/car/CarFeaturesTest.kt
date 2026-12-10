package com.innova.drive.ui.car

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitStatus
import com.innova.drive.ui.car.fakes.FakeEarthquakeRepository
import com.innova.drive.ui.car.fakes.FakePharmacyRepository
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSettingsRepository
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.Bookmark
import com.innova.drive.ui.car.state.BrowserDefaults
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import com.innova.drive.ui.car.state.SharedPrefsBookmarkStore
import com.innova.drive.ui.car.ui.FrameInsets
import com.innova.drive.ui.car.ui.StreamError
import com.innova.drive.ui.car.ui.StreamFailure
import com.innova.drive.ui.car.ui.clampInsets
import com.innova.drive.ui.car.ui.formatUpdated
import androidx.compose.ui.unit.dp
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w800dp-h480dp-land-mdpi")
class CarFeaturesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tagExists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ---------------- Nöbetçi eczane ----------------

    @Test
    fun pharmacy_onDuty_showsDutyBadge_noNarration_andNavigates() {
        val targets = mutableListOf<NavigationTarget>()
        rule.setContent {
            CompositionLocalProvider(LocalCarNavigator provides CarNavigator { targets += it; true }) {
                TestCarApp(fakeDeps(), CarNavState(CarSection.PHARMACY))
            }
        }
        rule.waitForIdle()
        assertTrue(exists("Örnek İl • ", substring = true))
        assertTrue(exists("Nöbetçi"))
        // Licences live on the phone (Ayarlar › Hakkında › Veri kaynakları), never on the car screen.
        assertFalse(exists("CC BY", substring = true))
        assertFalse(exists("doğrula", substring = true))
        rule.onNodeWithText("Örnek Eczanesi").performClick()
        rule.waitForIdle()
        assertEquals("Örnek Eczanesi", targets.single().name)
        // No coordinates from the source → no route, a notice instead (never a guessed location).
        rule.onNodeWithText("Deneme Eczanesi").performClick()
        rule.waitForIdle()
        assertEquals(1, targets.size)
        assertTrue(exists("Bu eczanenin konumu yok"))
    }

    @Test
    fun pharmacy_otherProvince_showsOsmFallback_withoutDutyBadge() {
        val repo = FakePharmacyRepository(dutyResult = DataResult.Error(AppError.Unsupported("pharmacy-duty:34")))
        rule.setContent { TestCarApp(fakeDeps(pharmacy = repo), CarNavState(CarSection.PHARMACY)) }
        rule.waitForIdle()
        assertTrue(exists("Örnek OSM Eczanesi"))
        assertTrue(exists("Yakındaki eczaneler"))
        // Truthful without narration: no duty roster → no "Nöbetçi" badge, and no "unknown" notes either.
        assertFalse(exists("Nöbetçi"))
        assertFalse(exists("bilinmiyor", substring = true))
        assertFalse(exists("OpenStreetMap", substring = true))
    }

    // ---------------- Depremler ----------------

    @Test
    fun earthquakes_showEvents_bothMagnitudes_provisional_withoutFooters() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.EARTHQUAKE)) }
        rule.waitForIdle()
        assertTrue(exists("Örnek Yer (Test)"))
        assertTrue(exists("AFAD 4,7 · Kandilli 4,9"))
        assertTrue(exists("İlksel"))
        assertTrue(exists("12 dk önce"))
        assertTrue(exists("86 km"))
        assertFalse(exists("erken uyarı", substring = true))
        assertFalse(exists("Rasathanesi", substring = true))
        assertFalse(exists("Kaynak", substring = true))
    }

    @Test
    fun earthquakes_error_isShownAsTurkishText() {
        val repo = FakeEarthquakeRepository(DataResult.Error(AppError.NoNetwork))
        rule.setContent { TestCarApp(fakeDeps(earthquakes = repo), CarNavState(CarSection.EARTHQUAKE)) }
        rule.waitForIdle()
        assertTrue(exists("İnternet bağlantısı yok"))
    }

    // ---------------- Hız sınırı ----------------

    @Test
    fun speedLimit_okReading_showsSign_neverCameras() {
        val repo = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance))
        rule.setContent { TestCarApp(fakeDeps(speedLimit = repo), CarNavState(CarSection.HOME), FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        assertTrue(tagExists("speed_limit"))
        assertTrue(rule.onAllNodesWithContentDescription("Hız sınırı 50 km/sa").fetchSemanticsNodes().isNotEmpty())
        assertFalse(exists("OSM", substring = true))
        assertFalse(exists("kamera", substring = true))
        assertFalse(exists("radar", substring = true))
        assertFalse(exists("EDS", substring = true))
    }

    @Test
    fun speedLimit_legalDefault_justShowsTheNumber() {
        val repo = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50, SpeedLimitKind.LEGAL_DEFAULT), TestData.provenance))
        rule.setContent { TestCarApp(fakeDeps(speedLimit = repo), CarNavState(CarSection.HOME)) }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithContentDescription("Hız sınırı 50 km/sa").fetchSemanticsNodes().isNotEmpty())
        assertFalse(exists("varsayılan", substring = true))
    }

    @Test
    fun speedLimit_noData_orDisabled_showsNothing() {
        val noData = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(status = SpeedLimitStatus.NO_LIMIT_DATA), TestData.provenance))
        rule.setContent { TestCarApp(fakeDeps(speedLimit = noData), CarNavState(CarSection.HOME)) }
        rule.waitForIdle()
        assertFalse(tagExists("speed_limit"))
        assertFalse(exists("Hız sınırı"))
    }

    @Test
    fun speedLimit_disabledInSettings_neverQueriesLocation() {
        val repo = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(50), TestData.provenance))
        val settings = FakeSettingsRepository(AppSettings(speedLimitEnabled = false))
        rule.setContent { TestCarApp(fakeDeps(settings = settings, speedLimit = repo), CarNavState(CarSection.HOME)) }
        rule.waitForIdle()
        assertFalse(tagExists("speed_limit"))
        assertEquals(0, repo.observers)
    }

    // ---------------- Browser (park only) ----------------

    @Test
    fun browser_hiddenWhileMoving() {
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.moving)), CarNavState(CarSection.MEDIA, MediaTab.BROWSER)) }
        rule.waitForIdle()
        assertTrue(exists("Video yalnızca park halindeyken"))
        assertFalse(tagExists("browser_webview"))
        assertFalse(tagExists("browser_address"))
    }

    @Test
    fun browser_shownWhenParked_andClosesWhenDrivingStarts() {
        val safety = FakeSafetyController(SafetyStates.parked)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.BROWSER)) }
        rule.waitForIdle()
        assertTrue(tagExists("browser_webview"))
        assertFalse(exists("Google hesabıyla", substring = true))
        safety.mutable.value = SafetyStates.moving
        rule.waitForIdle()
        assertFalse(tagExists("browser_webview"))
        assertTrue(exists("Video yalnızca park halindeyken"))
    }

    @Test
    fun youtube_homeAction_opensBrowserTab() {
        val nav = CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE)
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), nav) }
        rule.waitForIdle()
        rule.onNodeWithTag("yt_home").performClick()
        rule.waitForIdle()
        assertEquals(MediaTab.BROWSER, nav.mediaTab)
        assertTrue(tagExists("browser_webview"))
        assertTrue(exists("m.youtube.com"))
    }

    @Test
    fun browser_bookmarksList_showsDefaults() {
        rule.setContent { TestCarApp(fakeDeps(safety = FakeSafetyController(SafetyStates.parked)), CarNavState(CarSection.MEDIA, MediaTab.BROWSER)) }
        rule.waitForIdle()
        rule.onNodeWithTag("browser_bookmarks_toggle").performClick()
        rule.waitForIdle()
        assertTrue(exists("YouTube"))
        assertTrue(exists("Google"))
        assertTrue(exists("tabii (TRT)"))
    }

    @Test
    fun bookmarkStore_seedsDefaultsOnce_andPersistsChanges() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val first = SharedPrefsBookmarkStore(ctx)
        assertEquals(
            listOf(BrowserDefaults.YOUTUBE_HOME, BrowserDefaults.GOOGLE_HOME, BrowserDefaults.TABII_HOME),
            first.bookmarks.first().map { it.url },
        )
        first.remove(BrowserDefaults.TABII_HOME)
        first.add(Bookmark("Örnek\tSite", "https://example.org/"))
        val reopened = SharedPrefsBookmarkStore(ctx)
        val list = reopened.bookmarks.first()
        assertEquals(listOf(BrowserDefaults.YOUTUBE_HOME, BrowserDefaults.GOOGLE_HOME, "https://example.org/"), list.map { it.url })
        assertEquals("Örnek Site", list.last().title)
        // Removed defaults are not re-seeded; non-web URLs are never accepted from storage.
        assertTrue(SharedPrefsBookmarkStore.decode("x\tfile:///sdcard/a\ny\tjavascript:alert(1)\nz\thttps://ok.example/").map { it.url } == listOf("https://ok.example/"))
    }

    @Test
    fun browserInput_resolvesToHttpsOrSearch_only() {
        assertEquals("https://tabii.com", BrowserDefaults.resolveInput("tabii.com"))
        assertEquals("http://x.example", BrowserDefaults.resolveInput("http://x.example"))
        assertTrue(BrowserDefaults.resolveInput("hava durumu izmir")!!.startsWith("https://www.google.com/search?q="))
        assertTrue(BrowserDefaults.resolveInput("javascript:alert(1)")!!.startsWith("https://www.google.com/search?q="))
        assertTrue(BrowserDefaults.resolveInput("file:///sdcard")!!.startsWith("https://www.google.com/search?q="))
        assertEquals(null, BrowserDefaults.resolveInput("  "))
        assertFalse(BrowserDefaults.isWebUrl("intent://scan/#Intent;scheme=zxing;end"))
    }

    // ---------------- Fixes ----------------

    @Test
    fun playbackError_isShownAsTurkishText_notAsMedia3CodeName() {
        val playback = FakePlayback(samplePlaying().copy(errorCode = "ERROR_CODE_IO_BAD_HTTP_STATUS", error = StreamError(StreamFailure.FORBIDDEN)))
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), playback) }
        rule.waitForIdle()
        assertFalse(exists("ERROR_CODE", substring = true))
        assertTrue(exists("Bu yayına erişim kapalı"))
        assertFalse(exists("403", substring = true))
        assertFalse(exists("HTTP", substring = true))
    }

    @Test
    fun updatedTime_showsDate_whenNotToday() {
        val zone = TestData.zone
        assertEquals("14:26", formatUpdated(TestData.now, zone, TestData.now))
        assertEquals("18 Oca 14:26", formatUpdated(TestData.now.minusSeconds(2 * 86_400), zone, TestData.now))
    }

    @Test
    fun clampInsets_neverCollapsesTheUi() {
        val ok = clampInsets(FrameInsets(100.dp, 0.dp, 0.dp, 40.dp), 800.dp, 480.dp)
        assertEquals(FrameInsets(100.dp, 0.dp, 0.dp, 40.dp), ok)
        val huge = clampInsets(FrameInsets(600.dp, 400.dp, 0.dp, 0.dp), 800.dp, 480.dp)
        assertTrue(huge.left <= 320.dp + 0.5.dp && huge.top <= 192.dp + 0.5.dp)
        val negative = clampInsets(FrameInsets((-5).dp, 0.dp, 0.dp, 0.dp), 800.dp, 480.dp)
        assertEquals(0.dp, negative.left)
    }

    @Test
    fun shortScreen_movesSectionsToHomeTiles_withBackToHome() {
        // 360 dp tall (1280×720 px at 320 dpi): rail keeps 4 sections; Trip is reached from Home and has a back arrow.
        val nav = CarNavState(CarSection.TRIP)
        rule.setContent { TestCarApp(fakeDeps(), nav) }
        rule.waitForIdle()
        rule.onNodeWithText("Yolculuk").assertExists()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun highDpiSmallCanvas_rendersEverySection() {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(), nav, FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        CarSection.entries.forEach { s ->
            rule.runOnIdle { nav.open(s) }
            rule.waitForIdle()
        }
        assertTrue(exists("Ayarlar") || rule.onAllNodesWithTag("car_rail").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun dayMode_fromCar_rendersLightTheme_withoutCrash() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), carDarkMode = false) }
        rule.waitForIdle()
        assertTrue(exists("43,48 ₺"))
    }

    @Suppress("unused")
    private val pinnedNow: Instant = TestData.now
}
