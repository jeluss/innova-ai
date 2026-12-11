package com.innova.drive.core.network

import com.innova.drive.core.model.GeoPoint
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PrefetchTest {
    private var now = 1_800_000_000_000L

    @Test fun runsAllSourcesInParallelAndSkipsSameCellRecently() = runTest {
        val calls = AtomicInteger()
        val failing = Prefetcher { error("source down") }
        val counting = Prefetcher { calls.incrementAndGet() }
        val prefetcher = NearbyPrefetcher(setOf(failing, counting), backgroundScope, { now }, minIntervalMs = 60_000, perSourceTimeoutMs = 1_000)
        val here = GeoPoint(40.9909, 29.0303)
        prefetcher.prefetch(here)!!.join()
        assertEquals(1, calls.get()) // a failing source does not stop the others
        assertNull(prefetcher.prefetch(GeoPoint(40.9912, 29.0301))) // same ~1 km cell, within the interval
        now += 61_000
        prefetcher.prefetch(here)!!.join()
        assertEquals(2, calls.get())
        assertNotNull(prefetcher.prefetch(GeoPoint(39.92, 32.85))?.also { it.join() }) // other cell
        assertEquals(3, calls.get())
    }

    @Test fun locationSupplierNullDoesNothing() = runTest {
        val calls = AtomicInteger()
        val prefetcher = NearbyPrefetcher(setOf(Prefetcher { calls.incrementAndGet() }), backgroundScope, { now }, 60_000, 1_000)
        prefetcher.prefetch { null }.join()
        assertEquals(0, calls.get())
        prefetcher.prefetch { GeoPoint(41.0, 29.0) }.join()
        assertEquals(1, calls.get())
    }
}
