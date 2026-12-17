package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SecretKey
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.keepActive
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeExternalMediaController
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
import com.innova.drive.ui.phone.onboarding.step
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

    private val external = FakeExternalMediaController()

    private fun vm(environment: FakeEnvironment = env) = OnboardingViewModel(settings, secrets, spotify, safety, environment, steps, external)

    @Test
    fun `onboarding has only the five needed steps`() {
        assertEquals(
            listOf(OnboardingStep.WELCOME, OnboardingStep.PERMISSIONS, OnboardingStep.ANDROID_AUTO, OnboardingStep.MEDIA, OnboardingStep.DONE),
            OnboardingStep.entries.toList(),
        )
    }

    @Test
    fun `resumes at the stored step`() = runTest {
        steps.step = OnboardingStep.MEDIA.ordinal
        val vm = vm()
        keepActive(vm.state)
        assertEquals(OnboardingStep.MEDIA, vm.state.value.step)
    }

    @Test
    fun `next and back move one step and persist it`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        vm.back()
        assertEquals(OnboardingStep.WELCOME, vm.state.value.step)
        vm.next()
        vm.next()
        assertEquals(OnboardingStep.ANDROID_AUTO, vm.state.value.step)
        assertEquals(OnboardingStep.ANDROID_AUTO.ordinal, steps.step)
        vm.back()
        assertEquals(OnboardingStep.PERMISSIONS, vm.state.value.step)
        vm.goTo(OnboardingStep.DONE.ordinal)
        vm.next()
        assertEquals("cannot go past the last step", OnboardingStep.DONE, vm.state.value.step)
    }

    @Test
    fun `finish marks onboarding complete and resets the stored step`() = runTest {
        val vm = vm()
        vm.goTo(OnboardingStep.DONE.ordinal)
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
        val old = vm(FakeEnvironment(sdkInt = 31))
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
    fun `optional spotify client id is validated before saving`() = runTest {
        val vm = vm()
        assertEquals(KeyValidation.SPOTIFY_FORMAT, vm.saveSecret(SecretKey.SPOTIFY_CLIENT_ID, "xyz"))
        assertEquals(KeyValidation.OK, vm.saveSecret(SecretKey.SPOTIFY_CLIENT_ID, TestData.SPOTIFY_ID))
        assertEquals(TestData.SPOTIFY_ID, secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
    }

    @Test
    fun `car connection and media access are live`() = runTest {
        val vm = vm()
        vm.state.test {
            assertFalse(awaitItem().carConnected)
            safety.mutable.value = SafetyStates.connectedStopped
            external.accessFlow.value = MediaSessionAccess.GRANTED
            var s = awaitItem()
            while (!s.carConnected || s.mediaAccess != MediaSessionAccess.GRANTED) s = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        vm.refreshEnvironment()
        assertEquals(1, external.refreshCalls)
    }

    @Test
    fun `summary distinguishes ready, optional and action needed`() {
        val none = buildSummary(EnvironmentSnapshot(), null, carConnected = false).associate { it.item to it.readiness }
        assertEquals(Readiness.ACTION_NEEDED, none[SummaryItem.ANDROID_AUTO])
        assertEquals(Readiness.ACTION_NEEDED, none[SummaryItem.LOCATION])
        assertEquals(Readiness.OPTIONAL, none[SummaryItem.MEDIA_CONTROL])
        assertEquals(Readiness.OPTIONAL, none[SummaryItem.MICROPHONE])
        assertEquals(Readiness.OPTIONAL, none[SummaryItem.CAR_CONNECTION])
        assertEquals("sideloaded builds need Unknown sources", Readiness.OPTIONAL, none[SummaryItem.AA_ALL_SCREENS])
        val all = buildSummary(
            EnvironmentSnapshot(TestData.apps[KnownPackages.ANDROID_AUTO], TestData.apps[KnownPackages.GOOGLE_MAPS], null, true, true, true, true, microphone = true, installer = "com.android.vending"),
            MediaSessionAccess.GRANTED,
            carConnected = true,
        )
        assertTrue(all.all { it.readiness == Readiness.READY })
        assertFalse("Play Store installs never need Unknown sources", all.any { it.item == SummaryItem.AA_ALL_SCREENS })
    }

    @Test
    fun `microphone is read through the attached check and requested in the same dialog`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        assertFalse(vm.state.value.environment.microphone)
        assertTrue(android.Manifest.permission.RECORD_AUDIO in vm.permissionNamesToRequest())
        var mic = false
        vm.attachMicrophoneCheck { mic }
        mic = true
        vm.refreshEnvironment()
        assertTrue(vm.state.value.environment.microphone)
        assertFalse(android.Manifest.permission.RECORD_AUDIO in vm.permissionNamesToRequest())
    }

    @Test
    fun `permission step stays pending until location, notifications and microphone are granted`() = runTest {
        steps.step = OnboardingStep.PERMISSIONS.ordinal
        val vm = vm()
        keepActive(vm.state)
        vm.attachMicrophoneCheck { true }
        assertTrue(vm.state.value.stepPending)
        env.granted = setOf(PhonePermission.FINE_LOCATION, PhonePermission.NOTIFICATIONS)
        vm.refreshEnvironment()
        assertTrue(vm.state.value.permissionsComplete)
        assertFalse(vm.state.value.stepPending)
    }

    @Test
    fun `media step is pending until media control is granted`() = runTest {
        steps.step = OnboardingStep.MEDIA.ordinal
        val vm = vm()
        vm.state.test {
            assertTrue(awaitItem().stepPending)
            external.accessFlow.value = MediaSessionAccess.GRANTED
            var s = awaitItem()
            while (s.stepPending) s = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `summary items point back to the step that fixes them`() {
        assertEquals(OnboardingStep.PERMISSIONS, SummaryItem.MICROPHONE.step())
        assertEquals(OnboardingStep.ANDROID_AUTO, SummaryItem.AA_ALL_SCREENS.step())
        assertEquals(OnboardingStep.MEDIA, SummaryItem.MEDIA_CONTROL.step())
        SummaryItem.entries.forEach { assertTrue(it.step() != OnboardingStep.DONE && it.step() != OnboardingStep.WELCOME) }
    }

    @Test
    fun `stored spotify client id shows only its tail and can be cleared`() = runTest {
        secrets.values.value = mapOf(SecretKey.SPOTIFY_CLIENT_ID to TestData.SPOTIFY_ID)
        val vm = vm()
        keepActive(vm.state)
        assertEquals(TestData.SPOTIFY_ID.takeLast(4), vm.state.value.spotifyTail)
        vm.clearSecret(SecretKey.SPOTIFY_CLIENT_ID)
        assertNull(secrets.values.value[SecretKey.SPOTIFY_CLIENT_ID])
        assertNull(vm.state.value.spotifyTail)
    }
}
