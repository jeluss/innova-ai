package com.innova.drive.core.navigation

import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.NavRouteType
import com.innova.drive.core.model.RouteAvoid
import com.innova.drive.core.model.RouteRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedPlacesStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun addRenameRemoveAndPersist() = runTest {
        val f = tmp.root.resolve("saved.json")
        val store = SavedPlacesStore(f)
        val a = store.add("  Annem  ", GeoPoint(41.0, 29.0), "Örnek Sokak")
        assertEquals("Annem", a.name)
        // Same spot again: renamed, not duplicated.
        store.add("Annemler", GeoPoint(41.0001, 29.0001))
        assertEquals(1, store.places.value.size)
        assertEquals("Annemler", store.places.value.single().name)
        val b = store.add("", GeoPoint(41.1, 29.1), "Spor Salonu, Kadıköy")
        assertEquals("Spor Salonu", b.name)
        store.rename(b.id, "Salon")
        store.remove(a.id)
        val reloaded = SavedPlacesStore(f)
        assertEquals(listOf("Salon"), reloaded.places.value.map { it.name })
    }

    @Test fun corruptFileStartsEmpty() {
        val f = tmp.root.resolve("bad.json").apply { writeText("{not json") }
        assertTrue(SavedPlacesStore(f).places.value.isEmpty())
    }

    @Test fun preferencesApplyToRequests() {
        val r = RouteRequest(GeoPoint(41.0, 29.0), GeoPoint(41.1, 29.1))
            .withPreferences(AppSettings(navAvoids = setOf(RouteAvoid.FERRIES), navRouteType = NavRouteType.SHORT))
        assertEquals(setOf(RouteAvoid.FERRIES), r.avoids)
        assertEquals(NavRouteType.SHORT, r.routeType)
    }
}
