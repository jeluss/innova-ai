package com.innova.drive.data.traffic

import com.innova.drive.core.model.TrafficRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class TrafficModule {
    @Binds @Singleton abstract fun trafficRepository(impl: TrafficRepositoryImpl): TrafficRepository

    companion object {
        /** No HTTP disk cache: request URLs carry the user's key and must not be persisted by OkHttp. */
        @Provides @Singleton
        fun tomTomClient(okHttp: OkHttpClient, json: Json): TomTomTrafficClient =
            TomTomTrafficClient(okHttp.newBuilder().cache(null).build(), json)
    }
}
