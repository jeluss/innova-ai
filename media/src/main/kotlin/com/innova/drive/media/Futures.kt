package com.innova.drive.media

import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.ExecutionException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** Runs [block] in [this] scope and exposes the result as a Guava future (Media3 callback API). */
internal fun <T> CoroutineScope.listenableFuture(block: suspend CoroutineScope.() -> T): ListenableFuture<T> {
    val future = SettableFuture.create<T>()
    val job = launch {
        try {
            future.set(block())
        } catch (c: CancellationException) {
            future.cancel(false)
            throw c
        } catch (t: Throwable) {
            future.setException(t)
        }
    }
    future.addListener({ if (future.isCancelled) job.cancel() }, MoreExecutors.directExecutor())
    return future
}

/** Suspends until the future completes. Cancelling the coroutine cancels the future. */
suspend fun <T> ListenableFuture<T>.awaitResult(): T {
    if (isDone) return unwrap { get() }
    return suspendCancellableCoroutine { cont ->
        addListener({
            if (isCancelled) {
                cont.cancel()
            } else {
                try {
                    cont.resume(unwrap { get() })
                } catch (t: Throwable) {
                    cont.resumeWithException(t)
                }
            }
        }, MoreExecutors.directExecutor())
        cont.invokeOnCancellation { cancel(false) }
    }
}

private inline fun <T> unwrap(get: () -> T): T = try {
    get()
} catch (e: ExecutionException) {
    throw e.cause ?: e
}
