package com.innova.drive.ui.phone.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.ui.phone.common.safeRun
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Other apps' media session for the home "Şu an çalıyor" card. [access] is null until known. */
data class ExternalNowPlaying(
    val access: MediaSessionAccess? = null,
    val playback: ExternalPlayback? = null,
)

/**
 * Keyless "now playing" of Spotify (or any other player) through the system media session, for the home screen.
 * Every value comes from the other app's session; controls go to it.
 */
@HiltViewModel
class ExternalNowPlayingViewModel @Inject constructor(
    private val external: ExternalMediaController,
) : ViewModel() {

    val state: StateFlow<ExternalNowPlaying> = combine(
        external.access.catch { emit(MediaSessionAccess.NOT_GRANTED) },
        external.nowPlaying.catch { emit(null) },
    ) { access, playback -> ExternalNowPlaying(access, playback) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExternalNowPlaying())

    /** Flattened component for the "Bildirim erişimi" deep link. */
    val listenerComponent: String? get() = external.listenerComponent

    /** Call on resume: the user may come back from system settings. */
    fun refreshAccess() = external.refreshAccess()

    fun playPause() = launchSafe { external.playPause() }
    fun next() = launchSafe { external.skipNext() }
    fun previous() = launchSafe { external.skipPrevious() }

    suspend fun artwork(): ByteArray? = runCatching { external.artwork() }.getOrNull()

    private fun launchSafe(block: suspend () -> Unit) {
        viewModelScope.launch { safeRun(block) }
    }
}
