package com.innova.drive.ui.phone.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationPermission
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Destination
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavSession
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.NavigationSession
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.QuotaStatus
import com.innova.drive.core.model.Route
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.ui.phone.MainDispatcherRule
import com.innova.drive.ui.phone.PhoneRoutes
import com.innova.drive.ui.phone.fakes.FakeFavorites
import com.innova.drive.ui.phone.fakes.FakeFuelRepository
import com.innova.drive.ui.phone.fakes.FakeSecretStore
import com.innova.drive.ui.phone.fakes.FakeSettingsRepository
import com.innova.drive.ui.phone.fakes.FakeTripRepository
import com.innova.drive.ui.phone.fakes.FakeVehicleRepository
import com.innova.drive.ui.phone.fakes.NavTestData
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.navigation.NavPhase
import com.innova.drive.ui.phone.navigation.NavigationViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import androidx.test.ext.junit.runners.AndroidJUnit4

/** "Yol tarifi" from fuel / pharmacy / saved places opens the in-app navigation with that destination planned. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NavigationViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private class Location : LocationProvider {
        override val permission: StateFlow<LocationPermission> = MutableStateFlow(LocationPermission.PRECISE)
        override fun refreshPermission() = Unit
        override suspend fun currentLocation(maxAgeMs: Long, timeoutMs: Long): DataResult<LocationFix> =
            DataResult.Success(LocationFix(NavTestData.origin, 5f, 0f, null, null, 0, 0, "gps"), TestData.provenance)
        override fun locationUpdates(intervalMs: Long, highAccuracy: Boolean): Flow<DataResult<LocationFix>> = flowOf()
    }

    private class Routes : NavigationRepository {
        val requests = mutableListOf<RouteRequest>()
        override suspend fun calculate(request: RouteRequest): DataResult<RoutePlan> { requests += request; return DataResult.Success(NavTestData.plan, TestData.provenance) }
        override suspend fun quota(): List<QuotaStatus> = emptyList()
    }

    private class Session(initial: NavSession? = null) : NavigationSession {
        override val session = MutableStateFlow(initial)
        override val recents: Flow<List<Destination>> = flowOf(emptyList())
        override fun start(destination: Destination, route: Route) { session.value = NavSession(destination, route) }
        override fun stop() { session.value = null }
        override fun setMuted(muted: Boolean) = Unit
    }

    private val places = object : PlacesRepository {
        override suspend fun nearby(center: GeoPoint, category: com.innova.drive.core.model.PlaceCategory, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<com.innova.drive.core.model.Place>> =
            DataResult.Error(AppError.NoData)
    }
    private val search = object : PlaceSearchRepository {
        override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> = DataResult.Success(emptyList(), TestData.provenance)
    }

    private fun vm(routes: Routes, args: Map<String, Any?>, session: Session = Session()) = NavigationViewModel(
        routes, Location(), FakeSecretStore(mapOf(SecretKey.TOMTOM_API_KEY to "k")), FakeFavorites(), places, FakeTripRepository(),
        FakeFuelRepository(), FakeVehicleRepository(), FakeSettingsRepository(), session, search, SavedStateHandle(args),
    )

    @Test fun routeArgsArePlannedOnce() = runTest {
        val routes = Routes()
        val vm = vm(routes, mapOf("lat" to "41.030000", "lon" to "29.040000", "name" to "Örnek Petrol", "addr" to "Örnek Cad."))
        advanceUntilIdle()
        assertEquals(1, routes.requests.size)
        assertEquals(41.03, routes.requests.single().destination.latitude, 1e-6)
        val phase = vm.state.value.phase
        assertTrue(phase.toString(), phase is NavPhase.Preview)
    }

    @Test fun plainNavRouteDoesNotPlan() = runTest {
        val routes = Routes()
        vm(routes, emptyMap())
        advanceUntilIdle()
        assertEquals(0, routes.requests.size)
    }

    @Test fun activeGuidanceIsNotReplaced() = runTest {
        val routes = Routes()
        vm(routes, mapOf("lat" to "41.03", "lon" to "29.04", "name" to "X"), Session(NavSession(Destination("Y", NavTestData.destination), NavTestData.main)))
        advanceUntilIdle()
        assertEquals(0, routes.requests.size)
    }

    @Test fun routeBuilderEncodesNameAndAddress() {
        val r = PhoneRoutes.navTo(Destination("Örnek & Eczane", GeoPoint(41.03, 29.04), "Cad. No:1/2"))
        assertTrue(r.startsWith("home/nav?lat=41.030000&lon=29.040000"))
        assertTrue(!r.contains(" ") && !r.contains("&Eczane"))
        val u = android.net.Uri.parse("innova://x/$r")
        assertEquals("Örnek & Eczane", u.getQueryParameter("name"))
        assertEquals("Cad. No:1/2", u.getQueryParameter("addr"))
    }
}
