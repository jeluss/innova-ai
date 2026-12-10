package com.innova.drive.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.session.CommandButton
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.innova.drive.core.model.RadioCategory
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaCompatHelpersTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() = ArtworkUris.resetForTest(context)

    @After
    fun tearDown() {
        ArtworkProvider.fetcherOverride = null
    }

    // ---------------------------------------------------------------- voice

    @Test
    fun foldIsTurkishAware() {
        assertEquals("kral fm", VoiceQuery.fold("KRAL-FM"))
        assertEquals("istanbul sarki", VoiceQuery.fold("İSTANBUL Şarkı"))
        assertEquals("power turku", VoiceQuery.fold("Power Türk'ü"))
    }

    @Test
    fun cleanRemovesFillerWordsOnly() {
        assertEquals("kral fm", VoiceQuery.clean("Kral FM radyosunu aç"))
        assertEquals("eksen", VoiceQuery.clean("Radyo Eksen"))
        assertEquals("", VoiceQuery.clean("radyo aç"))
        assertEquals("number one fm", VoiceQuery.clean("play Number One FM on INNOVA Drive"))
    }

    @Test
    fun genreWords() {
        assertEquals(RadioCategory.NEWS, VoiceQuery.categoryFor("haber radyosu aç"))
        assertEquals(RadioCategory.JAZZ, VoiceQuery.categoryFor("Caz"))
        assertNull(VoiceQuery.categoryFor("Kral FM"))
    }

    @Test
    fun bestMatchExactCompactAndContains() {
        val list = listOf(station("1", "Kral FM"), station("2", "Radyo Eksen"), station("3", "Joy Türk"))
        assertEquals("1", VoiceQuery.bestMatch("kral fm", list)!!.id)
        assertEquals("1", VoiceQuery.bestMatch("kralfm", list)!!.id)
        assertEquals("2", VoiceQuery.bestMatch("eksen radyosunu aç", list)!!.id)
        assertEquals("3", VoiceQuery.bestMatch("joy turk", list)!!.id)
        assertNull(VoiceQuery.bestMatch("xy", list))
        assertNull(VoiceQuery.bestMatch("", list))
    }

    // ---------------------------------------------------------------- ICY

    @Test
    fun icySanitize() {
        assertEquals("Tarkan - Şımarık", IcyTitles.sanitize("  Tarkan   -  Şımarık ", "Kral FM"))
        assertEquals("Barış Manço - Gülpembe", IcyTitles.sanitize("Barýþ Manço - Gülpembe", null)) // Windows-1254 mojibake
        assertNull(IcyTitles.sanitize(" - ", null))
        assertNull(IcyTitles.sanitize("", null))
        assertNull(IcyTitles.sanitize("Unknown", null))
        assertNull(IcyTitles.sanitize("KRAL FM", "Kral FM")) // only repeats the station name
        val long = IcyTitles.sanitize("a".repeat(300), null)!!
        assertEquals(IcyTitles.MAX_LENGTH, long.length)
        assertTrue(long.endsWith("…"))
    }

    // ---------------------------------------------------------------- playlist links

    @Test
    fun playlistParsing() {
        assertEquals(StreamUrlResolver.Kind.PLS, StreamUrlResolver.playlistKind(Uri.parse("http://x.test/listen.pls")))
        assertEquals(StreamUrlResolver.Kind.M3U, StreamUrlResolver.playlistKind(Uri.parse("https://x.test/a.M3U")))
        assertNull(StreamUrlResolver.playlistKind(Uri.parse("https://x.test/stream.mp3")))
        assertNull(StreamUrlResolver.playlistKind(Uri.parse("https://x.test/live.m3u8")))
        assertEquals(
            "http://s1.test:8000/live",
            StreamUrlResolver.parsePls("[playlist]\nNumberOfEntries=2\nFile2=http://s2.test/x\nFile1=http://s1.test:8000/live\nTitle1=Foo\n"),
        )
        assertEquals("https://s.test/a.aac", StreamUrlResolver.parseM3u("#EXTM3U\n#EXTINF:-1,Radio\n\nhttps://s.test/a.aac\n"))
        assertNull(StreamUrlResolver.parseM3u("#EXTM3U\nfile.mp3\n"))
    }

    @Test
    fun resolverReplacesPlsAndMarksHlsM3u() = runTest {
        val bodies = mapOf(
            "http://x.test/listen.pls" to "[playlist]\nFile1=https://stream.test/live",
            "https://x.test/hls.m3u" to "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-STREAM-INF:BANDWIDTH=1\nchunk.m3u8",
        )
        val resolver = StreamUrlResolver { bodies[it] }
        val pls = resolver.resolve(MediaItem.Builder().setMediaId("radio:station:a").setUri("http://x.test/listen.pls").build())
        assertEquals("https://stream.test/live", pls.localConfiguration!!.uri.toString())
        val hls = resolver.resolve(MediaItem.Builder().setMediaId("radio:station:b").setUri("https://x.test/hls.m3u").build())
        assertEquals("https://x.test/hls.m3u", hls.localConfiguration!!.uri.toString())
        assertEquals(MimeTypes.APPLICATION_M3U8, hls.localConfiguration!!.mimeType)
        // Unreachable playlist: item unchanged (the player reports the error with retries).
        val gone = MediaItem.Builder().setMediaId("radio:station:c").setUri("http://x.test/gone.pls").build()
        assertEquals(gone, resolver.resolve(gone))
    }

    // ---------------------------------------------------------------- favourite button

    @Test
    fun favouriteButtonOnlyForStations() {
        assertTrue(FavoriteAction.buttons(context, isStation = false, isFavorite = false).isEmpty())
        val add = FavoriteAction.buttons(context, isStation = true, isFavorite = false).single()
        assertEquals(CommandButton.ICON_HEART_UNFILLED, add.icon)
        assertEquals("Favorilere ekle", add.displayName.toString())
        assertEquals(FavoriteAction.ACTION, add.sessionCommand!!.customAction)
        val remove = FavoriteAction.buttons(context, isStation = true, isFavorite = true).single()
        assertEquals(CommandButton.ICON_HEART_FILLED, remove.icon)
        assertEquals("Favorilerden çıkar", remove.displayName.toString())
    }

    // ---------------------------------------------------------------- artwork provider

    private fun png(size: Int): ByteArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun provider(): ArtworkProvider =
        Robolectric.buildContentProvider(ArtworkProvider::class.java).create(ArtworkUris.authority(context)).get()

    @Test
    fun remoteArtworkIsServedDownsizedThroughContentUri() {
        val fetched = mutableListOf<String>()
        ArtworkProvider.fetcherOverride = ArtworkFetcher { url -> fetched += url; png(1_000) }
        val uri = ArtworkUris.contentUriFor(context, "https://img.example.test/logo.png")!!
        assertEquals("content", uri.scheme)
        val p = provider()
        p.openFile(uri, "r").use { pfd ->
            val bmp = BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor)
            assertNotNull(bmp)
            assertEquals(ArtworkUris.DEFAULT_SIZE_PX, bmp.width)
        }
        p.openFile(uri, "r").close()
        assertEquals("downloaded once, then cached", listOf("https://img.example.test/logo.png"), fetched)
    }

    @Test
    fun unregisteredKeysAndWritesAreRejected() {
        ArtworkProvider.fetcherOverride = ArtworkFetcher { fail("must not fetch"); null }
        val p = provider()
        val unknown = Uri.parse("content://${ArtworkUris.authority(context)}/a/${"0".repeat(32)}")
        try {
            p.openFile(unknown, "r")
            fail("unknown key must not resolve")
        } catch (expected: FileNotFoundException) {
        }
        try {
            p.openFile(Uri.parse("content://${ArtworkUris.authority(context)}/a/..%2Fetc"), "r")
            fail("bad key")
        } catch (expected: FileNotFoundException) {
        }
        val registered = ArtworkUris.contentUriFor(context, "https://img.example.test/x.png")!!
        try {
            p.openFile(registered, "w")
            fail("read-only")
        } catch (expected: SecurityException) {
        }
    }

    @Test
    fun notAnImageIsNotCached() {
        ArtworkProvider.fetcherOverride = ArtworkFetcher { "<html>".toByteArray() }
        val uri = ArtworkUris.contentUriFor(context, "https://img.example.test/notimage")!!
        try {
            provider().openFile(uri, "r")
            fail("html is not artwork")
        } catch (expected: FileNotFoundException) {
        }
    }

    @Test
    fun localAndResourceUrisPassThroughOthersAreDropped() {
        assertEquals("content://media/x", ArtworkUris.contentUriFor(context, "content://media/x").toString())
        assertNull(ArtworkUris.contentUriFor(context, "file:///sdcard/a.png"))
        assertNull(ArtworkUris.contentUriFor(context, " "))
        val res = ArtworkUris.resourceUri(context, R.drawable.ic_media_tab_radio)
        assertEquals("android.resource", res.scheme)
        assertTrue(res.toString().endsWith("/drawable/ic_media_tab_radio"))
        ArtworkUris.onArtSizeHint(64)
        assertEquals(128, ArtworkUris.preferredSizePx)
        ArtworkUris.onArtSizeHint(5_000)
        assertEquals(1_024, ArtworkUris.preferredSizePx)
    }
}
