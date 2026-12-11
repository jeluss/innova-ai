package com.innova.drive.ui.phone.viewmodel

import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FlowSegment
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.UiState
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.fakes.FakeEnvironment
import com.innova.drive.ui.phone.fakes.FakeFavorites
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeTrafficRepository
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.keepActive
import com.innova.drive.ui.phone.platform.PhonePermission
import com.innova.drive.ui.phone.traffic.TrafficMessage
import com.innova.drive.ui.phone.traffic.TrafficViewModel
import com.innova.drive.ui.phone.traffic.detailFor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TrafficViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val favorites = FakeFavorites()
    private val env = FakeEnvironment(granted = setOf(PhonePermission.FINE_LOCATION))
    private val traffic = FakeTrafficRepository()
    private val secrets = FakeSecretStore()

    private fun vm() = TrafficViewModel(favorites, env, traffic, secrets)

    @Test
    fun `no key - keyless state, no TomTom request, nothing about keys`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        vm.refresh()
        val s = vm.state.value
        assertTrue(s.loaded)
        assertNull("no TomTom detail without a key", s.detail)
        assertEquals(TestData.here, s.center)
        assertTrue("repository not even called", traffic.centers.isEmpty())
        assertFalse(s.hasPlaces)
    }

    @Test
    fun `with key - optional TomTom detail is shown`() = runTest {
        secrets.values.value = mapOf(SecretKey.TOMTOM_API_KEY to "user-key-123456")
        traffic.result = DataResult.Success(TrafficSummary(TestData.here, FlowSegment(null, 41, 70, CongestionLevel.MODERATE, 0.9), emptyList()), TestData.provenance)
        val vm = vm()
        keepActive(vm.state)
        vm.refresh()
        val d = vm.state.value.detail as UiState.Ready
        assertEquals(41, d.data.flow!!.currentSpeedKmh)
        assertEquals(listOf(TestData.here), traffic.centers)
    }

    @Test
    fun `missing key error is hidden, other errors are shown`() {
        assertNull(detailFor(UiState.Failed(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))))
        assertEquals(UiState.Failed(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC)), detailFor(UiState.Failed(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC))))
        assertEquals(UiState.Failed(AppError.NoNetwork), detailFor(UiState.Failed(AppError.NoNetwork)))
    }

    @Test
    fun `no location permission - no position, still keyless`() = runTest {
        env.granted = emptySet()
        val vm = vm()
        keepActive(vm.state)
        vm.refresh()
        assertNull(vm.state.value.center)
        assertNull(vm.state.value.detail)
        assertEquals(0, env.locationCalls)
    }

    @Test
    fun `save current location as home and work`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        vm.saveCurrentLocation(FavoriteKind.HOME)
        assertEquals(TrafficMessage.SAVED_HOME, vm.state.value.message)
        assertEquals(TestData.here, vm.state.value.home!!.location)
        vm.messageShown()
        env.location = GeoPoint(41.07, 29.01)
        vm.saveCurrentLocation(FavoriteKind.WORK)
        assertEquals(TrafficMessage.SAVED_WORK, vm.state.value.message)
        assertEquals(GeoPoint(41.07, 29.01), vm.state.value.work!!.location)
        assertTrue(vm.state.value.hasPlaces)
    }

    @Test
    fun `save current location without a fix saves nothing`() = runTest {
        env.location = null
        val vm = vm()
        keepActive(vm.state)
        vm.saveCurrentLocation(FavoriteKind.HOME)
        assertEquals(TrafficMessage.NO_LOCATION, vm.state.value.message)
        assertNull(vm.state.value.home)
        assertNull(vm.state.value.busy)
    }

    @Test
    fun `coordinates are validated before saving`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        assertFalse(vm.saveCoordinates(FavoriteKind.WORK, "Levent", null))
        assertFalse(vm.saveCoordinates(FavoriteKind.WORK, "95.0, 29.0", null))
        assertNull(vm.state.value.work)
        assertTrue(vm.saveCoordinates(FavoriteKind.WORK, "41.0765, 29.0122", "Ofis"))
        assertEquals(GeoPoint(41.0765, 29.0122), vm.state.value.work!!.location)
        assertEquals("Ofis", vm.state.value.work!!.address)
        vm.remove(FavoriteKind.WORK)
        assertNull(vm.state.value.work)
        assertEquals(TrafficMessage.REMOVED, vm.state.value.message)
    }

    @Test
    fun `locate - sets the map centre without any traffic request`() = runTest {
        val vm = vm()
        keepActive(vm.state)
        assertFalse(vm.state.value.located)
        vm.locate()
        assertTrue(vm.state.value.located)
        assertEquals(TestData.here, vm.state.value.center)
        assertTrue(traffic.centers.isEmpty())
    }

    @Test
    fun `locate - no permission marks located without a centre`() = runTest {
        env.granted = emptySet()
        val vm = vm()
        keepActive(vm.state)
        vm.locate()
        assertTrue(vm.state.value.located)
        assertNull(vm.state.value.center)
    }
}
