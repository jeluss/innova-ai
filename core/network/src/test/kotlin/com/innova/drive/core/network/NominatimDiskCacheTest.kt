package com.innova.drive.core.network

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimConfig
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NominatimDiskCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private var now = 1_800_000_000_000L

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client(cache: CacheStore) = NominatimClient(TestSupport.client(), TestSupport.json, { now }, NominatimConfig(server.url("/")), cache)

    @Test fun resolvedCellSurvivesRestartUntilTtl() = runTest {
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_kadikoy.json")))
        client(CacheStore(tmp.root, TestSupport.json)).reverse(GeoPoint(40.9909, 29.0303))
        // New process: fresh memory, same files.
        val again = client(CacheStore(tmp.root, TestSupport.json)).reverse(GeoPoint(40.9912, 29.0301))
        assertEquals(34, again!!.plateCode)
        assertEquals(1, server.requestCount)
        now += NominatimConfig().diskTtlMs + 1
        server.enqueue(MockResponse().setBody(TestSupport.fixture("nominatim_kadikoy.json")))
        client(CacheStore(tmp.root, TestSupport.json)).reverse(GeoPoint(40.9909, 29.0303))
        assertEquals(2, server.requestCount)
    }
}
