package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.SecretKey
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.keepActive
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeSpotifyController
import com.innova.drive.ui.phone.fakes.FakeStepStore
import com.innova.drive.ui.phone.fakes.SafetyStates
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.keys.KeyValidation
import com.innova.drive.ui.phone.onboarding.EnvironmentSnapshot
import com.innova.drive.ui.phone.onboarding.OnboardingStep
import com.innova.drive.ui.phone.onboarding.OnboardingViewModel
import com.innova.drive.ui.phone.onboarding.Readiness
import com.innova.drive.ui.phone.onboarding.SummaryItem
import com.innova.drive.ui.phone.onboarding.buildSummary
import com.innova.drive.ui.phone.platform.KnownPackages
import com.innova.drive.ui.phone.platform.PhonePermission
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OnboardingViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val settings = FakeSettingsRepository()
    private val secrets = FakeSecretStore()
    private val spotify = FakeSpotifyController()
    private val safety = FakeSafetyController()
    private val env = FakeEnvironment(apps = TestData.apps)
    private val steps = FakeStepStore()

    private fun vm() = OnboardingViewModel(settings, secrets, spotify, safety, env, steps)

    @Test
    fun `resumes at the stored step`() = runTest {
        steps.step = OnboardingStep.FUEL.ordinal
        val vm = vm()
        keepActive(vm.state)
        assertEquals(OnboardingStep.FUEL, vm.state.value.step)
    }

    @Test
    fun `next and back move one step and persist it`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        vm.back()
        assertEquals(OnboardingStep.LANGUAGE, vm.state.value.step)
        vm.next()
        vm.next()
        assertEquals(OnboardingStep.AA_ALL_SCREENS, vm.state.value.step)
        assertEquals(OnboardingStep.AA_ALL_SCREENS.ordinal, steps.step)
        vm.next()
        assertEquals(OnboardingStep.PERMISSIONS, vm.state.value.step)
        vm.back()
        vm.back()
        assertEquals(OnboardingStep.ANDROID_AUTO, vm.state.value.step)
        vm.goTo(OnboardingStep.SUMMARY.ordinal)
        vm.next()
        assertEquals("cannot go past the last step", OnboardingStep.SUMMARY, vm.state.value.step)
    }

    @Test
    fun `finish marks onboarding complete and resets the stored step`() = runTest {
        val vm = vm()
        vm.goTo(OnboardingStep.SUMMARY.ordinal)
        vm.finish()
        assertTrue(settings.state.value.onboardingCompleted)
        assertEquals(0, steps.step)
    }

    @Test
    fun `environment snapshot reports installed apps and permissions`() = runTest {
        val s = vm().state.value.environment
        assertNotNull(s.androidAuto)
        assertNotNull(s.googleMaps)
        assertNull(s.spotifyApp)
        assertFalse(s.anyLocation)
        assertTrue(s.notificationsApply)
    }

    @Test
    fun `permissions are requested once, then only re-read`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        assertEquals(
            listOf(PhonePermission.NOTIFICATIONS, PhonePermission.FINE_LOCATION, PhonePermission.COARSE_LOCATION),
            vm.permissionsToRequest(),
        )
        env.granted = setOf(PhonePermission.COARSE_LOCATION)
        vm.onPermissionsResult()
        val s = vm.state.value
        assertTrue(s.permissionsRequested)
        assertTrue(s.environment.coarseLocation)
        assertFalse(s.environment.fineLocation)
    }

    @Test
    fun `older android has no notification permission to ask for`() = runTest {
        val old = OnboardingViewModel(settings, secrets, spotify, safety, FakeEnvironment(sdkInt = 31), steps)
        assertFalse(PhonePermission.NOTIFICATIONS in old.permissionsToRequest())
    }

    @Test
    fun `language change is stored and applied once`() = runTest {
        val vm = vm()
        vm.state.test {
            awaitItem()
            vm.setLanguage("en")
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals("en", settings.state.value.languageTag)
        assertEquals(listOf("en"), env.appliedLanguages)
    }

    @Test
    fun `fuel preferences and secrets`() = runTest {
        val vm = vm()
        vm.setFuelType(FuelType.LPG)
        vm.toggleBrand("po")
        vm.changeConsumption(-0.5)
        vm.changeTank(5.0)
        assertEquals(AppSettings().copy(defaultFuelType = FuelType.LPG, preferredBrands = setOf("po"), consumptionLPer100Km = 6.0, tankCapacityLiters = 55.0), settings.state.value)
        assertEquals(KeyValidation.SPOTIFY_FORMAT, vm.saveSecret(SecretKey.SPOTIFY_CLIENT_ID, "xyz"))
        assertEquals(KeyValidation.OK, vm.saveSecret(SecretKey.SPOTIFY_CLIENT_ID, TestData.SPOTIFY_ID))
        assertEquals(TestData.SPOTIFY_ID, secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
    }

    @Test
    fun `car connection is live`() = runTest {
        val vm = vm()
        vm.state.test {
            assertFalse(awaitItem().carConnected)
            safety.mutable.value = SafetyStates.connectedStopped
            var s = awaitItem()
            while (!s.carConnected) s = awaitItem()
            assertTrue(s.carConnected)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `location check reports a fix or its absence`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        vm.checkLocation()
        assertEquals(com.innova.drive.ui.phone.onboarding.LocationCheck.Found(TestData.here), vm.state.value.locationCheck)
        env.location = null
        vm.checkLocation()
        assertEquals(com.innova.drive.ui.phone.onboarding.LocationCheck.Unavailable, vm.state.value.locationCheck)
    }

    @Test
    fun `summary distinguishes ready, optional and action needed`() {
        val none = buildSummary(EnvironmentSnapshot(), emptySet(), carConnected = false).associate { it.item to it.readiness }
        assertEquals(Readiness.ACTION_NEEDED, none[SummaryItem.ANDROID_AUTO])
        assertEquals(Readiness.ACTION_NEEDED, none[SummaryItem.LOCATION])
        assertEquals(Readiness.OPTIONAL, none[SummaryItem.SPOTIFY])
        assertEquals(Readiness.OPTIONAL, none[SummaryItem.TRAFFIC])
        assertEquals(Readiness.OPTIONAL, none[SummaryItem.CAR_CONNECTION])
        assertEquals("sideloaded builds need Unknown sources", Readiness.OPTIONAL, none[SummaryItem.AA_ALL_SCREENS])
        val all = buildSummary(
            EnvironmentSnapshot(TestData.apps[KnownPackages.ANDROID_AUTO], TestData.apps[KnownPackages.GOOGLE_MAPS], null, true, true, true, true, installer = "com.android.vending"),
            setOf(SecretKey.SPOTIFY_CLIENT_ID, SecretKey.TOMTOM_API_KEY),
            carConnected = true,
        )
        assertTrue(all.all { it.readiness == Readiness.READY })
    }
}
