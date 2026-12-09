package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeStepStore
import com.innova.drive.ui.phone.settings.SettingsLimits
import com.innova.drive.ui.phone.settings.SettingsViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val repo = FakeSettingsRepository(AppSettings(onboardingCompleted = true))
    private val env = FakeEnvironment()
    private val steps = FakeStepStore(4)
    private val vm by lazy { SettingsViewModel(repo, env, steps) }

    @Test
    fun `emits stored settings, never invented defaults before load`() = runTest {
        assertNull(vm.settings.value)
        vm.settings.test {
            assertEquals(repo.state.value, awaitItem() ?: awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `switches write through to the repository`() = runTest {
        vm.setLowData(true)
        vm.setTripRecording(false)
        vm.setVoiceAlerts(false)
        vm.setLongTripMode(true)
        vm.setWinterMode(true)
        vm.setReduceAnimations(true)
        vm.setResumePlayback(false)
        vm.setAdvancedCarScreen(true)
        vm.setTheme(ThemeMode.DARK)
        vm.setFuelType(FuelType.DIESEL)
        vm.setAlertFrequency(AlertFrequency.NORMAL)
        val s = repo.state.value
        assertTrue(s.lowDataMode)
        assertFalse(s.tripRecordingEnabled)
        assertFalse(s.voiceAlertsEnabled)
        assertTrue(s.longTripMode)
        assertTrue(s.winterMode)
        assertTrue(s.reduceAnimations)
        assertFalse(s.resumePlaybackOnConnect)
        assertTrue(s.advancedCarScreenEnabled)
        assertEquals(ThemeMode.DARK, s.themeMode)
        assertEquals(FuelType.DIESEL, s.defaultFuelType)
        assertEquals(AlertFrequency.NORMAL, s.alertFrequency)
        assertFalse("demo mode is never offered", s.demoMode)
    }

    @Test
    fun `numeric steppers round and clamp`() = runTest {
        vm.changeConsumption(0.1)
        assertEquals(6.6, repo.state.value.consumptionLPer100Km, 1e-9)
        repeat(300) { vm.changeConsumption(0.1) }
        assertEquals(SettingsLimits.CONSUMPTION_MAX, repo.state.value.consumptionLPer100Km, 1e-9)
        repeat(100) { vm.changeTank(-1.0) }
        assertEquals(SettingsLimits.TANK_MIN, repo.state.value.tankCapacityLiters, 1e-9)
        vm.changeBreakMinutes(15)
        assertEquals(135, repo.state.value.breakReminderMinutes)
        repeat(20) { vm.changeBreakMinutes(-15) }
        assertEquals(SettingsLimits.BREAK_MIN, repo.state.value.breakReminderMinutes)
    }

    @Test
    fun `brand toggle adds and removes`() = runTest {
        vm.toggleBrand("opet")
        vm.toggleBrand("shell")
        assertEquals(setOf("opet", "shell"), repo.state.value.preferredBrands)
        vm.toggleBrand("opet")
        assertEquals(setOf("shell"), repo.state.value.preferredBrands)
    }

    @Test
    fun `language is stored and applied per app`() = runTest {
        vm.setLanguage("en")
        assertEquals("en", repo.state.value.languageTag)
        assertEquals(listOf("en"), env.appliedLanguages)
    }

    @Test
    fun `restart onboarding resets completion and step`() = runTest {
        vm.restartOnboarding()
        assertFalse(repo.state.value.onboardingCompleted)
        assertEquals(0, steps.step)
    }
}
