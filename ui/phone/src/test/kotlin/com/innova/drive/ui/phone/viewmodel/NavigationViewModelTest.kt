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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import com.innova.drive.core.model.UiState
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

    private fun vm(routes: Routes, args: Map<String, Any?>, session: Session = Session(), searchRepo: PlaceSearchRepository = search) = NavigationViewModel(
        routes, Location(), FakeSecretStore(mapOf(SecretKey.TOMTOM_API_KEY to "k")), FakeFavorites(), places, FakeTripRepository(),
        FakeFuelRepository(), FakeVehicleRepository(), FakeSettingsRepository(), session, searchRepo, SavedStateHandle(args),
    )

    /** Answers each query when the test says so; records what was sent. */
    private class GatedSearch : PlaceSearchRepository {
        val gates = LinkedHashMap<String, kotlinx.coroutines.CompletableDeferred<DataResult<List<SearchResult>>>>()
        val queries = mutableListOf<String>()
        override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> {
            queries += query
            return gates.getOrPut(query) { kotlinx.coroutines.CompletableDeferred() }.await()
        }
        fun answer(query: String, vararg names: String) = gates.getOrPut(query) { kotlinx.coroutines.CompletableDeferred() }.complete(
            DataResult.Success(names.map { SearchResult(it, it, null, NavTestData.destination, 10.0, true) }, TestData.provenance),
        )
    }

    // ---------------- address search (debounce, ordering, stale results)

    @Test fun typingIsDebouncedAndOnlyTheLastTextIsSent() = runTest {
        val s = GatedSearch()
        val vm = vm(Routes(), emptyMap(), searchRepo = s)
        vm.setQuery("kad")
        advanceTimeBy(300)
        vm.setQuery("kadı")
        advanceTimeBy(300)
        vm.setQuery("kadık")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        assertEquals(listOf("kadık"), s.queries)
    }

    @Test fun oldResultsNeverShowUnderANewText() = runTest {
        val s = GatedSearch()
        val vm = vm(Routes(), emptyMap(), searchRepo = s)
        vm.setQuery("migros")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        s.answer("migros", "Migros")
        advanceUntilIdle()
        assertEquals(1, (vm.state.value.results as UiState.Ready).data.size)
        vm.setQuery("migros k")
        // Immediately loading — the "migros" list is gone before the debounce ends.
        assertEquals(UiState.Loading, vm.state.value.results)
    }

    @Test fun lateAnswerForAnOlderTextIsDropped() = runTest {
        val s = GatedSearch()
        val vm = vm(Routes(), emptyMap(), searchRepo = s)
        vm.setQuery("taksim")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        vm.setQuery("taksim meydanı")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        s.answer("taksim", "Eski")
        s.answer("taksim meydanı", "Yeni")
        advanceUntilIdle()
        assertEquals(listOf("Yeni"), (vm.state.value.results as UiState.Ready).data.map { it.name })
    }

    @Test fun sameTextAgainKeepsResultsAndSendsNothing() = runTest {
        val s = GatedSearch()
        val vm = vm(Routes(), emptyMap(), searchRepo = s)
        vm.setQuery("bim")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        s.answer("bim", "BİM", "BİM")
        advanceUntilIdle()
        vm.setQuery("bim ")
        advanceUntilIdle()
        assertEquals(listOf("bim"), s.queries)
        // Duplicate ids from the service are listed once.
        assertEquals(1, (vm.state.value.results as UiState.Ready).data.size)
    }

    @Test fun shortOrClearedTextResetsTheList() = runTest {
        val s = GatedSearch()
        val vm = vm(Routes(), emptyMap(), searchRepo = s)
        vm.setQuery("ist")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        s.answer("ist", "İstanbul")
        advanceUntilIdle()
        vm.setQuery("is")
        assertEquals(null, vm.state.value.results)
        vm.setQuery("")
        advanceUntilIdle()
        assertEquals(listOf("ist"), s.queries)
        assertEquals(null, vm.state.value.results)
    }

    @Test fun turkishTextIsSentAsTyped() = runTest {
        val s = GatedSearch()
        val vm = vm(Routes(), emptyMap(), searchRepo = s)
        vm.setQuery("  İstiklal   Caddesi ")
        advanceTimeBy(NavigationViewModel.SEARCH_DEBOUNCE_MS + 10)
        assertEquals(listOf("İstiklal Caddesi"), s.queries)
    }

    @Test fun searchErrorsMapToTheirOwnLine() {
        assertEquals(com.innova.drive.ui.phone.R.string.phone_nav_err_quota, com.innova.drive.ui.phone.navigation.searchErrorRes(AppError.RateLimited(null)))
        assertEquals(com.innova.drive.ui.phone.R.string.phone_nav_err_key, com.innova.drive.ui.phone.navigation.searchErrorRes(AppError.MissingApiKey(com.innova.drive.core.model.ApiService.TOMTOM_TRAFFIC)))
        assertEquals(com.innova.drive.ui.phone.R.string.phone_nav_err_search, com.innova.drive.ui.phone.navigation.searchErrorRes(AppError.NoData))
    }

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

    @Test fun offlineSessionShowsConnectionStatus() = runTest {
        val session = Session(NavSession(Destination("Y", NavTestData.destination), NavTestData.main, offline = true, reroutePending = true))
        val v = vm(Routes(), emptyMap(), session)
        advanceUntilIdle()
        val active = v.state.value.phase as com.innova.drive.ui.phone.navigation.NavPhase.Active
        assertEquals(com.innova.drive.core.navigation.GuidanceConnection.OFFLINE_REROUTE, active.connection)
        session.session.value = session.session.value!!.copy(offline = false, reroutePending = false)
        advanceUntilIdle()
        assertEquals(null, (v.state.value.phase as com.innova.drive.ui.phone.navigation.NavPhase.Active).connection)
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
