package com.innova.drive.ui.car.state

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitStatus
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.car.fakes.FakeEarthquakeRepository
import com.innova.drive.ui.car.fakes.FakeLocation
import com.innova.drive.ui.car.fakes.FakePharmacyRepository
import com.innova.drive.ui.car.fakes.FakeSettingsRepository
import com.innova.drive.ui.car.fakes.FakeSpeedLimitRepository
import com.innova.drive.ui.car.fakes.InfoTestData
import com.innova.drive.ui.car.fakes.TestData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoStatesTest {

    private suspend fun <T> PharmacyScreenState.ready(): T where T : Any {
        @Suppress("UNCHECKED_CAST")
        return state.first { it !is UiState.Loading } as T
    }

    // ---------------- Pharmacy ----------------

    @Test
    fun pharmacy_onDutySource_showsVerifiedList() = runTest {
        val repo = FakePharmacyRepository()
        val s = PharmacyScreenState(backgroundScope, repo, FakeLocation())
        val ready = s.ready<UiState.Ready<PharmacyList>>()
        assertTrue(ready.data.onDuty)
        assertEquals(InfoTestData.onDuty.map { it.id }, ready.data.pharmacies.map { it.id })
        assertEquals(InfoTestData.coverage, ready.data.coverage)
        assertEquals(0, repo.osmCalls)
    }

    @Test
    fun pharmacy_unsupportedProvince_fallsBackToOsm_withUnknownDuty() = runTest {
        val repo = FakePharmacyRepository(dutyResult = DataResult.Error(AppError.Unsupported("pharmacy-duty:34")))
        val s = PharmacyScreenState(backgroundScope, repo, FakeLocation())
        val ready = s.ready<UiState.Ready<PharmacyList>>()
        assertFalse(ready.data.onDuty)
        assertTrue(ready.data.noDutySourceHere)
        assertNull(ready.data.dutyError)
        assertEquals(1, repo.osmCalls)
        assertTrue(ready.data.pharmacies.all { it.dutyStatus == com.innova.drive.core.model.PharmacyDutyStatus.UNKNOWN })
    }

    @Test
    fun pharmacy_dutySourceDown_fallsBackToOsm_andExplainsWhy() = runTest {
        val repo = FakePharmacyRepository(dutyResult = DataResult.Error(AppError.Timeout))
        val s = PharmacyScreenState(backgroundScope, repo, FakeLocation())
        val ready = s.ready<UiState.Ready<PharmacyList>>()
        assertFalse(ready.data.onDuty)
        assertEquals(AppError.Timeout, ready.data.dutyError)
    }

    @Test
    fun pharmacy_bothFail_reportsDutyError() = runTest {
        val repo = FakePharmacyRepository(dutyResult = DataResult.Error(AppError.Timeout), osmResult = DataResult.Error(AppError.NoNetwork))
        val s = PharmacyScreenState(backgroundScope, repo, FakeLocation())
        assertEquals(UiState.Failed(AppError.Timeout), s.ready<UiState.Failed>())
    }

    @Test
    fun pharmacy_noLocation_andNoRepository_areTypedFailures() = runTest {
        val noLoc = PharmacyScreenState(backgroundScope, FakePharmacyRepository(), FakeLocation(null))
        assertEquals(UiState.Failed(AppError.LocationUnavailable), noLoc.ready<UiState.Failed>())
        val noRepo = PharmacyScreenState(backgroundScope, null, FakeLocation())
        assertTrue(noRepo.ready<UiState.Failed>().error is AppError.Unsupported)
    }

    // ---------------- Earthquakes ----------------

    @Test
    fun earthquakes_loadWithLocalDistance_andFilterBySettings() = runTest {
        val repo = FakeEarthquakeRepository()
        val settings = FakeSettingsRepository(AppSettings(earthquakeMinMagnitude = 4.5, earthquakeMaxDistanceKm = 100.0))
        val s = EarthquakeScreenState(backgroundScope, repo, FakeLocation(), settings.settings)
        val ready = s.feed.first { it is UiState.Ready } as UiState.Ready
        assertEquals(TestData.here, repo.nearArgs.single())
        val events = ready.data.events
        assertEquals(2, filterQuakes(events, QuakeFilter.ALL, 4.5, 100.0).size)
        assertEquals(listOf("AFAD:1"), filterQuakes(events, QuakeFilter.NEARBY, 4.5, 100.0).map { it.id })
        assertEquals(listOf("AFAD:1"), filterQuakes(events, QuakeFilter.SIGNIFICANT, 4.5, 100.0).map { it.id })
        s.minMagnitude.test {
            assertEquals(4.5, expectMostRecentItem(), 0.0)
        }
    }

    @Test
    fun earthquakes_unknownDistance_isNeverNearby() {
        val e = InfoTestData.quakes.first().copy(distanceKm = null)
        assertTrue(filterQuakes(listOf(e), QuakeFilter.NEARBY, 0.0, 10_000.0).isEmpty())
    }

    @Test
    fun earthquakes_bothAgencyMagnitudes_whenTheyDiffer_andKandilliIlkselIsProvisional() {
        val e = InfoTestData.quakes.first()
        val pair = differingMagnitudes(e)!!
        assertEquals(EarthquakeSource.AFAD, pair.first.source)
        assertEquals(4.9, pair.second.magnitude, 0.0)
        assertTrue(isProvisional(e.reports.first { it.source == EarthquakeSource.KANDILLI }))
        // AFAD is primary here, so the headline is not provisional.
        assertFalse(isProvisional(e))
        // Same magnitude → shown once.
        val same = e.copy(reports = e.reports.map { it.copy(magnitude = 4.7) })
        assertNull(differingMagnitudes(same))
        // Casing / ASCII variants of "İlksel" and revised solutions.
        val k = e.reports.first { it.source == EarthquakeSource.KANDILLI }
        assertTrue(isProvisional(k.copy(solutionStatus = "ILKSEL")))
        assertTrue(isProvisional(k.copy(solutionStatus = "ilksel")))
        assertFalse(isProvisional(k.copy(solutionStatus = "REVIZE01")))
        assertFalse(isProvisional(k.copy(source = EarthquakeSource.AFAD)))
    }

    // ---------------- Speed limit ----------------

    @Test
    fun speedSign_onlyForOkReadings_andMarksLegalDefaults() {
        assertEquals(SpeedSign(50, legalDefault = false), InfoTestData.reading(50).toSpeedSign())
        assertEquals(SpeedSign(90, legalDefault = true), InfoTestData.reading(90, SpeedLimitKind.LEGAL_DEFAULT).toSpeedSign())
        assertEquals(SpeedSign(50, legalDefault = true), InfoTestData.reading(50, SpeedLimitKind.OSM_TAGGED_LEGAL_DEFAULT).toSpeedSign())
        assertNull(InfoTestData.reading(status = SpeedLimitStatus.NO_LIMIT_DATA).toSpeedSign())
        assertNull(InfoTestData.reading(status = SpeedLimitStatus.AMBIGUOUS).toSpeedSign())
        assertNull(InfoTestData.reading(status = SpeedLimitStatus.NO_ROAD_NEARBY).toSpeedSign())
        assertNull(InfoTestData.reading(kmh = 0).toSpeedSign())
    }

    @Test
    fun speedSign_neverCarriesCameras() {
        // The reading has a mapped camera; the UI model has no field that could carry it (KTY md. 101).
        val sign = InfoTestData.reading(50).toSpeedSign()!!
        assertEquals(listOf("kmh", "legalDefault"), SpeedSign::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.sorted())
        assertEquals(50, sign.kmh)
    }

    @Test
    fun speedLimitState_followsSetting_andHidesOnErrors() = runTest {
        val repo = FakeSpeedLimitRepository(DataResult.Success(InfoTestData.reading(70), TestData.provenance))
        val settings = FakeSettingsRepository(AppSettings(speedLimitEnabled = true))
        val state = SpeedLimitState(repo, settings.settings)
        state.signs().test {
            assertNull(awaitItem())
            assertEquals(SpeedSign(70, false), awaitItem())
            repo.readings.value = DataResult.Error(AppError.NoNetwork, cached = InfoTestData.reading(90), cachedProvenance = TestData.provenance)
            assertNull(awaitItem())
            val observersBefore = repo.observers
            settings.state.value = settings.state.value.copy(speedLimitEnabled = false)
            assertNull(awaitItem())
            repo.readings.value = DataResult.Success(InfoTestData.reading(30), TestData.provenance)
            expectNoEvents()
            assertEquals(observersBefore, repo.observers)
            cancelAndIgnoreRemainingEvents()
        }
        val disabled = SpeedLimitState(repo, FakeSettingsRepository(AppSettings(speedLimitEnabled = false)).settings)
        disabled.signs().test {
            assertNull(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ---------------- Rail ----------------

    @Test
    fun rail_dropsLowPrioritySections_butKeepsSettings() {
        assertEquals(CarSection.railOrder, CarSection.railFor(9))
        assertEquals(
            listOf(CarSection.HOME, CarSection.MEDIA, CarSection.FUEL, CarSection.WEATHER, CarSection.PLACES, CarSection.SETTINGS),
            CarSection.railFor(6),
        )
        assertEquals(listOf(CarSection.HOME, CarSection.MEDIA, CarSection.FUEL, CarSection.SETTINGS), CarSection.railFor(4))
        assertEquals(listOf(CarSection.HOME), CarSection.railFor(0))
    }
}
