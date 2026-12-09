package com.innova.drive.data.youtube

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.YouTubeLinks
import com.innova.drive.core.model.YouTubeVideo
import com.innova.drive.core.network.NetworkModule
import com.innova.drive.data.youtube.publicfeed.YouTubePublicClient
import com.innova.drive.data.youtube.api.YouTubeApi
import com.innova.drive.data.youtube.db.YouTubeDatabase
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

private class FakeSecrets(var key: String?) : SecretStore {
    override suspend fun get(key: SecretKey): String? = if (key == SecretKey.YOUTUBE_API_KEY) this.key else null
    override suspend fun put(key: SecretKey, value: String?) { if (key == SecretKey.YOUTUBE_API_KEY) this.key = value }
    override fun observeConfigured(): Flow<Set<SecretKey>> = flowOf(if (key != null) setOf(SecretKey.YOUTUBE_API_KEY) else emptySet())
}

private class FakeSettings(lowData: Boolean = false) : SettingsRepository {
    override val settings = MutableStateFlow(AppSettings(lowDataMode = lowData))
    override suspend fun update(transform: (AppSettings) -> AppSettings) { settings.value = transform(settings.value) }
}

@RunWith(RobolectricTestRunner::class)
class YouTubeRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var db: YouTubeDatabase
    private lateinit var repo: YouTubeRepositoryImpl
    private val secrets = FakeSecrets("TEST_KEY_123")
    private val settings = FakeSettings()
    private var now = Instant.parse("2026-12-09T09:00:00Z").toEpochMilli()

    /** path -> response factory; unknown paths answer 500 so unexpected calls are visible. */
    private val routes = mutableMapOf<String, () -> MockResponse>()

    private fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("youtube/$name")).use { it.readBytes().toString(Charsets.UTF_8) }

    private fun ok(name: String) = { MockResponse().setBody(fixture(name)).setHeader("Content-Type", "application/json; charset=UTF-8") }
    private fun err(code: Int, name: String) = { MockResponse().setResponseCode(code).setBody(fixture(name)).setHeader("Content-Type", "application/json") }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath.removePrefix("/youtube/v3/")
                return routes[path]?.invoke() ?: MockResponse().setResponseCode(500)
            }
        }
        server.start()
        val client = OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).build()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/youtube/v3/"))
            .client(client)
            .addConverterFactory(NetworkModule.json().asConverterFactory("application/json".toMediaType()))
            .build()
            .create(YouTubeApi::class.java)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, YouTubeDatabase::class.java).allowMainThreadQueries().build()
        publicClient = YouTubePublicClient(client).apply { baseUrl = server.url("/").toString() }
        repo = YouTubeRepositoryImpl(api, db, secrets, settings, Dispatchers.IO, TimeSource { now }, publicClient)
    }

    private lateinit var publicClient: YouTubePublicClient

    private fun rss() = { MockResponse().setBody(fixture("rss_trthaber_20261209.xml")).setHeader("Content-Type", "text/xml; charset=UTF-8") }

    private val trtHaber = "UCBgTP2LOFVPmq15W-RH-WXA"

    @Test
    fun `subscribe by channel url without key verifies via rss and lists uploads`() = runTest {
        secrets.key = null
        routes["/feeds/videos.xml"] = rss()
        val r = repo.addSubscription("https://www.youtube.com/channel/$trtHaber") as DataResult.Success
        assertEquals("TRT Haber", r.data.title)
        assertEquals(trtHaber, r.data.channelId)
        assertEquals(listOf("TRT Haber"), repo.subscriptions.first().map { it.title })
        val req = takeAll().single()
        assertEquals(trtHaber, req.requestUrl!!.queryParameter("channel_id"))
        assertNull(req.requestUrl!!.queryParameter("key"))

        // served from the cache written while subscribing: no new request
        val feed = repo.subscriptionFeed() as DataResult.Success
        assertEquals(15, feed.data.size)
        val first = feed.data.first()
        assertEquals("DiTABxPbMow", first.videoId)
        assertEquals("TRT Haber", first.channelTitle)
        assertEquals(35L, first.viewCount)
        assertNull(first.durationSeconds)
        assertEquals(Instant.parse("2026-12-09T17:54:45Z"), first.publishedAt)
        assertEquals("https://i1.ytimg.com/vi/DiTABxPbMow/hqdefault.jpg", first.thumbnailUrl)
        assertEquals(0, server.requestCount - 1)
        // sorted newest first
        assertEquals(feed.data.sortedByDescending { it.publishedAt }, feed.data)
    }

    @Test
    fun `channel videos without key use the rss feed`() = runTest {
        secrets.key = null
        routes["/feeds/videos.xml"] = rss()
        val r = repo.channelVideos(trtHaber) as DataResult.Success
        assertEquals(15, r.data.size)
        assertTrue(takeAll().all { it.path!!.startsWith("/feeds/videos.xml") })
    }

    @Test
    fun `handle needs the optional key and bad input is rejected without network`() = runTest {
        secrets.key = null
        assertEquals(AppError.Unsupported(YouTubeLinks.HANDLE_NEEDS_KEY), (repo.addSubscription("@trthaber") as DataResult.Error).error)
        assertEquals(AppError.Parse(YouTubeLinks.NOT_A_LINK), (repo.addSubscription("trt haber") as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `handle resolves with the optional key`() = runTest {
        routes["channels"] = { MockResponse().setBody("""{"items":[{"id":"$trtHaber"}]}""") }
        routes["/feeds/videos.xml"] = rss()
        val r = repo.addSubscription("https://www.youtube.com/@trthaber") as DataResult.Success
        assertEquals(trtHaber, r.data.channelId)
        val handleReq = takeAll().first()
        assertEquals("@trthaber", handleReq.requestUrl!!.queryParameter("forHandle"))
    }

    @Test
    fun `unknown channel id is not stored`() = runTest {
        routes["/feeds/videos.xml"] = { MockResponse().setResponseCode(404) }
        val r = repo.addSubscription("UC" + "x".repeat(22)) as DataResult.Error
        assertEquals(AppError.NoData, r.error)
        assertTrue(repo.subscriptions.first().isEmpty())
    }

    @Test
    fun `feed offline serves stale cache`() = runTest {
        secrets.key = null
        routes["/feeds/videos.xml"] = rss()
        repo.addSubscription(trtHaber)
        now += 3L * 60 * 60 * 1000
        routes["/feeds/videos.xml"] = { MockResponse().setResponseCode(503) }
        val r = repo.subscriptionFeed() as DataResult.Error
        assertEquals(15, r.cached!!.size)
        assertTrue(r.cachedProvenance!!.fromCache)
        repo.removeSubscription(trtHaber)
        assertTrue(repo.subscriptions.first().isEmpty())
        assertEquals(AppError.NoData, (repo.subscriptionFeed() as DataResult.Error).error)
    }

    @Test
    fun `shared link resolves title through oembed without key`() = runTest {
        secrets.key = null
        routes["/oembed"] = {
            MockResponse().setBody("""{"title":"Haber bülteni","author_name":"TRT Haber","thumbnail_url":"https://i.ytimg.com/vi/DiTABxPbMow/hqdefault.jpg"}""")
        }
        val r = repo.videoFromLink("Şuna bak https://youtu.be/DiTABxPbMow?si=abc") as DataResult.Success
        assertEquals("DiTABxPbMow", r.data.videoId)
        assertEquals("Haber bülteni", r.data.title)
        assertEquals("TRT Haber", r.data.channelTitle)
        val req = takeAll().single()
        assertEquals("https://www.youtube.com/watch?v=DiTABxPbMow", req.requestUrl!!.queryParameter("url"))

        routes["/oembed"] = { MockResponse().setResponseCode(401) }
        assertEquals(AppError.Unsupported(YouTubePublicClient.NOT_EMBEDDABLE), (repo.videoFromLink("https://www.youtube.com/shorts/DiTABxPbMow") as DataResult.Error).error)
        assertEquals(AppError.Parse(YouTubeLinks.NOT_A_LINK), (repo.videoFromLink("https://example.com/watch?v=DiTABxPbMow") as DataResult.Error).error)
    }

    @Test
    fun `suggested channels are the verified list and has key reflects the store`() = runTest {
        assertEquals(7, repo.suggestedChannels.size)
        assertTrue(repo.suggestedChannels.all { YouTubeLinks.isChannelId(it.channelId) })
        assertTrue(repo.hasApiKey())
        secrets.key = " "
        assertFalse(repo.hasApiKey())
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun takeAll(): List<RecordedRequest> = buildList {
        while (true) add(server.takeRequest(10, TimeUnit.MILLISECONDS) ?: break)
    }

    @Test
    fun `missing key returns MissingApiKey without network`() = runTest {
        secrets.key = null
        val r = repo.searchVideos("elantra")
        assertEquals(AppError.MissingApiKey(ApiService.YOUTUBE_DATA), (r as DataResult.Error).error)
        secrets.key = "   "
        assertEquals(AppError.MissingApiKey(ApiService.YOUTUBE_DATA), (repo.searchChannels("x") as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `search combines search and videos details`() = runTest {
        routes["search"] = ok("search_videos.json")
        routes["videos"] = ok("videos.json")
        val r = repo.searchVideos("elantra cn7") as DataResult.Success
        val (videos, next) = r.data
        assertEquals("CBkQAA", next)
        assertEquals(listOf("vidAAAAAAA1", "vidLIVE0002", "vidGONE0003"), videos.map { it.videoId })

        val a = videos[0]
        assertEquals(3723L, a.durationSeconds)
        assertEquals(123_456L, a.viewCount)
        assertEquals("Oto Kanal", a.channelTitle)
        assertEquals("https://i.ytimg.com/vi/vidAAAAAAA1/mqdefault.jpg", a.thumbnailUrl)
        assertEquals(Instant.parse("2026-11-30T18:00:00Z"), a.publishedAt)
        assertFalse(a.isLive)

        val live = videos[1]
        assertTrue(live.isLive)
        assertNull(live.durationSeconds)
        assertEquals(4521L, live.viewCount)

        // not returned by videos.list → snippet data only, unknown numbers stay null
        val gone = videos[2]
        assertNull(gone.durationSeconds)
        assertNull(gone.viewCount)
        assertEquals("https://i.ytimg.com/vi/vidGONE0003/hqdefault.jpg", gone.thumbnailUrl)

        val requests = takeAll()
        val search = requests.first { it.requestUrl!!.encodedPath.endsWith("/search") }.requestUrl!!
        assertEquals("TEST_KEY_123", search.queryParameter("key"))
        assertEquals("video", search.queryParameter("type"))
        assertEquals("TR", search.queryParameter("regionCode"))
        assertEquals("tr", search.queryParameter("relevanceLanguage"))
        assertEquals("moderate", search.queryParameter("safeSearch"))
        assertEquals("snippet", search.queryParameter("part"))
        assertNull(search.queryParameter("eventType"))
        val details = requests.first { it.requestUrl!!.encodedPath.endsWith("/videos") }.requestUrl!!
        assertEquals("vidAAAAAAA1,vidLIVE0002,vidGONE0003", details.queryParameter("id"))
        assertEquals("snippet,contentDetails,statistics,liveStreamingDetails", details.queryParameter("part"))
    }

    @Test
    fun `live only search sets eventType and page token`() = runTest {
        routes["search"] = ok("search_videos.json")
        routes["videos"] = ok("videos.json")
        repo.searchVideos("trafik", liveOnly = true, pageToken = "CBkQAA")
        val search = takeAll().first { it.requestUrl!!.encodedPath.endsWith("/search") }.requestUrl!!
        assertEquals("live", search.queryParameter("eventType"))
        assertEquals("CBkQAA", search.queryParameter("pageToken"))
    }

    @Test
    fun `search results are cached for thirty minutes`() = runTest {
        routes["search"] = ok("search_videos.json")
        routes["videos"] = ok("videos.json")
        assertTrue(repo.searchVideos("Elantra") is DataResult.Success)
        assertEquals(2, server.requestCount)

        now += 29 * 60_000
        val cached = repo.searchVideos("elantra ") as DataResult.Success
        assertTrue(cached.provenance.fromCache)
        assertEquals(3, cached.data.first.size)
        assertEquals(2, server.requestCount)

        now += 2 * 60_000
        val fresh = repo.searchVideos("elantra") as DataResult.Success
        assertFalse(fresh.provenance.fromCache)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `low data mode extends cache ttl`() = runTest {
        settings.settings.value = AppSettings(lowDataMode = true)
        routes["search"] = ok("search_videos.json")
        routes["videos"] = ok("videos.json")
        repo.searchVideos("elantra")
        now += 90 * 60_000
        assertTrue((repo.searchVideos("elantra") as DataResult.Success).provenance.fromCache)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `quota exceeded maps to RateLimited and serves stale cache`() = runTest {
        routes["search"] = ok("search_videos.json")
        routes["videos"] = ok("videos.json")
        repo.searchVideos("elantra")
        now += 60 * 60_000
        routes["search"] = err(403, "error_quota.json")
        val r = repo.searchVideos("elantra") as DataResult.Error
        assertEquals(AppError.RateLimited(null), r.error)
        assertEquals(3, r.cached!!.first.size)
        assertTrue(r.cachedProvenance!!.fromCache)
    }

    @Test
    fun `invalid key variants map to InvalidApiKey`() = runTest {
        routes["search"] = err(400, "error_key_invalid.json")
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), (repo.searchVideos("a") as DataResult.Error).error)
        routes["search"] = err(403, "error_access_not_configured.json")
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), (repo.searchVideos("b") as DataResult.Error).error)
        routes["search"] = { MockResponse().setResponseCode(403).setBody("forbidden") }
        assertEquals(AppError.InvalidApiKey(ApiService.YOUTUBE_DATA), (repo.searchVideos("c") as DataResult.Error).error)
    }

    @Test
    fun `server error malformed json and timeout`() = runTest {
        routes["search"] = { MockResponse().setResponseCode(500) }
        assertEquals(AppError.Http(500), (repo.searchVideos("a") as DataResult.Error).error)
        routes["search"] = { MockResponse().setBody("{ \"items\": [ { \"id\": ") }
        assertTrue((repo.searchVideos("b") as DataResult.Error).error is AppError.Parse)
        routes["search"] = { MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE) }
        assertEquals(AppError.Timeout, (repo.searchVideos("c") as DataResult.Error).error)
    }

    @Test
    fun `offline returns NoNetwork`() = runTest {
        server.shutdown()
        assertEquals(AppError.NoNetwork, (repo.searchVideos("a") as DataResult.Error).error)
    }

    @Test
    fun `channel search`() = runTest {
        routes["search"] = ok("search_channels.json")
        val r = repo.searchChannels("oto") as DataResult.Success
        assertEquals(listOf("UCchannel00000000000001", "UCchannel00000000000002"), r.data.map { it.channelId })
        assertEquals("https://yt3.ggpht.com/oto=s240", r.data[0].thumbnailUrl)
        assertEquals("https://yt3.ggpht.com/haber=s88", r.data[1].thumbnailUrl)
        assertEquals("channel", takeAll().single().requestUrl!!.queryParameter("type"))
    }

    @Test
    fun `channel uploads resolve through uploads playlist and skip private videos`() = runTest {
        routes["channels"] = ok("channels.json")
        routes["playlistItems"] = ok("playlist_items.json")
        routes["videos"] = ok("videos.json")
        val r = repo.channelVideos("UCchannel00000000000001") as DataResult.Success
        assertEquals(listOf("vidAAAAAAA1"), r.data.map { it.videoId })
        val requests = takeAll()
        assertEquals("contentDetails", requests[0].requestUrl!!.queryParameter("part"))
        assertEquals("UUchannel00000000000001", requests[1].requestUrl!!.queryParameter("playlistId"))
        assertEquals("vidAAAAAAA1,vidPRIV0002", requests[2].requestUrl!!.queryParameter("id"))
    }

    @Test
    fun `unknown channel and inaccessible uploads are NoData`() = runTest {
        routes["channels"] = { MockResponse().setBody("{\"kind\":\"youtube#channelListResponse\",\"items\":[]}") }
        assertEquals(AppError.NoData, (repo.channelVideos("UCnope") as DataResult.Error).error)
        routes["channels"] = ok("channels.json")
        routes["playlistItems"] = err(403, "error_playlist_forbidden.json")
        assertEquals(AppError.NoData, (repo.channelVideos("UCchannel00000000000001") as DataResult.Error).error)
    }

    private fun video(id: String, live: Boolean = false) =
        YouTubeVideo(id, "Title $id", "Kanal", "UC1", null, if (live) null else 100, 5, Instant.parse("2026-01-01T00:00:00Z"), live)

    @Test
    fun `recents keep last position newest first`() = runTest {
        repo.markWatched(video("a"), 12.5f)
        now += 1000
        repo.markWatched(video("b"), 3f)
        now += 1000
        repo.markWatched(video("a"), 42f)
        assertEquals(listOf("a", "b"), repo.recents.first().map { it.videoId })
        assertEquals(42f, repo.lastPosition("a"))
        assertEquals(3f, repo.lastPosition("b"))
        assertEquals(0f, repo.lastPosition("unknown"))
        repo.markWatched(video("c"), Float.NaN)
        assertEquals(0f, repo.lastPosition("c"))
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), repo.recents.first().first().publishedAt)
    }

    @Test
    fun `favourites toggle`() = runTest {
        repo.setFavorite(video("a"), true)
        now += 1
        repo.setFavorite(video("b", live = true), true)
        assertEquals(listOf("b", "a"), repo.favorites.first().map { it.videoId })
        assertTrue(repo.favorites.first().first().isLive)
        repo.setFavorite(video("a"), false)
        assertEquals(listOf("b"), repo.favorites.first().map { it.videoId })
    }

    @Test
    fun `empty query is rejected without network`() = runTest {
        assertEquals(AppError.NoData, (repo.searchVideos("  ") as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }
}
