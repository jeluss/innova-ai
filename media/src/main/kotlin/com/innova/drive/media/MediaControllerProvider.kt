package com.innova.drive.media

import android.content.ComponentName
import android.content.Context
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Connects UI modules (phone UI, `:ui:car`) to [InnovaMediaService]. Returns a shared
 * [MediaBrowser] (a `MediaController` that can also browse the library). Re-connects
 * transparently if the previous connection was lost. Must not be used from the service itself.
 *
 * ```
 * val controller = provider.get()   // suspend, main-safe
 * controller.play()
 * ```
 */
@Singleton
class MediaControllerProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private var browser: MediaBrowser? = null

    /** Connected browser; connecting starts the service if needed. Throws if the connection is rejected. */
    suspend fun get(): MediaBrowser = mutex.withLock {
        browser?.takeIf { it.isConnected }?.let { return@withLock it }
        withContext(Dispatchers.Main.immediate) {
            browser?.release()
            val token = SessionToken(context, ComponentName(context, InnovaMediaService::class.java))
            MediaBrowser.Builder(context, token).buildAsync().awaitResult().also { browser = it }
        }
    }

    /** Releases the shared connection (e.g. when the phone UI process goes to background for good). */
    suspend fun release() = mutex.withLock {
        withContext(Dispatchers.Main.immediate) {
            browser?.release()
            browser = null
        }
    }
}
