package com.innova.drive.ui.phone.media

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.DisplayTarget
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
)

/** Medya tab: Spotify App Remote status/controls and the phone video safety gate. */
@HiltViewModel
class MediaHubViewModel @Inject constructor(
    private val spotify: SpotifyController,
    safety: SafetyController,
) : ViewModel() {

    private val ui = MutableStateFlow(MediaHubUiState())

    val state: StateFlow<MediaHubUiState> = combine(
        ui,
        spotify.connectionState.catch { emit(SpotifyConnectionState.ERROR) },
        spotify.playerState.catch { emit(null) },
        safety.state,
    ) { u, c, p, s -> u.copy(spotifyConnection = c, spotifyPlayer = p, videoAllowed = s.videoAllowedOn(DisplayTarget.PHONE)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaHubUiState())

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
