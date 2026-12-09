package com.innova.drive.data.spotify.session

import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Exists only so that Android lets INNOVA Drive read the *media sessions* of other apps
 * (`MediaSessionManager.getActiveSessions(component)` requires an enabled notification listener).
 *
 * It does not read, store or forward notifications: [onNotificationPosted] is not overridden, nothing is logged.
 * The user enables it under Android Settings › "Bildirim erişimi" and can disable it there at any time.
 */
class MediaSessionListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        events.tryEmit(Unit)
    }

    override fun onListenerDisconnected() {
        events.tryEmit(Unit)
    }

    internal companion object {
        private val events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Fires when the system binds/unbinds the listener (access granted or revoked). */
        val connectionEvents: SharedFlow<Unit> = events.asSharedFlow()
    }
}
