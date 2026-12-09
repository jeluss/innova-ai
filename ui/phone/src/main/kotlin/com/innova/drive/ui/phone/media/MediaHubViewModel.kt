package com.innova.drive.ui.phone.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.core.model.SpotifyPlayerState
import com.innova.drive.ui.phone.common.ActionState
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.safeRun
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MediaHubUiState(
    val spotifyConnection: SpotifyConnectionState = SpotifyConnectionState.NOT_CONFIGURED,
    val spotifyPlayer: SpotifyPlayerState? = null,
    val spotifyConnect: ActionState = ActionState.Idle,
    val videoAllowed: Boolean = true,
    /** Keyless mode: access to other apps' media sessions ("Bildirim erişimi"). Null until known. */
    val externalAccess: MediaSessionAccess? = null,
    /** Keyless mode: what Spotify (or another music app) reports as playing. */
    val externalPlayback: ExternalPlayback? = null,
)

/**
 * Medya tab: keyless music control through system media sessions (default), the optional Spotify App Remote
 * (only when the user stored a client id) and the phone video safety gate.
 */
@HiltViewModel
class MediaHubViewModel @Inject constructor(
    private val spotify: SpotifyController,
    safety: SafetyController,
    private val external: ExternalMediaController,
) : ViewModel() {

    private val ui = MutableStateFlow(MediaHubUiState())

    val state: StateFlow<MediaHubUiState> = combine(
        ui,
        spotify.connectionState.catch { emit(SpotifyConnectionState.ERROR) },
        spotify.playerState.catch { emit(null) },
        safety.state,
        combine(external.access.catch { emit(MediaSessionAccess.NOT_GRANTED) }, external.nowPlaying.catch { emit(null) }) { a, n -> a to n },
    ) { u, c, p, s, (access, now) ->
        u.copy(
            spotifyConnection = c,
            spotifyPlayer = p,
            videoAllowed = s.videoAllowedOn(DisplayTarget.PHONE),
            externalAccess = access,
            externalPlayback = now,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaHubUiState())

    /** Flattened component for the "Bildirim erişimi" deep link. */
    val listenerComponent: String? get() = external.listenerComponent

    /** Call when the screen resumes (the user may come back from system settings). */
    fun refreshExternalAccess() = external.refreshAccess()

    fun externalPlayPause() = launchSafe { external.playPause() }
    fun externalNext() = launchSafe { external.skipNext() }
    fun externalPrevious() = launchSafe { external.skipPrevious() }

    suspend fun externalArtwork(): ByteArray? = runCatching { external.artwork() }.getOrNull()

    fun connectSpotify() {
        if (ui.value.spotifyConnect == ActionState.Running) return
        ui.update { it.copy(spotifyConnect = ActionState.Running) }
        viewModelScope.launch {
            val r = safeCall { spotify.connect() }
            ui.update { it.copy(spotifyConnect = if (r is DataResult.Error) ActionState.Failed(r.error) else ActionState.Done) }
        }
    }

    fun spotifyPlayPause() = launchSafe {
        if (state.value.spotifyPlayer?.isPaused == false) spotify.pause() else spotify.resume()
    }
    fun spotifyNext() = launchSafe { spotify.skipNext() }
    fun spotifyPrevious() = launchSafe { spotify.skipPrevious() }

    private fun launchSafe(block: suspend () -> Unit) {
        viewModelScope.launch { safeRun(block) }
    }
}
