package com.innova.drive.ui.car.playback

import com.innova.drive.core.model.ExternalPlayback

/** What a Home "now playing" surface (car hero, phone "Şu an çalıyor") shows. */
sealed interface HomeMediaSource {
    /** INNOVA's own media session (radio, local music). */
    data class Own(val state: PlaybackUiState) : HomeMediaSource

    /** Another app's media session (Spotify or any other player), read through notification access. */
    data class External(val playback: ExternalPlayback) : HomeMediaSource

    data object Idle : HomeMediaSource
}

/**
 * Picks the Home media source. Pure, shared by car and phone:
 * 1. our own session while it is actually playing (or buffering),
 * 2. another app's session while it is playing,
 * 3. our own paused item,
 * 4. another app's paused session,
 * 5. nothing.
 */
fun homeMediaSource(own: PlaybackUiState, external: ExternalPlayback?): HomeMediaSource = when {
    own.hasMedia && (own.isPlaying || own.isBuffering) -> HomeMediaSource.Own(own)
    external != null && external.isPlaying -> HomeMediaSource.External(external)
    own.hasMedia -> HomeMediaSource.Own(own)
    external != null -> HomeMediaSource.External(external)
    else -> HomeMediaSource.Idle
}
