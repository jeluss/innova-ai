package com.innova.drive.data.traffic

import app.cash.turbine.test
import com.innova.drive.core.model.CoordinateText
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.GoogleMapsUrls
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Keyless traffic building blocks: Ev/İş store, Google Maps traffic URL, coordinate parsing. */
class KeylessTrafficTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val home = GeoPoint(40.990912, 29.030345)
    private val work = GeoPoint(41.076512, 29.012201)

    private fun file() = File(tmp.root, FavoriteLocationStore.FILE_NAME)

    @Test fun emptyWhenNoFile() = runTest(UnconfinedTestDispatcher()) {
        val store = FavoriteLocationStore(file(), json, StandardTestDispatcher(testScheduler))
        assertEquals(emptyList<Any>(), store.favorites.first())
    }

    @Test fun saveReplaceRemoveAndPersist() = runTest(UnconfinedTestDispatcher()) {
        val io = StandardTestDispatcher(testScheduler)
        val store = FavoriteLocationStore(file(), json, io)
        store.favorites.test {
            assertEquals(emptyList<Any>(), awaitItem())
            store.save(FavoriteKind.WORK, work, "  Levent ofis  ")
            assertEquals(listOf(FavoriteKind.WORK), awaitItem().map { it.kind })
            store.save(FavoriteKind.HOME, home)
            val both = awaitItem()
            assertEquals(listOf(FavoriteKind.HOME, FavoriteKind.WORK), both.map { it.kind })
            assertEquals("Levent ofis", both[1].address)
            assertNull(both[0].address)
            store.save(FavoriteKind.HOME, work)
            assertEquals(work, awaitItem().first { it.kind == FavoriteKind.HOME }.location)
            store.remove(FavoriteKind.WORK)
            assertEquals(listOf(FavoriteKind.HOME), awaitItem().map { it.kind })
            cancelAndIgnoreRemainingEvents()
        }
        // A fresh instance (app restart) reads the same data back.
        val reloaded = FavoriteLocationStore(file(), json, io).favorites.first()
        assertEquals(1, reloaded.size)
        assertEquals(FavoriteKind.HOME, reloaded.single().kind)
        assertEquals(work, reloaded.single().location)
        assertFalse(File(tmp.root, FavoriteLocationStore.FILE_NAME + ".tmp").exists())
    }

    @Test fun corruptOrInvalidFileReadsAsEmptyOrSkipsBadRows() = runTest(UnconfinedTestDispatcher()) {
        val io = StandardTestDispatcher(testScheduler)
        file().writeText("{not json")
        assertEquals(emptyList<Any>(), FavoriteLocationStore(file(), json, io).favorites.first())
        file().writeText("""[{"kind":"HOME","lat":999.0,"lon":29.0},{"kind":"MARS","lat":1.0,"lon":1.0},{"kind":"WORK","lat":41.07,"lon":29.01}]""")
        val list = FavoriteLocationStore(file(), json, io).favorites.first()
        assertEquals(listOf(FavoriteKind.WORK), list.map { it.kind })
    }

    @Test fun storedFileHoldsOnlyPlaceData() = runTest(UnconfinedTestDispatcher()) {
        val store = FavoriteLocationStore(file(), json, StandardTestDispatcher(testScheduler))
        store.save(FavoriteKind.HOME, home, "Kadıköy")
        val text = file().readText()
        assertTrue(text.contains("\"HOME\""))
        assertTrue(text.contains("Kadıköy"))
        assertFalse(text.contains("key", ignoreCase = true))
    }

    @Test fun addressIsTrimmedAndCapped() = runTest(UnconfinedTestDispatcher()) {
        val store = FavoriteLocationStore(file(), json, StandardTestDispatcher(testScheduler))
        store.save(FavoriteKind.HOME, home, "x".repeat(500))
        assertEquals(FavoriteLocationStore.MAX_ADDRESS, store.favorites.first().single().address!!.length)
        store.save(FavoriteKind.HOME, home, "   ")
        assertNull(store.favorites.first().single().address)
    }

    @Test fun googleMapsTrafficUrlFollowsDocumentedMapsUrlsFormat() {
        assertEquals(
            "https://www.google.com/maps/@?api=1&map_action=map&center=40.99091%2C29.03035&zoom=13&layer=traffic",
            GoogleMapsUrls.trafficMap(GeoPoint(40.990912, 29.030345)),
        )
        // Without a position Maps centres on the user itself.
        assertEquals("https://www.google.com/maps/@?api=1&map_action=map&layer=traffic", GoogleMapsUrls.trafficMap(null))
        assertTrue(GoogleMapsUrls.trafficMap(home, zoom = 99).contains("&zoom=21&"))
        assertTrue(GoogleMapsUrls.trafficMap(GeoPoint(-33.712206, 150.311941), zoom = -3).contains("center=-33.71221%2C150.31194&zoom=0"))
    }

    @Test fun coordinateTextParsing() {
        assertEquals(GeoPoint(41.0123, 29.0456), CoordinateText.parse("41.0123, 29.0456"))
        assertEquals(GeoPoint(41.0123, 29.0456), CoordinateText.parse(" 41.0123,29.0456 "))
        assertEquals(GeoPoint(41.0, 29.0), CoordinateText.parse("41 29"))
        assertEquals(GeoPoint(-33.7122, 150.3119), CoordinateText.parse("-33.7122; 150.3119"))
        assertNull(CoordinateText.parse(""))
        assertNull(CoordinateText.parse("Kadıköy"))
        assertNull(CoordinateText.parse("91.0, 29.0"))
        assertNull(CoordinateText.parse("41.0, 181.0"))
        assertNull(CoordinateText.parse("0, 0"))
        assertNull(CoordinateText.parse("41,0123, 29,0456"))
    }
}
