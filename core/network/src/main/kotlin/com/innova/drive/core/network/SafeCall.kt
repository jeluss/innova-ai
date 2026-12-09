package com.innova.drive.core.network

import com.innova.drive.core.model.AppError
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

/**
 * Non-2xx HTTP status from a raw OkHttp call. [retryAfterSeconds] comes from the `Retry-After` header.
 * The response body is never included (it may echo secrets back).
 */
class HttpStatusException(val code: Int, val retryAfterSeconds: Long? = null) :
    IOException("HTTP $code")

/**
 * The server answered, but not with the format we asked for (e.g. Overpass mirrors that return an HTML
 * error page with HTTP 200). Treated as a parse failure, and as transient (another mirror may work).
 */
class UnexpectedResponseException(detail: String) : IOException(detail)

/** Maps any network/parse exception to a typed [AppError]. Never swallows cancellation. */
fun Throwable.toAppError(): AppError = when (this) {
    is CancellationException -> throw this
    is HttpException -> httpCodeToError(code(), response()?.headers()?.get("Retry-After")?.toLongOrNull())
    is HttpStatusException -> httpCodeToError(code, retryAfterSeconds)
    is UnexpectedResponseException -> AppError.Parse(message ?: "unexpected response")
    is InterruptedIOException -> AppError.Timeout
    is UnknownHostException -> AppError.NoNetwork
    is IOException -> AppError.NoNetwork
    is SerializationException, is IllegalArgumentException -> AppError.Parse(message?.take(200) ?: javaClass.simpleName)
    else -> AppError.Unknown(javaClass.simpleName)
}

private fun httpCodeToError(code: Int, retryAfter: Long?): AppError = when (code) {
    404 -> AppError.NoData
    429 -> AppError.RateLimited(retryAfter)
    else -> AppError.Http(code)
}

/** Whether a failure is worth retrying with backoff. */
fun Throwable.isTransient(): Boolean = when (this) {
    is HttpException -> code() == 429 || code() >= 500
    is HttpStatusException -> code == 408 || code == 429 || code >= 500
    is UnexpectedResponseException -> true
    is IOException -> true
    else -> false
}
