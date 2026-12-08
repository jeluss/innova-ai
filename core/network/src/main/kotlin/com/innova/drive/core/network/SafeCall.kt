package com.innova.drive.core.network

import com.innova.drive.core.model.AppError
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

/** Maps any network/parse exception to a typed [AppError]. Never swallows cancellation. */
fun Throwable.toAppError(): AppError = when (this) {
    is CancellationException -> throw this
    is HttpException -> when (code()) {
        401, 403 -> AppError.Http(code())
        404 -> AppError.NoData
        429 -> AppError.RateLimited(response()?.headers()?.get("Retry-After")?.toLongOrNull())
        else -> AppError.Http(code())
    }
    is InterruptedIOException -> AppError.Timeout
    is UnknownHostException -> AppError.NoNetwork
    is IOException -> AppError.NoNetwork
    is SerializationException, is IllegalArgumentException -> AppError.Parse(message ?: javaClass.simpleName)
    else -> AppError.Unknown(javaClass.simpleName)
}

/** Whether a failure is worth retrying with backoff. */
fun Throwable.isTransient(): Boolean = when (this) {
    is HttpException -> code() == 429 || code() >= 500
    is IOException -> true
    else -> false
}
