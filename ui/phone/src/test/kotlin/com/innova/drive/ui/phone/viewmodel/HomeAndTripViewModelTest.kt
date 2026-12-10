package com.innova.drive.ui.phone.viewmodel

import app.cash.turbine.test
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.keepActive
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeFuelRepository
import com.innova.drive.ui.phone.fakes.FakeSafetyController
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeTripRepository
import com.innova.drive.ui.phone.fakes.FakeWeatherRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.home.HomeViewModel
import com.innova.drive.ui.phone.home.summarizeFuel
import com.innova.drive.ui.phone.platform.PhonePermission
import com.innova.drive.ui.phone.trip.TripViewModel
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeAndTripViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val settings = FakeSettingsRepository(AppSettings(preferredBrands = setOf("opet")))
    private val fuel = FakeFuelRepository()
    private val weather = FakeWeatherRepository()

    @Test
    fun `without location permission nothing is fetched`() = runTest {
        val env = FakeEnvironment()
        val vm = HomeViewModel(settings, FakeSafetyController(), fuel, weather, env, FakeTripRepository(parked = null))
        keepActive(vm.state)
        vm.refresh()
        val s = vm.state.value
        assertTrue(s.fuel is UiState.Failed && (s.fuel as UiState.Failed).error is AppError.PermissionDenied)
        assertTrue(s.weather is UiState.Failed)
        assertEquals(0, env.locationCalls)
        assertTrue(fuel.queries.isEmpty())
    }

    @Test
    fun `loads cheapest fuel of the default type and weather`() = runTest {
        val env = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION))
        val vm = HomeViewModel(settings, FakeSafetyController(), fuel, weather, env, FakeTripRepository(parked = null))
        vm.state.test {
            awaitItem()
            vm.loadIfNeeded()
            var s = awaitItem()
            while (s.fuel !is UiState.Ready || s.weather !is UiState.Ready) s = awaitItem()
            val summary = (s.fuel as UiState.Ready).data
            assertEquals("s2", summary.cheapest?.id)
            assertEquals(BigDecimal("43.48"), summary.cheapestPrice?.pricePerLiter)
            assertEquals("s3", summary.nearest?.id)
            cancelAndIgnoreRemainingEvents()
        }
        val q = fuel.queries.single()
        assertEquals(FuelSort.CHEAPEST, q.sort)
        assertEquals(setOf("opet"), q.preferredBrands)
        assertEquals(TestData.here, q.center)
    }

    @Test
    fun `cached data after an error is shown as stale`() = runTest {
        fuel.result = DataResult.Error(AppError.NoNetwork, cached = TestData.stations, cachedProvenance = TestData.provenance)
        val env = FakeEnvironment(granted = setOf(PhonePermission.COARSE_LOCATION))
        val vm = HomeViewModel(settings, FakeSafetyController(), fuel, weather, env, FakeTripRepository(parked = null))
        keepActive(vm.state)
        vm.refresh()
        val f = vm.state.value.fuel
        assertTrue(f is UiState.Ready && f.staleError == AppError.NoNetwork)
    }

    @Test
    fun `location unavailable is reported as such`() = runTest {
        val env = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION), location = null)
        val vm = HomeViewModel(settings, FakeSafetyController(), fuel, weather, env, FakeTripRepository(parked = null))
        keepActive(vm.state)
        vm.refresh()
        assertEquals(UiState.Failed(AppError.LocationUnavailable), vm.state.value.weather)
    }

    @Test
    fun `parked location follows the trip repository and disappears when cleared`() = runTest {
        val trips = FakeTripRepository()
        val vm = HomeViewModel(settings, FakeSafetyController(), fuel, weather, FakeEnvironment(), trips)
        keepActive(vm.state)
        assertEquals(TestData.parked, vm.state.value.parked)
        trips.parkedFlow.value = null
        assertEquals(null, vm.state.value.parked)
    }

    @Test
    fun `walking navigation uri uses walk mode and dot decimals`() {
        assertEquals(
            "google.navigation:q=41.010000,29.020000&mode=w",
            com.innova.drive.ui.phone.common.PhoneIntents.walkingNavigationUri(41.01, 29.02),
        )
    }

    @Test
    fun `fuel summary handles stations without prices`() {
        val s = summarizeFuel(TestData.stations, FuelType.LPG)
        assertEquals(null, s.cheapest)
        assertEquals("s3", s.nearest?.id)
        assertEquals(3, s.stationCount)
    }

    @Test
    fun `trip history newest first and deletable`() = runTest {
        val trips = FakeTripRepository()
        val vm = TripViewModel(trips, settings)
        vm.state.test {
            var s = awaitItem()
            while (s.history == null) s = awaitItem()
            assertEquals(listOf(2L, 1L), s.history!!.map { it.id })
            assertEquals(TestData.parked, s.parked)
            vm.deleteHistory()
            while (s.history?.isNotEmpty() != false) s = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, trips.deleteCalls)
    }
}
