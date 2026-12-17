package com.innova.drive.ui.car.state

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.BuiltInPlaylists
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyContentItem
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.core.model.UiState
import com.innova.drive.core.model.YouTubeChannel
import com.innova.drive.ui.car.fakes.FakeExternalMedia
import com.innova.drive.ui.car.fakes.FakeTvRepository
import com.innova.drive.ui.car.fakes.FakeYouTubeRepository
import com.innova.drive.ui.car.fakes.FakeFuelRepository
import com.innova.drive.ui.car.fakes.FakeLocation
import com.innova.drive.ui.car.fakes.FakeRadioRepository
import com.innova.drive.ui.car.fakes.FakeSettingsRepository
import com.innova.drive.ui.car.fakes.FakeSpotifyController
import com.innova.drive.ui.car.fakes.FakeTrafficRepository
import com.innova.drive.ui.car.fakes.FakeWeatherRepository
import com.innova.drive.ui.car.fakes.SafetyStates
import com.innova.drive.ui.car.fakes.TestData
import com.innova.drive.ui.car.playback.MediaIds
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateHoldersTest {

    @Test
    fun fuel_loadsWithDefaultFuelTypeAndSortFromSettings() = runTest {
        val repo = FakeFuelRepository()
        val settings = FakeSettingsRepository(AppSettings(defaultFuelType = FuelType.LPG, fuelSort = FuelSort.CHEAPEST))
        val state = FuelScreenState(backgroundScope, repo, FakeLocation(), settings.settings)
        state.stations.test {
            assertEquals(UiState.Loading, awaitItem())
            val ready = awaitItem() as UiState.Ready
            assertEquals(TestData.stations.size, ready.data.size)
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(FuelType.LPG, state.fuelType.value)
        assertEquals(FuelType.LPG, repo.queries.last().fuelType)
        assertEquals(FuelSort.CHEAPEST, repo.queries.last().sort)
        assertEquals("s1", state.selectedId.value)
    }

    @Test
    fun fuel_changingTypeReloadsWithNewType() = runTest {
        val repo = FakeFuelRepository()
        val state = FuelScreenState(backgroundScope, repo, FakeLocation(), FakeSettingsRepository().settings)
        state.stations.test {
            skipItems(1)
            assertTrue(awaitItem() is UiState.Ready)
            cancelAndIgnoreRemainingEvents()
        }
        state.selectFuelType(FuelType.DIESEL)
        testScheduler.runCurrent()
        assertEquals(2, repo.queries.size)
        assertEquals(FuelType.DIESEL, repo.queries.last().fuelType)
        assertTrue(state.stations.value is UiState.Ready)
    }

    @Test
    fun fuel_withoutLocation_failsWithLocationUnavailable() = runTest {
        val state = FuelScreenState(backgroundScope, FakeFuelRepository(), FakeLocation(point = null), FakeSettingsRepository().settings)
        state.stations.test {
            skipItems(1)
            assertEquals(UiState.Failed(AppError.LocationUnavailable), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun fuel_errorWithCache_isShownAsStale() = runTest {
        val repo = FakeFuelRepository(DataResult.Error(AppError.NoNetwork, cached = TestData.stations, cachedProvenance = TestData.provenance))
        val state = FuelScreenState(backgroundScope, repo, FakeLocation(), FakeSettingsRepository().settings)
        state.stations.test {
            skipItems(1)
            val ready = awaitItem() as UiState.Ready
            assertEquals(AppError.NoNetwork, ready.staleError)
            assertEquals(TestData.provenance, ready.provenance)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun fuel_errorWithoutCache_failsThenRetrySucceeds() = runTest {
        val repo = FakeFuelRepository(DataResult.Error(AppError.Timeout))
        val state = FuelScreenState(backgroundScope, repo, FakeLocation(), FakeSettingsRepository().settings)
        state.stations.test {
            skipItems(1)
            assertEquals(UiState.Failed(AppError.Timeout), awaitItem())
            repo.result = DataResult.Success(TestData.stations, TestData.provenance)
            state.refresh()
            var next = awaitItem()
            if (next == UiState.Loading) next = awaitItem()
            assertTrue(next is UiState.Ready)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun home_bestFuel_isCheapestStationThatHasAPrice() = runTest {
        val state = HomeScreenState(backgroundScope, FakeFuelRepository(), FakeLocation(), FakeSettingsRepository().settings)
        state.bestFuel.test {
            skipItems(1)
            val best = (awaitItem() as UiState.Ready).data
            assertEquals("s2", best.station?.id)
            assertEquals("43.48", best.price?.pricePerLiter?.toPlainString())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun cheapestWithPrice_ignoresStationsWithoutPrice() {
        val onlyMissing = TestData.stations.filter { it.prices.isEmpty() }
        assertNull(cheapestWithPrice(onlyMissing, FuelType.GASOLINE))
        assertEquals("s1", cheapestWithPrice(TestData.stations, FuelType.LPG)?.first?.id)
    }

    @Test
    fun weather_missingTrafficKey_isTypedFailure_weatherStillLoads() = runTest {
        val state = WeatherScreenState(backgroundScope, FakeWeatherRepository(), FakeTrafficRepository(), FakeLocation())
        state.traffic.test {
            skipItems(1)
            val failed = awaitItem() as UiState.Failed
            assertTrue(failed.error is AppError.MissingApiKey)
            cancelAndIgnoreRemainingEvents()
        }
        testScheduler.runCurrent()
        assertTrue(state.weather.value is UiState.Ready)
    }

    @Test
    fun weather_keylessTraffic_exposesFavoritesAndCenter() = runTest {
        val favorites = com.innova.drive.ui.car.fakes.FakeFavorites()
        val state = WeatherScreenState(backgroundScope, FakeWeatherRepository(), FakeTrafficRepository(), FakeLocation(), favorites)
        testScheduler.runCurrent()
        assertEquals(emptyList<Any>(), state.favorites.value)
        assertEquals(com.innova.drive.ui.car.fakes.TestData.here, state.center.value)
        favorites.save(com.innova.drive.core.model.FavoriteKind.HOME, com.innova.drive.ui.car.fakes.TestData.here)
        testScheduler.runCurrent()
        assertEquals(listOf(com.innova.drive.core.model.FavoriteKind.HOME), state.favorites.value.map { it.kind })
        // No key: the optional TomTom part is a typed MissingApiKey (rendered keyless), weather unaffected.
        assertTrue((state.traffic.value as UiState.Failed).error is AppError.MissingApiKey)
        assertTrue(state.weather.value is UiState.Ready)
    }

    @Test
    fun radio_toggleFavoriteIsForwarded() = runTest {
        val repo = FakeRadioRepository()
        val state = RadioScreenState(backgroundScope, repo)
        state.favoriteIds.test {
            assertEquals(emptySet<String>(), awaitItem())
            state.toggleFavorite(TestData.radioStations[1])
            assertEquals(setOf("r2"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun radio_searchSwitchesSectionAndQueriesRepository() = runTest {
        val repo = FakeRadioRepository()
        val state = RadioScreenState(backgroundScope, repo)
        state.search("  caz  ")
        testScheduler.runCurrent()
        assertEquals(RadioSection.Search("caz"), state.section.value)
        assertEquals(listOf("caz"), repo.searched)
        assertTrue(state.stations.value is UiState.Ready)
    }

    @Test
    fun spotify_loadsRecommendationsOnlyWhenConnected() = runTest {
        val controller = FakeSpotifyController(SpotifyConnectionState.DISCONNECTED)
        controller.rootResult = DataResult.Success(
            listOf(SpotifyContentItem("i1", "spotify:playlist:test", "Test listesi", null, null, playable = true, hasChildren = false)),
            TestData.provenance,
        )
        val state = SpotifyScreenState(backgroundScope, controller)
        state.content.test {
            assertNull(awaitItem())
            controller.connection.value = SpotifyConnectionState.CONNECTED
            var next = awaitItem()
            if (next == UiState.Loading) next = awaitItem()
            assertEquals(1, (next as UiState.Ready).data.size)
            cancelAndIgnoreRemainingEvents()
        }
        state.open(state.content.value!!.let { (it as UiState.Ready).data.first() })
        testScheduler.runCurrent()
        assertEquals(listOf("spotify:playlist:test"), controller.playedUris)
    }

    @Test
    fun spotify_connectErrorIsExposed() = runTest {
        val controller = FakeSpotifyController().apply { connectResult = DataResult.Error(AppError.NoNetwork) }
        val state = SpotifyScreenState(backgroundScope, controller)
        state.connectError.test {
            assertNull(awaitItem())
            state.connect()
            assertEquals(AppError.NoNetwork, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun settings_updatesAreWrittenToRepository() = runTest {
        val repo = FakeSettingsRepository()
        val state = SettingsScreenState(backgroundScope, repo)
        state.setTheme(ThemeMode.LIGHT)
        state.setLowDataMode(true)
        state.setDefaultFuel(FuelType.DIESEL)
        testScheduler.runCurrent()
        assertEquals(ThemeMode.LIGHT, repo.state.value.themeMode)
        assertTrue(repo.state.value.lowDataMode)
        assertEquals(FuelType.DIESEL, repo.state.value.defaultFuelType)
    }

    @Test
    fun videoLockReason_followsSafetyPolicy() {
        assertNull(videoLockReason(SafetyStates.parked, DisplayTarget.CAR_SCREEN))
        assertEquals(VideoLockReason.MOVING, videoLockReason(SafetyStates.moving, DisplayTarget.CAR_SCREEN))
        assertEquals(VideoLockReason.VERIFYING, videoLockReason(SafetyStates.stopped, DisplayTarget.CAR_SCREEN))
        assertEquals(VideoLockReason.NO_SPEED_SIGNAL, videoLockReason(SafetyStates.noSpeed, DisplayTarget.CAR_SCREEN))
        assertEquals(VideoLockReason.NOT_CONNECTED, videoLockReason(SafetyStates.parked.copy(carConnected = false), DisplayTarget.CAR_SCREEN))
        // Phone: only blocked while connected and moving.
        assertNull(videoLockReason(SafetyStates.noSpeed, DisplayTarget.PHONE))
        assertEquals(VideoLockReason.MOVING, videoLockReason(SafetyStates.moving, DisplayTarget.PHONE))
        // Phone video while stopped (car connected) is allowed.
        assertNull(videoLockReason(SafetyStates.stopped, DisplayTarget.PHONE))
    }

    @Test
    fun breakStatus_computesRemainingAndDue() {
        assertEquals(BreakStatus.Disabled, breakStatus(TestData.trip, 0))
        assertEquals(BreakStatus.NoTrip, breakStatus(null, 120))
        assertEquals(BreakStatus.Remaining(78), breakStatus(TestData.trip, 120))
        assertEquals(BreakStatus.Due, breakStatus(TestData.trip.copy(movingDuration = Duration.ofMinutes(130)), 120))
    }

    @Test
    fun toUiState_mapsSuccessErrorAndCache() {
        assertEquals(UiState.Ready(1, TestData.provenance), DataResult.Success(1, TestData.provenance).toUiState())
        assertEquals(UiState.Failed(AppError.NoData), DataResult.Error<Int>(AppError.NoData).toUiState())
        assertEquals(
            UiState.Ready(2, TestData.provenance, AppError.Timeout),
            DataResult.Error(AppError.Timeout, cached = 2, cachedProvenance = TestData.provenance).toUiState(),
        )
    }

    @Test
    fun mediaIds_roundTrip() {
        assertEquals("radio:station:abc", MediaIds.radio("abc"))
        assertEquals("abc", MediaIds.radioStationId("radio:station:abc"))
        assertNull(MediaIds.radioStationId("local:item:x"))
        assertEquals("content://x/1", MediaIds.localUri(MediaIds.local("content://x/1")))
        assertTrue(MediaIds.isRadio("radio:station:1"))
    }

    // ---------------- Keyless media ----------------

    @Test
    fun tv_ensuresBuiltInListAndFindsCommunityPlaylist() = runTest {
        val community = Playlist(7, "Türkiye ücretsiz kanallar", BuiltInPlaylists.TR_FREE_URI, 3, TestData.playlist.updatedAt, null)
        val repo = FakeTvRepository(playlists = listOf(TestData.playlist, community))
        val state = TvScreenState(backgroundScope, repo)
        testScheduler.runCurrent()
        assertEquals(1, repo.ensureCalls)
        assertEquals(7L, state.communityPlaylistId.value)
        assertNull(state.defaultError.value)
        assertFalse(state.defaultLoading.value)
    }

    @Test
    fun tv_builtInListFailure_isExposedAndRetried() = runTest {
        val repo = FakeTvRepository(playlists = emptyList(), defaultResult = AppError.NoNetwork)
        val state = TvScreenState(backgroundScope, repo)
        testScheduler.runCurrent()
        assertEquals(AppError.NoNetwork, state.defaultError.value)
        assertNull(state.communityPlaylistId.value)
        repo.defaultResult = null
        state.ensureDefaultSource()
        testScheduler.runCurrent()
        assertEquals(2, repo.ensureCalls)
        assertNull(state.defaultError.value)
    }

    @Test
    fun youtube_withoutKey_searchIsNoOp_andFeedLoadsForSubscriptions() = runTest {
        val repo = FakeYouTubeRepository(
            hasKey = false,
            subscribed = listOf(YouTubeChannel("UC0000000000000000000000", "Örnek Kanal", null)),
        )
        val state = YouTubeScreenState(backgroundScope, repo)
        testScheduler.runCurrent()
        assertEquals(false, state.hasKey.value)
        assertEquals(1, repo.feedCalls)
        assertTrue(state.feed.value is UiState.Ready)
        state.search("haber")
        testScheduler.runCurrent()
        assertNull(state.results.value)
    }

    @Test
    fun youtube_keyboardAppendsAtomically_noLostTaps() = runTest {
        val state = YouTubeScreenState(backgroundScope, FakeYouTubeRepository(hasKey = true))
        // Two taps before any recomposition: both letters must land.
        state.appendQuery("ş")
        state.appendQuery("e")
        assertEquals("şe", state.query.value)
        state.deleteLast()
        assertEquals("ş", state.query.value)
        state.deleteLast()
        state.deleteLast()
        assertEquals("", state.query.value)
    }

    @Test
    fun youtube_withoutSubscriptions_hasNoFeed() = runTest {
        val repo = FakeYouTubeRepository(hasKey = true)
        val state = YouTubeScreenState(backgroundScope, repo)
        testScheduler.runCurrent()
        assertEquals(true, state.hasKey.value)
        assertEquals(0, repo.feedCalls)
        assertNull(state.feed.value)
    }

    @Test
    fun spotify_externalControls_goToSystemSession() = runTest {
        val external = FakeExternalMedia(MediaSessionAccess.GRANTED)
        val state = SpotifyScreenState(backgroundScope, FakeSpotifyController(SpotifyConnectionState.NOT_CONFIGURED), external)
        testScheduler.runCurrent()
        assertEquals(MediaSessionAccess.GRANTED, state.externalAccess.value)
        assertNull(state.externalPlayback.value)
        state.externalPlayPause()
        state.externalNext()
        state.externalPrevious()
        state.refreshExternalAccess()
        testScheduler.runCurrent()
        assertTrue(external.commands.containsAll(listOf("playPause", "next", "previous", "refresh")))
    }
}
