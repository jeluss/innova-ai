package com.innova.drive.core.network

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.common.retryWithBackoff
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Suspends until the call completes; cancels the HTTP call when the coroutine is cancelled. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
}

/**
 * Executes [request] and returns the body as text. Non-2xx → [HttpStatusException] (body discarded).
 * [maxBytes] guards against unexpectedly huge bodies.
 *
 * The body is read on [Dispatchers.IO]: callers include the media service and car screens, which run on
 * the main thread (reading a socket there throws NetworkOnMainThreadException or blocks the UI).
 */
suspend fun OkHttpClient.fetchText(request: Request, maxBytes: Long = 8L * 1024 * 1024): String = withContext(Dispatchers.IO) {
    newCall(request).await().use { response ->
        if (!response.isSuccessful) {
            throw HttpStatusException(response.code, response.header("Retry-After")?.trim()?.toLongOrNull())
        }
        val body = response.body ?: throw UnexpectedResponseException("empty body")
        val length = body.contentLength()
        if (length > maxBytes) throw UnexpectedResponseException("body too large: $length")
        body.source().use { source ->
            source.request(maxBytes + 1)
            if (source.buffer.size > maxBytes) throw UnexpectedResponseException("body too large")
            source.buffer.readUtf8()
        }
    }
}

/** Executes [request] and decodes a JSON body. Non-JSON bodies (HTML error pages) → [UnexpectedResponseException]. */
suspend fun <T> OkHttpClient.fetchJson(request: Request, json: Json, deserializer: DeserializationStrategy<T>): T {
    val text = fetchText(request)
    return withContext(Dispatchers.Default) { decodeJsonText(text, json, deserializer) }
}

internal fun <T> decodeJsonText(text: String, json: Json, deserializer: DeserializationStrategy<T>): T {
    val trimmed = text.trimStart()
    if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) {
        throw UnexpectedResponseException("expected JSON, got: " + trimmed.take(40).replace(Regex("\\s+"), " "))
    }
    return json.decodeFromString(deserializer, text)
}

/** Retries [block] on transient failures (I/O, 408/429/5xx) with exponential backoff + jitter. */
suspend fun <T> retryTransient(
    maxAttempts: Int = 3,
    backoff: Backoff = Backoff(baseDelayMs = 750, maxDelayMs = 8_000),
    block: suspend (attempt: Int) -> T,
): T = retryWithBackoff(maxAttempts = maxAttempts, backoff = backoff, shouldRetry = { it.isTransient() }, block = block)
