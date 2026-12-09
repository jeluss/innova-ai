package com.innova.drive.data.spotify

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.SpotifyConnectionState
import com.spotify.android.appremote.api.error.AuthenticationFailedException
import com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotify.android.appremote.api.error.OfflineModeException
import com.spotify.android.appremote.api.error.SpotifyConnectionTerminatedException
import com.spotify.android.appremote.api.error.SpotifyDisconnectedException
import com.spotify.android.appremote.api.error.UnsupportedFeatureVersionException
import com.spotify.android.appremote.api.error.UserNotAuthorizedException

/** Classification of App Remote failures into what the UI can act on. */
enum class SpotifyFailure(val state: SpotifyConnectionState, val reconnectable: Boolean, val appError: AppError) {
    /** Spotify app missing (or too old to expose App Remote). */
    NOT_INSTALLED(SpotifyConnectionState.SPOTIFY_NOT_INSTALLED, false, AppError.Unsupported("spotify_not_installed")),

    /** Not logged in, user declined, or client id / redirect URI / app fingerprint not registered for this client id. */
    AUTH_REQUIRED(SpotifyConnectionState.AUTH_REQUIRED, false, AppError.PermissionDenied("spotify_auth")),

    /** Spotify is in offline mode. */
    OFFLINE(SpotifyConnectionState.DISCONNECTED, true, AppError.NoNetwork),

    /** Connection to the Spotify app was lost (app killed, process restarted, ...). */
    DISCONNECTED(SpotifyConnectionState.DISCONNECTED, true, AppError.Unknown("spotify_disconnected")),

    /** Installed Spotify version does not support a required feature. */
    UNSUPPORTED_VERSION(SpotifyConnectionState.ERROR, false, AppError.Unsupported("spotify_version")),

    OTHER(SpotifyConnectionState.ERROR, false, AppError.Unknown("spotify_error")),
    ;

    companion object {
        fun classify(t: Throwable): SpotifyFailure = when (t) {
            is CouldNotFindSpotifyApp -> NOT_INSTALLED
            is NotLoggedInException, is UserNotAuthorizedException, is AuthenticationFailedException -> AUTH_REQUIRED
            is OfflineModeException -> OFFLINE
            is SpotifyDisconnectedException, is SpotifyConnectionTerminatedException -> DISCONNECTED
            is UnsupportedFeatureVersionException -> UNSUPPORTED_VERSION
            else -> OTHER
        }
    }
}
