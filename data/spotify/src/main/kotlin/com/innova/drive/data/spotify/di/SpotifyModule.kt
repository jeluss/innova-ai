package com.innova.drive.data.spotify.di

import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.SpotifyController
import com.innova.drive.data.spotify.session.SystemMediaSessions
import com.innova.drive.data.spotify.SdkSpotifyRemote
import com.innova.drive.data.spotify.SpotifyControllerImpl
import com.innova.drive.data.spotify.SpotifyRemote
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SpotifyModule {
    @Binds @Singleton
    abstract fun bindSpotifyController(impl: SpotifyControllerImpl): SpotifyController

    @Binds
    abstract fun bindSpotifyRemote(impl: SdkSpotifyRemote): SpotifyRemote

    /** Keyless control of any music app's media session (no client id). */
    @Binds @Singleton
    abstract fun bindExternalMediaController(impl: SystemMediaSessions): ExternalMediaController
}
