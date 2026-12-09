package com.innova.drive.data.tv

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.BuiltInPlaylists
import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.data.tv.community.TvSourceSettings
import kotlinx.coroutines.flow.MutableStateFlow
import com.innova.drive.core.model.DataResult
import com.innova.drive.data.tv.db.TvDatabase
import com.innova.drive.data.tv.source.DefaultSourceFetcher
import com.innova.drive.data.tv.source.OpenedSource
import com.innova.drive.data.tv.source.SourceException
import com.innova.drive.data.tv.source.SourceFetcher
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvRepositoryImplTest {

    private lateinit var server: MockWebServer
    private lateinit var db: TvDatabase
    private lateinit var repo: TvRepositoryImpl
    private var now = Instant.parse("2026-12-09T09:30:00Z").toEpochMilli()

    private val client = OkHttpClient.Builder().readTimeout(1, TimeUnit.SECONDS).callTimeout(3, TimeUnit.SECONDS).build()

    /** Real HTTP path (MockWebServer); content:// is not reachable in JVM tests. */
    private val fetcher = object : SourceFetcher {
        override suspend fun open(uri: String, maxBytes: Long): OpenedSource =
            if (uri.startsWith("http")) DefaultSourceFetcher.openHttp(client, uri, maxBytes)
            else throw SourceException(AppError.Unsupported("test"))
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TvDatabase::class.java).allowMainThreadQueries().build()
        repo = TvRepositoryImpl(db, fetcher, Dispatchers.IO, TimeSource { now }, sourceSettings)
        repo.communitySourceUrl = server.url("/iptv/countries/tr.m3u").toString()
    }

    private val sourceSettings = object : TvSourceSettings {
        override val communityEnabled = MutableStateFlow(true)
        override fun setCommunityEnabled(enabled: Boolean) { communityEnabled.value = enabled }
        override fun communityName() = "Türkiye ücretsiz kanallar"
    }

    private fun enqueueCommunitySnapshot() {
        server.enqueue(MockResponse().setBody(Buffer().write(resource("m3u/iptv_org_tr_20261209.m3u"))))
    }

    @Test
    fun `community list is added by default filtered and labelled`() = runTest {
        enqueueCommunitySnapshot()
        assertNull(repo.ensureDefaultSources())
        val playlist = repo.playlists.first().single()
        assertEquals(BuiltInPlaylists.TR_FREE_URI, playlist.sourceUri)
        assertEquals("Türkiye ücretsiz kanallar", playlist.name)
        val channels = repo.channels().first()
        assertEquals(playlist.channelCount, channels.size)
        assertTrue(channels.size in 40..120)
        val names = channels.map { it.name }
        assertEquals("TRT 1", names.first())
        assertFalse(names.any { it.contains("beIN", true) || it.contains("Disney", true) || it.contains("Eurosport", true) })
        val trt2 = channels.single { it.name == "TRT 2" }
        assertEquals("Ulusal · Bölge kısıtlı", trt2.groupTitle)
        assertEquals(ChannelGroup.GENERAL, trt2.group)
        assertEquals(ChannelGroup.NEWS, channels.single { it.name == "Bloomberg HT" }.group)
        assertEquals(ChannelGroup.KIDS, channels.single { it.name == "TRT Çocuk" }.group)
        assertTrue(channels.all { it.httpHeaders.isEmpty() })
        assertEquals("/iptv/countries/tr.m3u", server.takeRequest().path)
    }

    @Test
    fun `community list is refreshed at most daily and works offline from cache`() = runTest {
        enqueueCommunitySnapshot()
        assertNull(repo.ensureDefaultSources())
        val count = repo.channels().first().size
        // same day: no request at all
        now += 23L * 60 * 60 * 1000
        assertNull(repo.ensureDefaultSources())
        assertEquals(1, server.requestCount)
        // next day, offline (server error): cached channels stay, the error is reported
        now += 2L * 60 * 60 * 1000
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(AppError.Http(503), repo.ensureDefaultSources())
        assertEquals(count, repo.channels().first().size)
        // failed downloads are not retried immediately
        assertEquals(AppError.Http(503), repo.ensureDefaultSources())
        assertEquals(2, server.requestCount)
        // after the retry gap it downloads again
        now += TvRepositoryImpl.DEFAULT_RETRY_MS
        enqueueCommunitySnapshot()
        assertNull(repo.ensureDefaultSources())
        assertEquals(3, server.requestCount)
        assertEquals(count, repo.channels().first().size)
    }

    @Test
    fun `first download offline leaves no empty playlist and reports the error`() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val error = repo.ensureDefaultSources()
        assertNotNull(error)
        assertTrue(repo.playlists.first().isEmpty())
    }

    @Test
    fun `hiding the community list removes it and keeps it hidden`() = runTest {
        enqueueCommunitySnapshot()
        repo.ensureDefaultSources()
        val id = repo.playlists.first().single().id
        val ch = repo.channels().first().first()
        repo.setFavorite(ch.id, true)

        repo.deletePlaylist(id)
        assertFalse(repo.defaultSourceEnabled.first())
        assertTrue(repo.playlists.first().isEmpty())
        assertTrue(repo.favorites.first().isEmpty())
        now += 3L * 24 * 60 * 60 * 1000
        assertNull(repo.ensureDefaultSources())
        assertEquals(1, server.requestCount)

        enqueueCommunitySnapshot()
        assertNull(repo.setDefaultSourceEnabled(true))
        assertTrue(repo.defaultSourceEnabled.first())
        assertEquals(1, repo.playlists.first().size)
        assertNull(repo.setDefaultSourceEnabled(false))
        assertTrue(repo.playlists.first().isEmpty())
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun resource(path: String): ByteArray =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream(path)).use { it.readBytes() }

    private fun enqueuePlaylist() {
        server.enqueue(MockResponse().setBody(Buffer().write(resource("m3u/edge_cases.m3u"))).setHeader("Content-Type", "audio/x-mpegurl"))
    }

    private suspend fun importFixture(): Long {
        enqueuePlaylist()
        val r = repo.importPlaylist("Test", server.url("/lists/tr.m3u").toString())
        assertTrue("import failed: $r", r is DataResult.Success)
        return (r as DataResult.Success).data.id
    }

    @Test
    fun `import over http stores channels with groups headers and header epg url`() = runTest {
        val id = importFixture()
        val playlist = repo.playlists.first().single()
        assertEquals(id, playlist.id)
        assertEquals(7, playlist.channelCount)
        assertEquals("https://epg.example.org/guide.xml.gz", playlist.epgUrl)

        val all = repo.channels().first()
        assertEquals(7, all.size)
        val haber = all.single { it.name == "Haber, Kanal: Canlı" }
        assertEquals(ChannelGroup.NEWS, haber.group)
        assertEquals("https://www.example.org/", haber.httpHeaders["Referer"])
        assertEquals(server.url("/lists/live/spor1.m3u8").toString(), all.single { it.name == "Spor 1" }.streamUrl)
        assertEquals(ChannelGroup.SPORTS, repo.channels(ChannelGroup.SPORTS).first().single().group)
    }

    @Test
    fun `turkish aware search`() = runTest {
        importFixture()
        assertEquals(listOf("İzmir TV"), repo.channels(query = "izmir").first().map { it.name })
        assertEquals(listOf("İzmir TV"), repo.channels(query = "IZMIR").first().map { it.name })
        assertEquals(listOf("Müzik Kanalı"), repo.channels(query = "muzik kanali").first().map { it.name })
        assertEquals(listOf("Haber, Kanal: Canlı"), repo.channels(query = "CANLI").first().map { it.name })
        assertTrue(repo.channels(query = "%").first().isEmpty())
    }

    @Test
    fun `http error is mapped and playlist not kept`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val r = repo.importPlaylist("X", server.url("/missing.m3u").toString())
        assertEquals(AppError.NoData, (r as DataResult.Error).error)
        server.enqueue(MockResponse().setResponseCode(503))
        val r2 = repo.importPlaylist("X", server.url("/down.m3u").toString())
        assertEquals(AppError.Http(503), (r2 as DataResult.Error).error)
        assertTrue(repo.playlists.first().isEmpty())
    }

    @Test
    fun `timeout is mapped`() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val r = repo.importPlaylist("X", server.url("/slow.m3u").toString())
        assertEquals(AppError.Timeout, (r as DataResult.Error).error)
    }

    private fun bigPlaylist(): String = buildString {
        append("#EXTM3U\n")
        repeat(100) { append("#EXTINF:-1,Channel $it\nhttp://a.example/$it.m3u8\n") }
    }

    @Test
    fun `oversized playlist rejected by declared content length`() = runTest {
        repo.maxPlaylistBytes = 1024
        server.enqueue(MockResponse().setBody(bigPlaylist()))
        val r = repo.importPlaylist("X", server.url("/huge.m3u").toString())
        assertEquals(AppError.Unsupported("source_too_large"), (r as DataResult.Error).error)
        assertTrue(repo.playlists.first().isEmpty())
    }

    @Test
    fun `oversized chunked playlist stopped while streaming`() = runTest {
        repo.maxPlaylistBytes = 1024
        server.enqueue(MockResponse().setChunkedBody(bigPlaylist(), 256))
        val r = repo.importPlaylist("X", server.url("/huge.m3u").toString())
        assertEquals(AppError.Unsupported("source_too_large"), (r as DataResult.Error).error)
        assertTrue(repo.playlists.first().isEmpty())
        assertTrue(repo.channels().first().isEmpty())
    }

    @Test
    fun `garbage body yields parse error`() = runTest {
        server.enqueue(MockResponse().setBody("<html>not a playlist</html>"))
        val r = repo.importPlaylist("X", server.url("/x.m3u").toString())
        assertEquals(AppError.Parse("no_channels"), (r as DataResult.Error).error)
    }

    @Test
    fun `single HLS stream url becomes one channel playlist`() = runTest {
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nlow/index.m3u8\n"))
        val url = server.url("/live/master.m3u8").toString()
        val r = repo.importPlaylist("Canlı", url) as DataResult.Success
        assertEquals(1, r.data.channelCount)
        assertEquals(url, repo.channels().first().single().streamUrl)
    }

    @Test
    fun `unsupported scheme is reported`() = runTest {
        val r = repo.importPlaylist("X", "ftp://example.org/list.m3u")
        assertTrue((r as DataResult.Error).error is AppError.Unsupported)
    }

    @Test
    fun `favourites survive refresh and are removed with playlist`() = runTest {
        val id = importFixture()
        val trt = repo.channels(query = "trt").first().single()
        repo.setFavorite(trt.id, true)
        assertEquals(listOf(trt.id), repo.favorites.first().map { it.id })
        assertTrue(repo.channels(query = "trt").first().single().isFavorite)

        enqueuePlaylist()
        val refreshed = repo.refreshPlaylist(id)
        assertTrue(refreshed is DataResult.Success)
        assertEquals(listOf(trt.id), repo.favorites.first().map { it.id })

        repo.setFavorite(trt.id, false)
        assertTrue(repo.favorites.first().isEmpty())
        repo.setFavorite(trt.id, true)
        repo.deletePlaylist(id)
        assertTrue(repo.favorites.first().isEmpty())
        assertTrue(repo.channels().first().isEmpty())
    }

    @Test
    fun `refresh removes channels that disappeared and keeps cache on failure`() = runTest {
        val id = importFixture()
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXTINF:-1 tvg-id=\"TRT1.tr\" group-title=\"Ulusal, Genel\",TRT 1 HD\nhttps://stream.example.org/trt1/index.m3u8\n"))
        now += 60_000
        val r = repo.refreshPlaylist(id) as DataResult.Success
        assertEquals(1, r.data.channelCount)
        assertEquals(listOf("TRT 1 HD"), repo.channels().first().map { it.name })

        server.enqueue(MockResponse().setResponseCode(500))
        val failed = repo.refreshPlaylist(id) as DataResult.Error
        assertEquals(AppError.Http(500), failed.error)
        assertEquals(1, failed.cached!!.channelCount)
        assertTrue(failed.cachedProvenance!!.fromCache)
        assertEquals(1, repo.channels().first().size)
    }

    @Test
    fun `built in official playlist imports only on request`() = runTest {
        assertTrue(repo.playlists.first().isEmpty())
        val r = repo.importPlaylist("Resmî yayınlar", BuiltInSources.OFFICIAL_URI) as DataResult.Success
        assertEquals(BuiltInSources.official.size, r.data.channelCount)
        val channels = repo.channels().first()
        assertEquals(BuiltInSources.official.map { it.streamUrl }, channels.map { it.streamUrl })
        assertEquals(BuiltInSources.official.map { it.group }, channels.map { it.group })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `epg refresh matches by tvg-id and display name and serves now next`() = runTest {
        importFixture()
        val id = repo.playlists.first().single().id
        val gz = ByteArrayOutputStream().also { bos -> GZIPOutputStream(bos).use { it.write(resource("epg/guide.xml")) } }.toByteArray()
        server.enqueue(MockResponse().setBody(Buffer().write(gz)))
        // Point the playlist at the mock server instead of the fixture's example.org EPG url.
        db.openHelper.writableDatabase.execSQL("UPDATE playlists SET epgUrl = '${server.url("/guide.xml.gz")}' WHERE id = $id")

        val r = repo.refreshEpg(id)
        assertTrue("epg failed: $r", r is DataResult.Success)
        // TRT1: Sabah (ended 30 min ago, retained), Öğle, Akşam. Haber: 1. Müzik: 1. Old/unrelated dropped.
        assertEquals(5, (r as DataResult.Success).data)

        val channels = repo.channels().first()
        val trt = channels.single { it.name == "TRT 1 HD" }
        val (nowP, nextP) = repo.nowNext(trt)
        assertEquals("Öğle Programı", nowP!!.title)
        assertEquals("Akşam Dizisi", nextP!!.title)

        // display-name match ("Haber, Kanal") although tvg-id differs
        val haber = channels.single { it.name.startsWith("Haber") }
        val (hNow, hNext) = repo.nowNext(haber)
        assertEquals("Ana Haber (UTC)", hNow!!.title)
        assertNull(hNext)

        // name match with quality suffix ("MÜZİK KANALI HD"); programme starts in the future
        val muzik = channels.single { it.name == "Müzik Kanalı" }
        val (mNow, mNext) = repo.nowNext(muzik)
        assertNull(mNow)
        assertEquals("Open Ended 1", mNext!!.title)

        // no EPG for this one
        assertEquals(null to null, repo.nowNext(channels.single { it.name == "Spor 1" }))
    }

    @Test
    fun `epg retention drops programmes ended more than six hours ago`() = runTest {
        importFixture()
        val id = repo.playlists.first().single().id
        server.enqueue(MockResponse().setBody(Buffer().write(resource("epg/guide.xml"))))
        db.openHelper.writableDatabase.execSQL("UPDATE playlists SET epgUrl = '${server.url("/guide.xml")}' WHERE id = $id")
        assertTrue(repo.refreshEpg(id) is DataResult.Success)
        val trt = repo.channels(query = "trt").first().single()

        // 7 h later: everything on TRT1 (last ends 11:30Z) is older than 6 h after 17:31Z
        now = Instant.parse("2026-12-09T17:31:00Z").toEpochMilli()
        assertEquals(null to null, repo.nowNext(trt))
        assertEquals(1, db.dao().programCount(id)) // only Müzik (ends 16:00Z) is within retention
    }

    @Test
    fun `epg without url is no data`() = runTest {
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXTINF:-1,A\nhttp://a.example/a.m3u8\n"))
        val p = repo.importPlaylist("A", server.url("/a.m3u").toString()) as DataResult.Success
        assertNull(p.data.epgUrl)
        assertEquals(AppError.NoData, (repo.refreshEpg(p.data.id) as DataResult.Error).error)
    }

    @Test
    fun `channel ids are stable`() {
        val a = TvRepositoryImpl.channelId(3, "http://x/1", "A")
        assertEquals(a, TvRepositoryImpl.channelId(3, "http://x/1", "A"))
        assertFalse(a == TvRepositoryImpl.channelId(4, "http://x/1", "A"))
        assertTrue(a.startsWith("3:"))
        assertNotNull(a)
    }
}
