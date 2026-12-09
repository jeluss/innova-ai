package com.innova.drive.data.tv.source

import android.content.Context
import android.net.Uri
import com.innova.drive.core.model.AppError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Failure while opening a remote/local source, already mapped to a user-presentable [AppError]. */
class SourceException(val error: AppError, cause: Throwable? = null) : IOException(error.toString(), cause)

/** Thrown by [LimitedInputStream] when a source exceeds its size limit. */
class SourceTooLargeException(val limitBytes: Long) : IOException("Source exceeds $limitBytes bytes")

/** An opened source. [baseUrl] is the final (post-redirect) http(s) URL, used to resolve relative entries. */
class OpenedSource(val stream: InputStream, val baseUrl: String?, val contentLength: Long?) : AutoCloseable {
    override fun close() = stream.close()
}

/** Opens playlist and EPG sources (http/https via OkHttp, content:// via ContentResolver). */
interface SourceFetcher {
    /** @throws SourceException with a mapped [AppError]. The caller must close the result. */
    suspend fun open(uri: String, maxBytes: Long): OpenedSource
}

@Singleton
class DefaultSourceFetcher @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
) : SourceFetcher {

    /** Long transfers (large lists over mobile data) need more than the default 45 s call timeout. */
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .callTimeout(180, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun open(uri: String, maxBytes: Long): OpenedSource {
        val scheme = uri.substringBefore(':', "").lowercase()
        return when (scheme) {
            "http", "https" -> openHttp(client, uri, maxBytes)
            "content" -> openContent(uri, maxBytes)
            else -> throw SourceException(AppError.Unsupported("unsupported_scheme:$scheme"))
        }
    }

    private fun openContent(uri: String, maxBytes: Long): OpenedSource {
        val stream = try {
            context.contentResolver.openInputStream(Uri.parse(uri))
        } catch (e: SecurityException) {
            throw SourceException(AppError.PermissionDenied(uri), e)
        } catch (e: java.io.FileNotFoundException) {
            throw SourceException(AppError.NoData, e)
        } ?: throw SourceException(AppError.NoData)
        return OpenedSource(LimitedInputStream(stream, maxBytes), baseUrl = null, contentLength = null)
    }

    companion object {
        /** Shared by tests (MockWebServer) and the production fetcher. */
        suspend fun openHttp(client: OkHttpClient, url: String, maxBytes: Long): OpenedSource {
            val request = try {
                Request.Builder().url(url).header("Accept", "*/*").build()
            } catch (e: IllegalArgumentException) {
                throw SourceException(AppError.Parse("invalid_url"), e)
            }
            val response = client.newCall(request).await()
            if (!response.isSuccessful) {
                val code = response.code
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                response.close()
                throw SourceException(
                    when (code) {
                        404, 410 -> AppError.NoData
                        429 -> AppError.RateLimited(retryAfter)
                        else -> AppError.Http(code)
                    },
                )
            }
            val body = response.body ?: run {
                response.close()
                throw SourceException(AppError.NoData)
            }
            val length = body.contentLength().takeIf { it >= 0 }
            if (length != null && length > maxBytes) {
                response.close()
                throw SourceException(AppError.Unsupported("source_too_large"))
            }
            return OpenedSource(LimitedInputStream(body.byteStream(), maxBytes), response.request.url.toString(), length)
        }

        private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { cancel() } }
            enqueue(object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) cont.resumeWith(Result.success(response)) else response.close()
                }

                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                }
            })
        }
    }
}

/** Stops reading with [SourceTooLargeException] once more than [limit] bytes were consumed. */
class LimitedInputStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    private var count = 0L

    override fun read(): Int {
        val b = super.read()
        if (b >= 0) add(1)
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        if (n > 0) add(n.toLong())
        return n
    }

    override fun skip(n: Long): Long {
        val s = super.skip(n)
        if (s > 0) add(s)
        return s
    }

    override fun markSupported(): Boolean = false

    private fun add(n: Long) {
        count += n
        if (count > limit) throw SourceTooLargeException(limit)
    }
}
