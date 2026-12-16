package com.innova.drive.ui.car.state

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.SearchResult
import com.innova.drive.ui.car.fakes.CarNavData
import com.innova.drive.ui.car.fakes.FakeFavorites
import com.innova.drive.ui.car.fakes.FakeLocation
import com.innova.drive.ui.car.fakes.FakeNavigationRepository
import com.innova.drive.ui.car.fakes.FakeNavigationSession
import com.innova.drive.ui.car.fakes.FakeSecrets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Car address search: ordering, stale results, short queries, errors (NavScreenState). */
@OptIn(ExperimentalCoroutinesApi::class)
class NavSearchStateTest {
    /** Each query waits for its own answer, so tests decide the order in which responses arrive. */
    private class GatedSearch : PlaceSearchRepository {
        val gates = LinkedHashMap<String, CompletableDeferred<DataResult<List<SearchResult>>>>()
        val queries = mutableListOf<String>()
        override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> {
            queries += query
            return gates.getOrPut(query) { CompletableDeferred() }.await()
        }
        fun answer(query: String, vararg names: String) {
            gates.getOrPut(query) { CompletableDeferred() }.complete(
                DataResult.Success(names.map { SearchResult(it, it, null, CarNavData.destination, 100.0, true) }, DataProvenance("TomTom Search", CarNavData.now)),
            )
        }
    }

    private fun TestScope.state(search: PlaceSearchRepository) = NavScreenState(
        scope = backgroundScope,
        navigation = FakeNavigationRepository(),
        session = FakeNavigationSession(),
        search = search,
        secrets = FakeSecrets(),
        location = FakeLocation(),
        favoritesRepo = FakeFavorites(),
    )

    @Test fun slowOldAnswerNeverReplacesNewerResults() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("kadı")
        assertTrue(s.runSearch())
        s.setQuery("kadıköy")
        assertTrue(s.runSearch())
        search.answer("kadıköy", "Kadıköy İskele")
        // The answer for the first query arrives last (slow network): it must be dropped.
        search.answer("kadı", "Kadıçeşme")
        advanceUntilIdle()
        assertEquals(listOf("Kadıköy İskele"), s.searchState.value.results?.map { it.name })
        assertEquals("kadıköy", s.searchState.value.query)
    }

    @Test fun editingTheTextDropsResultsOfThePreviousQuery() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("migros")
        s.runSearch()
        search.answer("migros", "Migros")
        advanceUntilIdle()
        assertEquals(1, s.searchState.value.results?.size)
        s.setQuery("migro")
        assertNull(s.searchState.value.results)
        assertFalse(s.searchState.value.loading)
    }

    @Test fun clearWhileSearchingNeverShowsTheLateAnswer() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("taksim")
        s.runSearch()
        s.clearSearch()
        search.answer("taksim", "Taksim Meydanı")
        advanceUntilIdle()
        assertEquals(CarSearchState(), s.searchState.value)
    }

    @Test fun tooShortQueryIsNotSentAndReportsFalse() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("  k ")
        assertFalse(s.runSearch())
        assertTrue(search.queries.isEmpty())
        assertFalse(s.searchState.value.loading)
    }

    @Test fun queryIsNormalisedButTurkishCaseKept() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("  İstiklal   caddesi ")
        s.runSearch()
        assertEquals(listOf("İstiklal caddesi"), search.queries)
        assertEquals("İstiklal caddesi", NavScreenState.normalizeQuery("\tİstiklal \n caddesi"))
    }

    @Test fun duplicateIdsAreShownOnce() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("bim")
        s.runSearch()
        search.answer("bim", "BİM", "BİM")
        advanceUntilIdle()
        assertEquals(1, s.searchState.value.results?.size)
    }

    @Test fun errorReplacesLoadingAndKeepsQuery() = runTest(UnconfinedTestDispatcher()) {
        val search = GatedSearch()
        val s = state(search)
        s.setQuery("kadıköy")
        s.runSearch()
        assertTrue(s.searchState.value.loading)
        search.gates.getValue("kadıköy").complete(DataResult.Error(AppError.RateLimited(null)))
        advanceUntilIdle()
        assertEquals(AppError.RateLimited(null), s.searchState.value.error)
        assertFalse(s.searchState.value.loading)
        assertNull(s.searchState.value.results)
        assertEquals("kadıköy", s.searchState.value.query)
    }

    @Test fun resultTappedWithoutLocationFailsWithLocationError() = runTest(UnconfinedTestDispatcher()) {
        val s = NavScreenState(
            scope = backgroundScope, navigation = FakeNavigationRepository(), session = FakeNavigationSession(), search = GatedSearch(),
            secrets = FakeSecrets(), location = FakeLocation(null), favoritesRepo = FakeFavorites(),
        )
        advanceUntilIdle()
        s.planTo(CarNavData.dest)
        advanceUntilIdle()
        val p = s.phase.value
        assertTrue(p is CarNavPhase.Failed && p.error == AppError.LocationUnavailable)
    }
}
