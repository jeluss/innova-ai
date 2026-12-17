package com.innova.drive.ui.phone.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeStepStore
import com.innova.drive.ui.phone.settings.DrivingSettingsScreen
import com.innova.drive.ui.phone.settings.FuelSettingsScreen
import com.innova.drive.ui.phone.settings.SettingsLinks
import com.innova.drive.ui.phone.settings.SettingsRoute
import com.innova.drive.ui.phone.settings.SettingsViewModel
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Ayarlar redesign (2026-12-17): grouped rows with values, sub-screens, no footers or explanations. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi")
class SettingsRedesignTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val repo = FakeSettingsRepository(AppSettings(onboardingCompleted = true))
    private val vm = SettingsViewModel(repo, FakeEnvironment(), FakeStepStore())

    private fun root(routes: MutableList<String> = mutableListOf()) {
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = { routes += it }, viewModel = vm) } }
    }

    private fun click(tag: String) {
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun exists(text: String) = rule.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun root_rowsOpenTheirScreens() {
        val routes = mutableListOf<String>()
        root(routes)
        listOf(
            "row_navigation", "row_traffic", "row_driving", "row_fuel", "row_earthquakes", "row_sources",
            "row_compat", "row_keys", "row_data_sources", "row_diagnostics",
        ).forEach(::click)
        assertEquals(
            listOf(
                SettingsLinks.NAVIGATION, SettingsLinks.TRAFFIC, SettingsLinks.DRIVING, SettingsLinks.FUEL, SettingsLinks.EARTHQUAKES,
                SettingsLinks.SOURCES, SettingsLinks.COMPAT, SettingsLinks.KEYS, SettingsLinks.DATA_SOURCES, SettingsLinks.DIAGNOSTICS,
            ),
            routes,
        )
    }

    @Test
    fun root_showsCurrentValues_andNoExplanations() {
        root()
        rule.onNodeWithText("En hızlı").assertIsDisplayed()
        rule.onNodeWithText("Benzin").assertIsDisplayed()
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("row_version"))
        rule.onNodeWithText("1.0.0-test").assertIsDisplayed()
        // Former subtitles / footers must be gone.
        for (old in listOf(
            "Kurulum ve sorun giderme", "IPTV listeleri", "Sürüm, izinler", "Geçişleri kapatır", "Sıralamada öne çıkar",
            "Yolculuk yakıt maliyeti için", "Spotify, YouTube, TomTom", "Hava, yol ve mola uyarıları",
            "Görseller indirilmez", "standart Android Auto ekranları", "Rota tercihleri",
        )) {
            assertFalse(old, exists(old))
        }
    }

    @Test
    fun root_themeDialogAppliesAndCloses() {
        root()
        click("row_theme")
        rule.onNodeWithTag("theme_DARK").performClick()
        rule.waitForIdle()
        assertEquals(ThemeMode.DARK, repo.state.value.themeMode)
        assertFalse(exists("Vazgeç"))
    }

    @Test
    fun root_alertFrequencyDisabledWhenVoiceOff() {
        root()
        click("row_alert_freq")
        rule.onNodeWithTag("alert_freq_${AlertFrequency.IMPORTANT_ONLY}").performClick()
        rule.waitForIdle()
        assertEquals(AlertFrequency.IMPORTANT_ONLY, repo.state.value.alertFrequency)
        click("switch_voice")
        assertFalse(repo.state.value.voiceAlertsEnabled)
        rule.onNodeWithTag("row_alert_freq").assertIsNotEnabled()
    }

    @Test
    fun root_languageDialogAppliesLanguage() {
        val env = FakeEnvironment()
        val v = SettingsViewModel(repo, env, FakeStepStore())
        rule.setContent { PhoneTestTheme { SettingsRoute(onNavigate = {}, viewModel = v) } }
        click("row_language")
        rule.onNodeWithTag("lang_en").performClick()
        rule.waitForIdle()
        assertEquals("en", repo.state.value.languageTag)
        assertEquals(listOf("en"), env.appliedLanguages)
    }

    @Test
    fun driving_switchesAndStepperWriteThrough() {
        rule.setContent {
            PhoneTestTheme {
                val s by vm.settings.collectAsStateWithLifecycle()
                DrivingSettingsScreen(s, vm, onBack = {})
            }
        }
        for ((tag, read) in listOf<Pair<String, (AppSettings) -> Boolean>>(
            "switch_trip_recording" to { it.tripRecordingEnabled },
            "switch_auto_parking" to { it.autoSaveParking },
            "switch_speed_limit" to { it.speedLimitEnabled },
            "switch_long_trip" to { it.longTripMode },
            "switch_winter" to { it.winterMode },
        )) {
            val before = read(repo.state.value)
            click(tag)
            assertEquals(tag, !before, read(repo.state.value))
        }
        val before = repo.state.value.breakReminderMinutes
        rule.onNodeWithContentDescription("Mola hatırlatıcısı artır").performClick()
        rule.waitForIdle()
        assertEquals(before + 15, repo.state.value.breakReminderMinutes)
    }

    @Test
    fun fuel_choicesWriteThrough() {
        rule.setContent {
            PhoneTestTheme {
                val s by vm.settings.collectAsStateWithLifecycle()
                FuelSettingsScreen(s, vm, onBack = {})
            }
        }
        click("fuel_type_DIESEL")
        assertEquals(FuelType.DIESEL, repo.state.value.defaultFuelType)
        rule.onNodeWithTag("fuel_type_DIESEL").assertIsSelected()
        click("fuel_sort_CHEAPEST")
        assertEquals(FuelSort.CHEAPEST, repo.state.value.fuelSort)
        click("brand_shell")
        assertTrue("shell" in repo.state.value.preferredBrands)
        click("brand_shell")
        assertFalse("shell" in repo.state.value.preferredBrands)
        rule.onNodeWithTag("phone_list").performScrollToNode(hasTestTag("stepper_tank"))
        rule.onNodeWithText("6,5 L/100 km").assertIsDisplayed()
    }
}
