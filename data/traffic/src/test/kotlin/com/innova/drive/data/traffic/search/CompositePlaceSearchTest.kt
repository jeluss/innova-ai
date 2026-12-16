package com.innova.drive.data.traffic.search

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PlaceSearchRepository
import com.innova.drive.core.model.SearchResult
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositePlaceSearchTest {
    private val here = GeoPoint(39.95, 32.75)
    private val senser = GeoPoint(39.9998302, 32.6040428)

    private fun r(id: String, name: String, at: GeoPoint) = SearchResult(id, name, null, at, null, false)

    private class Primary(var answer: DataResult<List<SearchResult>>) : PlaceSearchRepository {
        var calls = 0
        override suspend fun search(query: String, near: GeoPoint?): DataResult<List<SearchResult>> {
            calls++
            return answer
        }
    }

    private class Source(override val sourceName: String, var answer: () -> List<SearchResult>?) : FallbackPlaceSource {
        val queries = mutableListOf<String>()
        override suspend fun search(query: String, near: GeoPoint?): List<SearchResult>? {
            queries += query
            return answer()
        }
    }

    private fun ok(vararg x: SearchResult) = DataResult.Success(x.toList(), DataProvenance("TomTom Search", Instant.EPOCH))
    private fun repo(p: PlaceSearchRepository, vararg s: FallbackPlaceSource) = CompositePlaceSearchRepository(p, s.toList(), TimeSource { 0L })

    // ---- weak detection / text ----

    @Test fun foldIsTurkishInsensitive() {
        assertEquals("senser sitesi", SearchText.fold("ŞENSER  Sitesi"))
        assertEquals("cigdem ogretmen usta", SearchText.fold("Çiğdem Öğretmen Usta"))
        assertEquals("istanbul", SearchText.fold("İstanbul"))
        assertEquals("istanbul", SearchText.fold("ISTANBUL").replace('ı', 'i'))
    }

    @Test fun distinctiveTokenSkipsGenericWords() {
        assertEquals("senser", SearchText.distinctiveToken("Şenser sitesi"))
        assertEquals("gulbahce", SearchText.distinctiveToken("Gülbahçe Konutları"))
        assertNull(SearchText.distinctiveToken("Sitesi"))
        assertEquals("Şenser", SearchText.withoutGenericWords("Şenser Sitesi"))
        assertNull(SearchText.withoutGenericWords("Şenser"))
        assertNull(SearchText.withoutGenericWords("Sitesi"))
    }

    @Test fun weakWhenEmptyOrNoNameContainsToken() {
        assertTrue(SearchText.isWeak("Şenser sitesi", emptyList()))
        assertTrue(SearchText.isWeak("Şenser sitesi", listOf(r("1", "Şener Apartmanı", here), r("2", "Şener Market", here))))
        assertFalse(SearchText.isWeak("senser sitesi", listOf(r("1", "ŞENSER Konutları", here))))
        assertFalse(SearchText.isWeak("sitesi", listOf(r("1", "Bir Site", here))))
    }

    // ---- composite ----

    @Test fun strongTomTomAnswerIsReturnedAsIs_noFallbackCalls() = runTest {
        val p = Primary(ok(r("t1", "Kızılay Meydanı", here)))
        val n = Source("OSM") { error("must not be called") }
        val res = repo(p, n).search("kizilay", here)
        assertEquals(listOf("t1"), (res as DataResult.Success).data.map { it.id })
        assertTrue(n.queries.isEmpty())
    }

    @Test fun weakTomTomIsMergedWithFallbacks_matchesFirst_duplicatesDropped() = runTest {
        val p = Primary(ok(r("t1", "Şener Apartmanı", here), r("t2", "Şener Market", here)))
        val near = GeoPoint(senser.latitude + 0.0005, senser.longitude) // ~55 m away
        val n = Source("OSM") { listOf(r("osm:1", "Şenser Konutları", senser), r("osm:2", "Şener Market", GeoPoint(39.0, 32.0))) }
        val y = Source("Yandex") { listOf(r("y:1", "Şenser Sitesi", senser), r("y:2", "Şenser Konutları", near)) }
        val res = repo(p, n, y).search("Şenser sitesi", here) as DataResult.Success
        assertEquals(listOf("osm:1", "y:1", "t1", "t2", "osm:2"), res.data.map { it.id })
        assertEquals("TomTom Search + OSM + Yandex", res.provenance.sourceName)
        assertEquals(listOf("Şenser sitesi"), n.queries)
    }

    @Test fun noTomTomKey_searchIsKeyless() = runTest {
        val p = Primary(DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC)))
        val n = Source("OSM") { listOf(r("osm:1", "Şenser Konutları", senser)) }
        val y = Source("Yandex") { null } // no Yandex key
        val res = repo(p, n, y).search("Şenser", here) as DataResult.Success
        assertEquals("Şenser Konutları", res.data.single().name)
        assertEquals("OSM", res.provenance.sourceName)
    }

    @Test fun noKey_fallbackOffline_reportsTheFallbackError() = runTest {
        val p = Primary(DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC)))
        val n = Source("OSM") { throw java.net.UnknownHostException("offline") }
        assertEquals(AppError.NoNetwork, (repo(p, n).search("Şenser", here) as DataResult.Error).error)
    }

    @Test fun noKey_nothingFound_isEmptySuccess() = runTest {
        val p = Primary(DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC)))
        val res = repo(p, Source("OSM") { emptyList() }).search("qqqqzz", here)
        assertEquals(emptyList<SearchResult>(), (res as DataResult.Success).data)
    }

    @Test fun tomTomErrorButFallbackFinds_isSuccess() = runTest {
        val p = Primary(DataResult.Error(AppError.Timeout))
        val res = repo(p, Source("OSM") { listOf(r("osm:1", "Şenser Konutları", senser)) }).search("Şenser", here)
        assertEquals(1, (res as DataResult.Success).data.size)
    }

    @Test fun tomTomErrorAndFallbackEmpty_keepsTomTomError() = runTest {
        val p = Primary(DataResult.Error(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC)))
        val res = repo(p, Source("OSM") { emptyList() }).search("Şenser", here)
        assertEquals(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC), (res as DataResult.Error).error)
    }

    @Test fun oneFallbackFailing_doesNotHideTheOther() = runTest {
        val p = Primary(ok())
        val n = Source("OSM") { throw IOException("boom") }
        val y = Source("Yandex") { listOf(r("y:1", "Şenser Sitesi", senser)) }
        val res = repo(p, n, y).search("Şenser Sitesi", here) as DataResult.Success
        assertEquals(listOf("y:1"), res.data.map { it.id })
    }

    @Test fun shortQueryNeverCallsFallbacks() = runTest {
        val p = Primary(ok())
        val n = Source("OSM") { error("must not be called") }
        assertTrue(repo(p, n).search("ab", here) is DataResult.Success)
        assertTrue(n.queries.isEmpty())
    }

    @Test fun mergeKeepsSameNameFarApart() {
        val a = r("a", "Migros", GeoPoint(39.90, 32.80))
        val b = r("b", "MİGROS", GeoPoint(39.90, 32.80005)) // ~4 m → duplicate
        val c = r("c", "Migros", GeoPoint(39.92, 32.80)) // ~2 km → kept
        assertEquals(listOf("a", "c"), CompositePlaceSearchRepository.merge("migros", listOf(a), listOf(b, c)).map { it.id })
    }
}
