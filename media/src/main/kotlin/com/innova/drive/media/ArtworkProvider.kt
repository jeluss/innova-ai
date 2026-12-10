package com.innova.drive.media

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.annotation.DrawableRes
import androidx.annotation.VisibleForTesting
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Station logos for Android Auto.
 *
 * Android Auto / AAOS only load media artwork from *local* URIs (`content://` or `android.resource://`), see
 * developer.android.com/training/cars/media/create-media-browser/media-artwork. Radio Browser favicons are https
 * URLs, so the browse tree hands out `content://<app>.innova.artwork/a/<key>` instead and this provider downloads,
 * downsizes and caches the image on first read.
 *
 * Security: the provider is exported (the Android Auto process must read it) but read-only, and it only fetches
 * URLs that the browse tree registered itself ([ArtworkUris.contentUriFor]); a key that was never registered is
 * a [FileNotFoundException]. Other apps can therefore not make INNOVA fetch arbitrary URLs.
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read-only")
        val ctx = context ?: throw FileNotFoundException("no context")
        val key = uri.lastPathSegment?.takeIf { ArtworkUris.isValidKey(it) } ?: throw FileNotFoundException("bad key")
        val file = ArtworkUris.ensureCached(ctx, key, fetcher(ctx)) ?: throw FileNotFoundException("no artwork")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun fetcher(ctx: Context): ArtworkFetcher = fetcherOverride ?: OkHttpArtworkFetcher(
        runCatching {
            EntryPointAccessors.fromApplication(ctx.applicationContext, ArtworkEntryPoint::class.java).okHttpClient()
        }.getOrElse { OkHttpClient() },
    )

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        @VisibleForTesting
        @Volatile
        var fetcherOverride: ArtworkFetcher? = null
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ArtworkEntryPoint {
    fun okHttpClient(): OkHttpClient
}

fun interface ArtworkFetcher {
    /** Raw image bytes or null (network error, too large, not http(s)). Called on a binder thread. */
    fun fetch(url: String): ByteArray?
}

internal class OkHttpArtworkFetcher(base: OkHttpClient) : ArtworkFetcher {
    private val client = base.newBuilder().callTimeout(ArtworkUris.FETCH_TIMEOUT_S, TimeUnit.SECONDS).build()

    override fun fetch(url: String): ByteArray? {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        return runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                if (body.contentLength() > ArtworkUris.MAX_DOWNLOAD_BYTES) return null
                val source = body.source()
                source.request(ArtworkUris.MAX_DOWNLOAD_BYTES + 1)
                if (source.buffer.size > ArtworkUris.MAX_DOWNLOAD_BYTES) return null
                source.buffer.readByteArray()
            }
        }.getOrNull()
    }
}

/** Mapping between remote artwork URLs and the local URIs Android Auto can load. */
object ArtworkUris {
    const val AUTHORITY_SUFFIX = ".innova.artwork"
    const val MAX_DOWNLOAD_BYTES = 1_024L * 1_024L
    const val FETCH_TIMEOUT_S = 10L
    const val DEFAULT_SIZE_PX = 512
    private const val MIN_SIZE_PX = 128
    private const val MAX_SIZE_PX = 1_024
    private const val PREFS = "innova_artwork_registry"
    private const val MAX_REGISTERED = 1_000
    private const val MAX_CACHED_FILES = 600
    private val MAX_AGE_MS = TimeUnit.DAYS.toMillis(30)
    private val KEY = Regex("^[0-9a-f]{32}$")

    private val known = ConcurrentHashMap<String, String>()
    private val locks = ConcurrentHashMap<String, Any>()

    /** Size hint from the host (`MediaConstants.EXTRAS_KEY_MEDIA_ART_SIZE_PIXELS`), clamped. */
    @Volatile
    var preferredSizePx: Int = DEFAULT_SIZE_PX
        private set

    fun onArtSizeHint(px: Int) {
        if (px > 0) preferredSizePx = px.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
    }

    fun authority(context: Context): String = context.packageName + AUTHORITY_SUFFIX

    fun isValidKey(key: String): Boolean = KEY.matches(key)

    fun keyFor(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    /**
     * Local URI for an artwork URL: http(s) → registered `content://` URI served by [ArtworkProvider];
     * `content://` and `android.resource://` are returned unchanged; anything else → null.
     */
    fun contentUriFor(context: Context, url: String?): Uri? {
        if (url.isNullOrBlank()) return null
        val uri = Uri.parse(url.trim())
        return when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_ANDROID_RESOURCE -> uri
            "http", "https" -> {
                val key = keyFor(uri.toString())
                register(context, key, uri.toString())
                Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(authority(context)).appendPath("a").appendPath(key).build()
            }
            else -> null
        }
    }

    /** `android.resource://` URI of a drawable (tab icons; vector drawables are allowed by AA). */
    fun resourceUri(context: Context, @DrawableRes res: Int): Uri {
        val r = context.resources
        return Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(r.getResourcePackageName(res))
            .appendPath(r.getResourceTypeName(res))
            .appendPath(r.getResourceEntryName(res))
            .build()
    }

    fun urlFor(context: Context, key: String): String? =
        known[key] ?: prefs(context).getString(key, null)?.also { known[key] = it }

    private fun register(context: Context, key: String, url: String) {
        if (known.put(key, url) == url) return
        val prefs = prefs(context)
        if (prefs.getString(key, null) == url) return
        val editor = prefs.edit()
        if (prefs.all.size >= MAX_REGISTERED) editor.clear() // rebuilt as lists are browsed again
        editor.putString(key, url).apply()
    }

    /** Cached PNG for [key], downloading it once if needed; null if unknown, unreachable or not an image. */
    fun ensureCached(context: Context, key: String, fetcher: ArtworkFetcher): File? {
        val file = File(cacheDir(context), "$key.png")
        synchronized(locks.getOrPut(key) { Any() }) {
            if (file.isFile && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS) return file
            val url = urlFor(context, key) ?: return file.takeIf { it.isFile } // never fetch unregistered keys
            val bytes = fetcher.fetch(url) ?: return file.takeIf { it.isFile }
            val png = normalize(bytes, preferredSizePx) ?: return null
            val tmp = File(file.parentFile, "$key.tmp")
            FileOutputStream(tmp).use { it.write(png) }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return null
            }
            trim(file.parentFile!!)
            return file
        }
    }

    /** Decodes any Android-supported image (PNG, JPEG, WebP, GIF, ICO, …), downsizes it to [maxPx] and re-encodes as PNG. */
    fun normalize(bytes: ByteArray, maxPx: Int): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = minOf(1f, maxPx.toFloat() / maxOf(decoded.width, decoded.height))
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true)
        } else {
            decoded
        }
        return java.io.ByteArrayOutputStream().use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
            out.toByteArray()
        }
    }

    private fun trim(dir: File) {
        val files = dir.listFiles { f -> f.name.endsWith(".png") } ?: return
        if (files.size <= MAX_CACHED_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_CACHED_FILES / 2).forEach { it.delete() }
    }

    private fun cacheDir(context: Context): File = File(context.cacheDir, "innova_artwork").apply { mkdirs() }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @VisibleForTesting
    fun resetForTest(context: Context) {
        known.clear()
        prefs(context).edit().clear().commit()
        cacheDir(context).deleteRecursively()
        preferredSizePx = DEFAULT_SIZE_PX
    }
}
