package com.innova.drive.ui.car

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.ui.car.fakes.FakeFavorites
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.FakeFuelRepository
import com.innova.drive.ui.car.fakes.FakeTvRepository
import com.innova.drive.ui.car.fakes.FakeYouTubeRepository
import com.innova.drive.ui.car.fakes.FakePlayback
import com.innova.drive.ui.car.fakes.FakeRadioRepository
import com.innova.drive.ui.car.fakes.FakeSafetyController
import com.innova.drive.ui.car.fakes.FakeSpotifyController
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.fakes.fakeDeps
import com.innova.drive.ui.car.fakes.samplePlaying
import com.innova.drive.ui.car.state.CarNavState
import com.innova.drive.ui.car.state.CarSection
import com.innova.drive.ui.car.state.MediaTab
import com.innova.drive.ui.car.ui.VideoGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private const val SMALL = "w800dp-h480dp-land-mdpi"
private const val LARGE = "w1280dp-h720dp-land-mdpi"

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = SMALL)
class CarScreensTest {

    @get:Rule
    val rule = createComposeRule()

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ---------------- Fuel ----------------

    private fun assertFuelLabels() {
        rule.waitForIdle()
        // Row caption: update time for station prices, a two-word kind for averages (never passed off as the station's).
        assertTrue("price kind label in row", exists("Dağıtıcı fiyatı"))
        assertFalse("no narration for plain station prices", exists("İstasyon fiyatı", substring = true))
        assertTrue("update stamp in detail", exists("Güncellendi", substring = true))
        assertFalse("no source footer", exists("Kaynak", substring = true))
        assertTrue("price with ₺ suffix", exists("43,62 ₺"))
        rule.onNodeWithText("Rota").assertIsDisplayed()
        // Narrow panels open the selected station in place, so the last rows may sit below the fold.
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasText("Fiyat bilgisi yok"))
        assertTrue("missing-price label", exists("Fiyat bilgisi yok"))
    }

    @Test
    fun fuel_showsNoPriceAndPriceKind_800x480() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.FUEL)) }
        assertFuelLabels()
    }

    @Test
    @Config(qualifiers = LARGE)
    fun fuel_showsNoPriceAndPriceKind_1280x720() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.FUEL)) }
        assertFuelLabels()
    }

    @Test
    fun fuel_error_showsRetry_andRetryReloads() {
        val repo = FakeFuelRepository(DataResult.Error(AppError.Timeout))
        rule.setContent { TestCarApp(fakeDeps(fuel = repo), CarNavState(CarSection.FUEL)) }
        rule.waitForIdle()
        assertTrue(exists("Sunucu zamanında yanıt vermedi"))
        repo.result = DataResult.Success(TestData.stations, TestData.provenance)
        rule.onNodeWithText("Tekrar dene").performClick()
        rule.waitForIdle()
        assertTrue(exists("Örnek Petrol Kadıköy"))
    }

    @Test
    fun fuel_staleCache_showsOfflineCaption() {
        val repo = FakeFuelRepository(DataResult.Error(AppError.NoNetwork, cached = TestData.stations, cachedProvenance = TestData.provenance))
        rule.setContent { TestCarApp(fakeDeps(fuel = repo), CarNavState(CarSection.FUEL)) }
        rule.waitForIdle()
        assertTrue(exists("Son güncelleme 14:26 • çevrimdışı"))
    }

    // ---------------- Video gating ----------------

    @Test
    fun tv_showsLockedPanel_whenMoving() {
        val safety = FakeSafetyController(SafetyStates.moving)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.TV)) }
        rule.waitForIdle()
        assertTrue(exists("Video yalnızca park halindeyken"))
        assertTrue(exists("Araç hareket halinde"))
        assertTrue(!exists("Araç park halinde"))
    }

    @Test
    @Config(qualifiers = LARGE)
    fun tv_noSpeedSignal_explainsPhoneOnly_1280x720() {
        val safety = FakeSafetyController(SafetyStates.noSpeed)
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.TV)) }
        rule.waitForIdle()
        assertTrue(exists("Video yalnızca park halindeyken"))
        assertTrue(exists("Araç hızı alınamıyor"))
    }

    @Test
    fun tv_stopped_confirmButtonCallsConfirmParked() {
        val safety = FakeSafetyController(SafetyStates.stopped).apply { confirmResult = false }
        rule.setContent { TestCarApp(fakeDeps(safety = safety), CarNavState(CarSection.MEDIA, MediaTab.TV)) }
        rule.waitForIdle()
        rule.onNodeWithText("Araç park halinde").performClick()
        rule.waitForIdle()
        assertEquals(1, safety.confirmCalls)
        assertTrue(exists("Onaylanamadı: araç durağan görünmüyor"))
    }

    @Test
    fun videoGate_hidesContentImmediately_whenParkedTurnsToMoving() {
        val safety = FakeSafetyController(SafetyStates.parked)
        rule.setContent { InnovaTheme { VideoGate(safety) { Text("TEST_VIDEO_SURFACE") } } }
        rule.waitForIdle()
        assertTrue(exists("TEST_VIDEO_SURFACE"))
        safety.mutable.value = SafetyStates.moving
        rule.waitForIdle()
        assertTrue(!exists("TEST_VIDEO_SURFACE"))
        assertTrue(exists("Video yalnızca park halindeyken"))
    }

    @Test
    fun youtube_searchLockedWhileMoving() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE)) }
        rule.waitForIdle()
        assertTrue(exists("Arama yalnızca park halindeyken"))
    }

    // ---------------- Other screens ----------------

    @Test
    fun weather_withoutTomTomKey_showsKeylessTraffic_notAKeyError() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.WEATHER)) }
        rule.waitForIdle()
        assertTrue(exists("Canlı trafik ve varış süresi Google Maps'te"))
        assertTrue(exists("Ev ve iş konumunu telefonda Ayarlar › Trafik bölümünden kaydedin."))
        assertFalse(exists("anahtar", substring = true))
        assertFalse(exists("API", substring = true))
        // Car screen: no "open the map on the phone" action while driving.
        assertFalse(exists("Haritada trafik"))
        assertFalse(exists("tahmini", substring = true))
        assertFalse(exists("Open-Meteo", substring = true))
    }

    @Test
    fun weather_keylessTraffic_homeAndWorkHandToNavigator() {
        val home = com.innova.drive.core.model.GeoPoint(40.990912, 29.030345)
        val work = com.innova.drive.core.model.GeoPoint(41.076512, 29.012201)
        val favorites = FakeFavorites(
            listOf(
                com.innova.drive.core.model.FavoriteLocation(0, com.innova.drive.core.model.FavoriteKind.HOME, "HOME", home, null),
                com.innova.drive.core.model.FavoriteLocation(1, com.innova.drive.core.model.FavoriteKind.WORK, "WORK", work, "Levent"),
            ),
        )
        val targets = mutableListOf<com.innova.drive.core.model.NavigationTarget>()
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalCarNavigator provides CarNavigator { targets += it; true }) {
                TestCarApp(fakeDeps(favorites = favorites), CarNavState(CarSection.WEATHER))
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Ev").performClick()
        rule.onNodeWithText("İş").performClick()
        assertEquals(listOf(home, work), targets.map { it.location })
        assertEquals(listOf("Ev", "İş"), targets.map { it.name })
        assertFalse(exists("Ev ve iş konumunu telefonda", substring = true))
    }

    @Test
    fun weather_keylessTraffic_phonePreviewOffersTrafficMap() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.WEATHER), displayTarget = com.innova.drive.core.model.DisplayTarget.PHONE) }
        rule.waitForIdle()
        assertTrue(exists("Haritada trafik"))
    }

    @Test
    fun weather_invalidTomTomKey_stillKeylessWithSmallNote() {
        val traffic = com.innova.drive.ui.car.fakes.FakeTrafficRepository(DataResult.Error(AppError.InvalidApiKey(com.innova.drive.core.model.ApiService.TOMTOM_TRAFFIC)))
        rule.setContent { TestCarApp(fakeDeps(traffic = traffic), CarNavState(CarSection.WEATHER)) }
        rule.waitForIdle()
        assertTrue(exists("Canlı trafik ve varış süresi Google Maps'te"))
        assertTrue(exists("TomTom anahtarı geçersiz"))
    }

    @Test
    fun home_longTurkishStrings_renderWithoutCrash_800x480() {
        val playback = FakePlayback(samplePlaying().copy(title = TestData.LONG_TURKISH, subtitle = TestData.LONG_TURKISH))
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), playback) }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithContentDescription("INNOVA Drive").fetchSemanticsNodes().isNotEmpty())
        assertTrue(exists(TestData.LONG_TURKISH))
        assertTrue(exists("43,48 ₺"))
    }

    @Test
    @Config(qualifiers = LARGE)
    fun home_renders_1280x720() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.HOME), FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        assertTrue(exists(TestData.TRACK_TITLE))
        assertTrue(exists("Trafik")) // 6th tile only on wide screens
    }

    @Test
    fun radio_tapPlaysStationViaSession() {
        val radio = FakeRadioRepository()
        val playback = FakePlayback()
        rule.setContent { TestCarApp(fakeDeps(radio = radio), CarNavState(CarSection.MEDIA, MediaTab.RADIO), playback) }
        rule.waitForIdle()
        rule.onNodeWithText("Örnek Radyo 2").performClick()
        rule.waitForIdle()
        assertTrue(playback.commands.contains("radio:r2"))
        // Recents/click reporting is the media service's job, not the UI's (no double counting).
        assertTrue(radio.played.isEmpty())
    }

    @Test
    fun spotify_notInstalled_showsState() {
        val spotify = FakeSpotifyController(SpotifyConnectionState.SPOTIFY_NOT_INSTALLED)
        rule.setContent { TestCarApp(fakeDeps(spotify = spotify), CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY)) }
        rule.waitForIdle()
        assertTrue(exists("Spotify uygulaması yüklü değil"))
    }

    @Test
    fun spotify_disconnected_offersConnectAndOpenApp() {
        rule.setContent { TestCarApp(fakeDeps(), CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY)) }
        rule.waitForIdle()
        assertTrue(exists("Bağlan"))
        assertTrue(exists("Spotify uygulamasını aç"))
    }

    // ---------------- Keyless media ----------------

    @Test
    fun youtube_withoutKey_hidesSearchAndShowsKeylessHint() {
        val yt = FakeYouTubeRepository(hasKey = false)
        rule.setContent { TestCarApp(fakeDeps(youtube = yt), CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE)) }
        rule.waitForIdle()
        assertTrue(exists("Paylaş › INNOVA Drive", substring = true))
        assertTrue(exists("Henüz kanal ya da izlenen video yok"))
        assertFalse(exists("Arama yalnızca park halindeyken"))
    }

    @Test
    fun youtube_withoutKey_showsFollowedChannelsFeed() {
        val video = YouTubeVideo("dQw4w9WgXcQ", "Örnek Kanal Videosu", "Örnek Kanal", "UC0000000000000000000000", null, null, null, null, false)
        val yt = FakeYouTubeRepository(
            hasKey = false,
            subscribed = listOf(YouTubeChannel("UC0000000000000000000000", "Örnek Kanal", null)),
            feedResult = DataResult.Success(listOf(video), TestData.provenance),
        )
        rule.setContent { TestCarApp(fakeDeps(youtube = yt), CarNavState(CarSection.MEDIA, MediaTab.YOUTUBE)) }
        rule.waitForIdle()
        assertTrue(exists("Kanallarım"))
        assertTrue(exists("Örnek Kanal Videosu"))
    }

    @Test
    fun spotify_withoutClientId_asksForNotificationAccess_noKeyNag() {
        val spotify = FakeSpotifyController(SpotifyConnectionState.NOT_CONFIGURED)
        rule.setContent { TestCarApp(fakeDeps(spotify = spotify), CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY)) }
        rule.waitForIdle()
        assertTrue(exists("Telefonda bildirim erişimini açın"))
    }

    @Test
    fun spotify_withoutClientId_showsSessionNowPlayingAndControls() {
        val spotify = FakeSpotifyController(SpotifyConnectionState.NOT_CONFIGURED)
        val external = FakeExternalMedia(
            MediaSessionAccess.GRANTED,
            ExternalPlayback(
                packageName = "com.spotify.music", appName = "Spotify", title = "Örnek Şarkı", artist = "Örnek Sanatçı", album = null,
                durationMs = 200_000, positionMs = 10_000, isPlaying = false, canPlayPause = true, canSkipNext = true,
                canSkipPrevious = true, artworkKey = null,
            ),
        )
        rule.setContent { TestCarApp(fakeDeps(spotify = spotify, external = external), CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY)) }
        rule.waitForIdle()
        assertTrue(exists("Örnek Şarkı"))
        assertTrue(exists("Örnek Sanatçı"))
    }

    @Test
    fun spotify_withoutClientId_idleSession_showsIdleState() {
        val spotify = FakeSpotifyController(SpotifyConnectionState.NOT_CONFIGURED)
        val external = FakeExternalMedia(MediaSessionAccess.GRANTED, null)
        rule.setContent { TestCarApp(fakeDeps(spotify = spotify, external = external), CarNavState(CarSection.MEDIA, MediaTab.SPOTIFY)) }
        rule.waitForIdle()
        assertTrue(exists("Şu an çalan müzik yok"))
    }

    @Test
    fun tv_builtInListDownloadFailed_withoutPlaylists_showsRetry() {
        val tv = FakeTvRepository(playlists = emptyList(), channelList = emptyList(), defaultResult = AppError.NoNetwork)
        rule.setContent { TestCarApp(fakeDeps(tv = tv), CarNavState(CarSection.MEDIA, MediaTab.TV)) }
        rule.waitForIdle()
        assertTrue(exists("Ücretsiz kanal listesi indirilemedi"))
        assertTrue(exists("Tekrar dene"))
    }

    private fun renderAllSections() {
        val nav = CarNavState(CarSection.HOME)
        rule.setContent { TestCarApp(fakeDeps(), nav, FakePlayback(samplePlaying())) }
        rule.waitForIdle()
        CarSection.entries.forEach { section ->
            rule.runOnIdle { nav.open(section) }
            rule.waitForIdle()
        }
        MediaTab.entries.forEach { tab ->
            rule.runOnIdle { nav.openMedia(tab) }
            rule.waitForIdle()
        }
        rule.runOnIdle { nav.openNowPlaying() }
        rule.waitForIdle()
        assertTrue(exists(TestData.TRACK_TITLE))
    }

    @Test
    fun allSections_render_800x480() = renderAllSections()

    @Test
    @Config(qualifiers = LARGE)
    fun allSections_render_1280x720() = renderAllSections()
}
