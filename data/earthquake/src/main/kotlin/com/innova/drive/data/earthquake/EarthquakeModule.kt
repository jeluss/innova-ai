package com.innova.drive.data.earthquake

import com.innova.drive.core.model.EarthquakeAlertPoller
import com.innova.drive.core.model.EarthquakeRepository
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
abstract class EarthquakeModule {
    @Binds @Singleton abstract fun earthquakeRepository(impl: EarthquakeRepositoryImpl): EarthquakeRepository

    @Binds @Singleton abstract fun earthquakeAlertPoller(impl: EarthquakeAlertPollerImpl): EarthquakeAlertPoller

    companion object {
        @Provides @Singleton
        fun afadClient(okHttp: OkHttpClient, json: Json): AfadClient = AfadClient(okHttp, json)

        @Provides @Singleton
        fun kandilliClient(okHttp: OkHttpClient): KandilliClient = KandilliClient(okHttp)

        @Provides
        fun sourcesConfig(): EarthquakeSourcesConfig = EarthquakeSourcesConfig()
    }
}
