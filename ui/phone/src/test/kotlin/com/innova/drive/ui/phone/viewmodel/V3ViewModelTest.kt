package com.innova.drive.ui.phone.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.compat.CarCompatibilityViewModel
import com.innova.drive.ui.phone.compat.CheckStatus
import com.innova.drive.ui.phone.compat.CompatItem
import com.innova.drive.ui.phone.compat.CompatUiState
import com.innova.drive.ui.phone.compat.buildCompatChecks
import com.innova.drive.ui.phone.earthquake.EarthquakeLimits
import com.innova.drive.ui.phone.earthquake.EarthquakeViewModel
import com.innova.drive.ui.phone.fakes.FakeEarthquakeRepository
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeExternalMediaController
import com.innova.drive.ui.phone.fakes.FakePharmacyRepository
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.SafetyStates
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.fakes.V3TestData
import com.innova.drive.ui.phone.fakes.unsupportedProvince
import com.innova.drive.ui.phone.keepActive
import com.innova.drive.ui.phone.pharmacy.FallbackReason
import com.innova.drive.ui.phone.pharmacy.PharmacyMode
import com.innova.drive.ui.phone.pharmacy.PharmacyViewModel
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.platform.PhonePermission
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class V3ViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val located = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION))

    // ---------------- pharmacy ----------------

    @Test
    fun `pharmacy auto mode shows the on-duty roster of the current province`() = runTest {
        val repo = FakePharmacyRepository()
        val vm = PharmacyViewModel(repo, located, SavedStateHandle())
        vm.loadIfNeeded()
        val list = (vm.state.value.content as UiState.Ready).data
        assertEquals(V3TestData.onDuty, list.onDuty)
        assertEquals(null, list.fallback)
        assertEquals(listOf("near"), repo.calls)
    }

    @Test
    fun `uncovered province falls back to OSM pharmacies with unknown duty`() = runTest {
        val repo = FakePharmacyRepository(nearResult = DataResult.Error(unsupportedProvince))
        val vm = PharmacyViewModel(repo, located, SavedStateHandle())
        vm.loadIfNeeded()
        val list = (vm.state.value.content as UiState.Ready).data
        assertEquals(null, list.onDuty)
        assertEquals(FallbackReason.PROVINCE_NOT_COVERED, list.fallback)
        assertEquals(listOf(V3TestData.osmPharmacy), list.pharmacies)
        assertEquals(listOf("near", "osm"), repo.calls)
    }

    @Test
    fun `network errors are shown, not hidden behind the OSM fallback`() = runTest {
        val repo = FakePharmacyRepository(nearResult = DataResult.Error(AppError.NoNetwork))
        val vm = PharmacyViewModel(repo, located, SavedStateHandle())
        vm.loadIfNeeded()
        assertEquals(UiState.Failed(AppError.NoNetwork), vm.state.value.content)
        assertEquals(listOf("near"), repo.calls)
    }

    @Test
    fun `without location permission auto mode asks for it but a province list still works`() = runTest {
        val repo = FakePharmacyRepository()
        val env = FakeEnvironment()
        val vm = PharmacyViewModel(repo, env, SavedStateHandle())
        vm.loadIfNeeded()
        val failed = vm.state.value.content as UiState.Failed
        assertTrue(failed.error is AppError.PermissionDenied)
        assertFalse(vm.state.value.hasLocationPermission)
        assertEquals(0, env.locationCalls)

        vm.select(PharmacyMode.Province(35))
        assertTrue(vm.state.value.content is UiState.Ready)
        assertEquals(listOf("province:35"), repo.calls)
    }

    @Test
    fun `chosen mode survives process death`() = runTest {
        val saved = SavedStateHandle()
        PharmacyViewModel(FakePharmacyRepository(), located, saved).select(PharmacyMode.Province(6))
        val restored = PharmacyViewModel(FakePharmacyRepository(), located, saved)
        assertEquals(PharmacyMode.Province(6), restored.state.value.mode)
        assertEquals(PharmacyMode.Osm, PharmacyMode.fromKey(PharmacyMode.Osm.key()))
        assertEquals(PharmacyMode.Auto, PharmacyMode.fromKey("pXX"))
        assertEquals(PharmacyMode.Auto, PharmacyMode.fromKey(null))
    }

    // ---------------- earthquakes ----------------

    private fun quakeVm(
        repo: FakeEarthquakeRepository = FakeEarthquakeRepository(),
        settings: FakeSettingsRepository = FakeSettingsRepository(),
        env: FakeEnvironment = located,
        saved: SavedStateHandle = SavedStateHandle(),
    ) = EarthquakeViewModel(repo, settings, env, saved)

    @Test
    fun `earthquake list loads and the magnitude filter is local and restorable`() = runTest {
        val saved = SavedStateHandle()
        val vm = quakeVm(saved = saved)
        keepActive(vm.state)
        vm.loadIfNeeded()
        assertEquals(2, vm.state.value.visibleEvents.size)
        vm.setFilter(4.0)
        assertEquals(listOf(V3TestData.quakeBig), vm.state.value.visibleEvents)
        assertEquals(4.0, quakeVm(saved = saved).state.value.minMagnitudeFilter, 0.0)
    }

    @Test
    fun `location is used only when permitted`() = runTest {
        val repo = FakeEarthquakeRepository()
        quakeVm(repo, env = FakeEnvironment()).loadIfNeeded()
        quakeVm(repo, env = located).loadIfNeeded()
        assertEquals(listOf(null, TestData.here), repo.nearPoints)
    }

    @Test
    fun `alert threshold steppers are clamped`() = runTest {
        val settings = FakeSettingsRepository(AppSettings(earthquakeMinMagnitude = 6.5, earthquakeMaxDistanceKm = 100.0))
        val vm = quakeVm(settings = settings)
        keepActive(vm.state)
        vm.changeMinMagnitude(EarthquakeLimits.MAG_STEP)
        vm.changeMinMagnitude(EarthquakeLimits.MAG_STEP)
        assertEquals(EarthquakeLimits.MAG_MAX, settings.state.value.earthquakeMinMagnitude, 0.0)
        vm.changeMaxDistance(-EarthquakeLimits.DIST_STEP)
        vm.changeMaxDistance(-EarthquakeLimits.DIST_STEP)
        assertEquals(EarthquakeLimits.DIST_MIN, settings.state.value.earthquakeMaxDistanceKm, 0.0)
        assertEquals(4.5, EarthquakeLimits.magnitude(4.4), 0.0)
        assertEquals(1000.0, EarthquakeLimits.distance(5000.0), 0.0)
    }

    @Test
    fun `alerts on with notifications off are reported as blocked`() = runTest {
        val env = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION), notificationsOn = false)
        val settings = FakeSettingsRepository(AppSettings(earthquakeAlertsEnabled = true))
        val vm = quakeVm(settings = settings, env = env)
        keepActive(vm.state)
        assertTrue(vm.state.value.notificationsBlocked)
        vm.setAlertsEnabled(false)
        assertFalse(settings.state.value.earthquakeAlertsEnabled)
        assertFalse(vm.state.value.notificationsBlocked)
        vm.setAlertsEnabled(true)
        env.notificationsOn = true
        vm.onNotificationPermissionResult()
        assertFalse(vm.state.value.notificationsBlocked)
        assertTrue(vm.state.value.notificationPermissionRequested)
    }

    @Test
    fun `earthquake errors are surfaced`() = runTest {
        val vm = quakeVm(FakeEarthquakeRepository(DataResult.Error(AppError.Timeout)))
        keepActive(vm.state)
        vm.loadIfNeeded()
        assertEquals(UiState.Failed(AppError.Timeout), vm.state.value.feed)
        assertTrue(vm.state.value.visibleEvents.isEmpty())
    }

    // ---------------- car compatibility ----------------

    @Test
    fun `compat checks report what is missing and nothing is guessed`() {
        val bare = buildCompatChecks(CompatUiState()).associateBy { it.item }
        assertEquals(CheckStatus.WARNING, bare.getValue(CompatItem.ANDROID_AUTO).status)
        assertEquals(CheckStatus.WARNING, bare.getValue(CompatItem.GOOGLE_MAPS).status)
        assertEquals(CheckStatus.INFO, bare.getValue(CompatItem.INSTALL_SOURCE).status)
        assertEquals(CheckStatus.INFO, bare.getValue(CompatItem.LOCATION_SERVICE).status)
        assertEquals("unknown media access is not called granted", CheckStatus.INFO, bare.getValue(CompatItem.MEDIA_ACCESS).status)
        assertEquals("car speed cannot be judged while disconnected", CheckStatus.INFO, bare.getValue(CompatItem.CAR_SPEED).status)

        val moving = buildCompatChecks(CompatUiState(safety = SafetyStates.moving.copy(carSpeedAvailable = false))).associateBy { it.item }
        assertEquals(CheckStatus.WARNING, moving.getValue(CompatItem.CAR_SPEED).status)
        assertEquals(CheckStatus.OK, moving.getValue(CompatItem.CAR_CONNECTION).status)
    }

    @Test
    fun `compat view model reads the device and refreshes access`() = runTest {
        val env = FakeEnvironment(
            apps = TestData.apps,
            granted = setOf(PhonePermission.FINE_LOCATION, PhonePermission.NOTIFICATIONS),
            installer = "com.android.vending",
        )
        val external = FakeExternalMediaController(MediaSessionAccess.GRANTED)
        val vm = CarCompatibilityViewModel(env, FakeSafetyController(SafetyStates.connectedStopped), external, FakeSettingsRepository())
        keepActive(vm.state)
        val s = vm.state.value
        assertTrue(s.fromPlayStore)
        assertEquals(TestData.apps[KnownPackages.ANDROID_AUTO], s.androidAuto)
        assertEquals(MediaSessionAccess.GRANTED, s.mediaAccess)
        assertEquals(0, s.warnings)
        assertTrue(vm.androidAutoInstalled)

        env.granted = emptySet()
        vm.refresh()
        assertEquals(1, external.refreshCalls)
        assertEquals(CheckStatus.WARNING, vm.state.value.checks.first { it.item == CompatItem.LOCATION_PERMISSION }.status)
    }

    @Test
    fun externalNowPlaying_followsSession_andRoutesControls() = runTest {
        val playback = com.innova.drive.core.model.ExternalPlayback(
            packageName = "com.spotify.music", appName = "Spotify", title = "Şarkı", artist = "Sanatçı", album = null,
            durationMs = null, positionMs = null, isPlaying = true, canPlayPause = true, canSkipNext = true,
            canSkipPrevious = true, artworkKey = null,
        )
        val external = FakeExternalMediaController(MediaSessionAccess.GRANTED, playback)
        val vm = com.innova.drive.ui.phone.home.ExternalNowPlayingViewModel(external)
        keepActive(vm.state)
        assertEquals(MediaSessionAccess.GRANTED, vm.state.value.access)
        assertEquals(playback, vm.state.value.playback)
        vm.playPause()
        vm.next()
        vm.previous()
        vm.refreshAccess()
        assertEquals(listOf("playPause", "next", "previous"), external.commands)
        assertEquals(1, external.refreshCalls)
        external.playbackFlow.value = null
        assertEquals(null, vm.state.value.playback)
        assertEquals("com.innova.drive/test.Listener", vm.listenerComponent)
    }
}
