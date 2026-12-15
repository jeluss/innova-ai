package com.innova.drive.core.settings

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.DataStore
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MediaSource
import com.innova.drive.core.model.AccentColor
import com.innova.drive.core.model.ThemeMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun TestScope.store(file: File = File(tmp.root, "s.preferences_pb"), job: Job = Job()): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = CoroutineScope(backgroundScope.coroutineContext + job + UnconfinedTestDispatcher(testScheduler)),
            produceFile = { file },
        )

    @Test fun emptyStoreGivesDefaults() = runTest {
        val repo = SettingsRepositoryImpl(store())
        assertEquals(AppSettings(), repo.settings.first())
    }

    @Test fun everyFieldRoundTrips() = runTest {
        val firstJob = Job()
        val repo = SettingsRepositoryImpl(store(job = firstJob))
        val custom = AppSettings(
            languageTag = "en",
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.PURPLE,
            defaultFuelType = FuelType.LPG,
            fuelSort = FuelSort.BALANCED,
            preferredBrands = setOf("opet", "shell"),
            tankCapacityLiters = 47.0,
            consumptionLPer100Km = 7.2,
            lowDataMode = true,
            tripRecordingEnabled = false,
            breakReminderMinutes = 90,
            voiceAlertsEnabled = false,
            alertFrequency = AlertFrequency.NORMAL,
            longTripMode = true,
            winterMode = true,
            reduceAnimations = true,
            lastMediaSource = MediaSource.SPOTIFY,
            resumePlaybackOnConnect = false,
            advancedCarScreenEnabled = true,
            onboardingCompleted = true,
            demoMode = true,
            navAvoids = setOf(com.innova.drive.core.model.RouteAvoid.TOLL_ROADS, com.innova.drive.core.model.RouteAvoid.TUNNELS),
            navRouteType = com.innova.drive.core.model.NavRouteType.EFFICIENT,
            navVoiceGuidance = false,
            navBuildings3d = false,
            navMapTheme = com.innova.drive.core.model.NavMapTheme.LIGHT,
        )
        repo.update { custom }
        assertEquals(custom, repo.settings.first())
        // New instance on the same file (after the first one is closed) sees persisted data.
        firstJob.cancel()
        assertEquals(custom, SettingsRepositoryImpl(store(File(tmp.root, "s.preferences_pb"))).settings.first())
    }

    @Test fun invalidValuesAreRejectedOnWrite() = runTest {
        val repo = SettingsRepositoryImpl(store())
        repo.update { it.copy(tankCapacityLiters = -3.0, consumptionLPer100Km = Double.NaN, breakReminderMinutes = 5, languageTag = " ") }
        val s = repo.settings.first()
        assertEquals(AppSettings().tankCapacityLiters, s.tankCapacityLiters, 0.0)
        assertEquals(AppSettings().consumptionLPer100Km, s.consumptionLPer100Km, 0.0)
        assertEquals(AppSettings().breakReminderMinutes, s.breakReminderMinutes)
        assertEquals("tr", s.languageTag)
    }

    @Test fun garbageStoredValuesFallBackToDefaults() = runTest {
        val ds = store()
        ds.edit {
            it[stringPreferencesKey("theme_mode")] = "PURPLE"
            it[stringPreferencesKey("accent_color")] = "MAGENTA"
            it[stringPreferencesKey("default_fuel_type")] = ""
            it[doublePreferencesKey("consumption_l_per_100km")] = 999.0
        }
        val s = SettingsRepositoryImpl(ds).settings.first()
        assertEquals(ThemeMode.AUTO, s.themeMode)
        assertEquals(AccentColor.BLUE, s.accentColor)
        assertEquals(FuelType.GASOLINE, s.defaultFuelType)
        assertEquals(6.5, s.consumptionLPer100Km, 0.0)
    }

    @Test fun corruptFileIsReplacedWithDefaults() = runTest {
        val file = File(tmp.root, "corrupt.preferences_pb").apply { writeBytes(byteArrayOf(0x7f, 0x01, 0x02, 0x03, 0x55)) }
        val repo = SettingsRepositoryImpl(store(file))
        assertEquals(AppSettings(), repo.settings.first())
        repo.update { it.copy(winterMode = true) }
        assertEquals(true, repo.settings.first().winterMode)
    }

    @Test fun preferredBrandsAreNormalized() = runTest {
        val repo = SettingsRepositoryImpl(store())
        repo.update { it.copy(preferredBrands = setOf(" Opet ", "", "SHELL")) }
        assertEquals(setOf("opet", "shell"), repo.settings.first().preferredBrands)
    }
}
