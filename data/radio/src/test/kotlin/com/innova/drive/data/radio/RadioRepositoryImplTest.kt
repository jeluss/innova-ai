package com.innova.drive.data.radio

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.data.radio.db.RadioDatabase
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RadioRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }
    private val server = MockWebServer()
    private var now = 1_796_700_000_000L
    private lateinit var db: RadioDatabase
    private lateinit var repo: RadioRepositoryImpl
    @Volatile private var stations: () -> MockResponse = { MockResponse().setBody(fixture()) }
    private val requests = java.util.Collections.synchronizedList(mutableListOf<String>())

    private val settings = object : SettingsRepository {
        override val settings = MutableStateFlow(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) { settings.value = transform(settings.value) }
    }

    private fun fixture() = javaClass.classLoader!!.getResource("fixtures/radio_tr_top.json")!!.readText()

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request.path!!
                return when {
                    request.path == "/json/servers" -> MockResponse().setBody("""[{"name":"de1.api.radio-browser.info"}]""")
                    request.path!!.startsWith("/json/stations/") -> stations()
                    request.path!!.startsWith("/json/url/") -> MockResponse().setResponseCode(503)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RadioDatabase::class.java).allowMainThreadQueries().build()
        val cache = CacheStore(tmp.root, json)
        val client = RadioBrowserClient(
            OkHttpClient.Builder().readTimeout(700, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),
            json, cache, { emptyList() }, { now },
            RadioBrowserConfig(bootstrapHosts = listOf("de1.api.radio-browser.info"), baseUrlFor = { server.url("/") }),
            Backoff(1, 2),
        )
        repo = RadioRepositoryImpl(client, db.radioDao(), cache, settings, TimeSource { now })
    }

    @After fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test fun popularTurkeyMapsRealFixture() = runBlocking {
        val r = repo.stations(RadioCategory.POPULAR_TR, limit = 10) as DataResult.Success
        assertEquals(listOf("Power POP", "DamarTurk FM", "JOY TÜRK TURKEY"), r.data.map { it.name })
        val power = r.data[0]
        assertEquals("https://listen.powerapp.com.tr/powerpop/128/chunks.m3u8", power.streamUrl)
        assertEquals(listOf("00s", "70s", "80s", "90s", "pop", "rock"), power.tags)
        assertNull(power.codec) // "UNKNOWN" is not shown
        assertNull(power.bitrateKbps) // 0 = unknown
        assertEquals("TR", power.countryCode)
        assertEquals(RadioMapper.HLS_MIME, repo.mimeTypeHint(power.id))
        assertNull(repo.mimeTypeHint(r.data[1].id))
        assertEquals(128, r.data[1].bitrateKbps)
        assertTrue(requests.any { it.startsWith("/json/stations/bycountrycodeexact/TR?order=clickcount&reverse=true&hidebroken=true&limit=20") })
        assertEquals(2, repo.stations(RadioCategory.POPULAR_TR, limit = 2).let { (it as DataResult.Success).data.size })
    }

    @Test fun cleaningDropsBrokenDuplicatesAndNonHttpPrefersHttps() = runBlocking {
        stations = {
            MockResponse().setBody(
                """[
                {"stationuuid":"00000000-0000-0000-0000-000000000001","name":"Radyo A","url":"https://a.example/live","url_resolved":"http://a.example/live","lastcheckok":1},
                {"stationuuid":"00000000-0000-0000-0000-000000000002","name":"radyo a ","url":"https://a.example/live","url_resolved":"http://a.example/live","lastcheckok":1},
                {"stationuuid":"00000000-0000-0000-0000-000000000003","name":"Kırık","url":"https://b.example/live","lastcheckok":0},
                {"stationuuid":"00000000-0000-0000-0000-000000000004","name":"RTMP","url":"rtmp://c.example/live","url_resolved":"","lastcheckok":1},
                {"stationuuid":"00000000-0000-0000-0000-000000000005","name":"  ","url":"https://d.example/live","lastcheckok":1},
                {"stationuuid":"00000000-0000-0000-0000-000000000006","name":"Radyo B","url":"http://e.example/live","url_resolved":"http://e.example/live;","lastcheckok":1}
                ]""",
            )
        }
        val list = (repo.stations(RadioCategory.JAZZ) as DataResult.Success).data
        assertEquals(listOf("Radyo A", "Radyo B"), list.map { it.name })
        assertEquals("https://a.example/live", list[0].streamUrl)
        assertEquals("http://e.example/live;", list[1].streamUrl)
        assertTrue(requests.any { it.contains("tag=jazz&tagExact=true") })
    }

    @Test fun foreignExcludesTurkishStations() = runBlocking {
        stations = {
            MockResponse().setBody(
                """[{"stationuuid":"00000000-0000-0000-0000-000000000001","name":"TR","url":"https://a/1","countrycode":"TR","lastcheckok":1},
                   {"stationuuid":"00000000-0000-0000-0000-000000000002","name":"DE","url":"https://a/2","countrycode":"DE","lastcheckok":1}]""",
            )
        }
        assertEquals(listOf("DE"), (repo.stations(RadioCategory.FOREIGN) as DataResult.Success).data.map { it.name })
        assertTrue(requests.any { it.startsWith("/json/stations/topvote/100?hidebroken=true") })
    }

    @Test fun categoryCachedSixHoursThenStaleOnFailure() = runBlocking {
        repo.stations(RadioCategory.TURKISH)
        val stationCalls = { requests.count { it.startsWith("/json/stations/") } }
        now += 5 * 60 * 60_000L
        assertTrue((repo.stations(RadioCategory.TURKISH) as DataResult.Success).provenance.fromCache)
        assertEquals(1, stationCalls())
        now += 2 * 60 * 60_000L
        stations = { MockResponse().setResponseCode(503) }
        val r = repo.stations(RadioCategory.TURKISH) as DataResult.Error
        assertEquals(AppError.Http(503), r.error)
        assertEquals(3, r.cached!!.size)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test fun timeoutAndMalformedWithoutCache() = runBlocking {
        stations = { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }
        assertEquals(AppError.Timeout, (repo.stations(RadioCategory.ROCK) as DataResult.Error).error)
        stations = { MockResponse().setBody("{not json") }
        val e = repo.stations(RadioCategory.POP) as DataResult.Error
        assertTrue(e.error is AppError.Parse)
        assertNull(e.cached)
        stations = { MockResponse().setResponseCode(404) }
        assertEquals(AppError.NoData, (repo.stations(RadioCategory.NEWS) as DataResult.Error).error)
    }

    @Test fun searchIgnoresVeryShortQueries() = runBlocking {
        assertTrue((repo.search(" k ") as DataResult.Success).data.isEmpty())
        assertTrue(requests.none { it.contains("name=") })
        assertEquals(3, (repo.search("power") as DataResult.Success).data.size)
        assertTrue(requests.any { it.contains("name=power") })
    }

    @Test fun favoritesAndRecentsPersistOffline() = runBlocking {
        val list = (repo.stations(RadioCategory.POPULAR_TR) as DataResult.Success).data
        repo.setFavorite(list[0], true)
        now += 1000
        repo.setFavorite(list[1], true)
        assertEquals(listOf("DamarTurk FM", "Power POP"), repo.favorites.first().map { it.name })
        // Re-favoriting keeps the original order position.
        now += 1000
        repo.setFavorite(list[0], true)
        assertEquals(listOf("DamarTurk FM", "Power POP"), repo.favorites.first().map { it.name })
        repo.setFavorite(list[1], false)
        assertEquals(listOf("Power POP"), repo.favorites.first().map { it.name })
        assertEquals(RadioMapper.HLS_MIME, db.radioDao().observeFavorites().first().single().mimeTypeHint)

        for (i in 0 until 35) {
            now += 1000
            repo.markPlayed(list[i % 3].copy(id = "id-$i", name = "S$i"))
        }
        val recents = repo.recents.first()
        assertEquals(30, recents.size)
        assertEquals("S34", recents.first().name)
        now += 1000
        repo.markPlayed(list[2])
        assertEquals("JOY TÜRK TURKEY", repo.recents.first().first().name)
    }

    @Test fun reportClickIsBestEffort() = runBlocking {
        repo.reportClick("fb1fd397-78fd-11ea-8a3b-52543be04c81") // server answers 503 → ignored
        repo.reportClick("not-a-uuid") // never sent
        assertEquals(1, requests.count { it.startsWith("/json/url/") })
    }
}
