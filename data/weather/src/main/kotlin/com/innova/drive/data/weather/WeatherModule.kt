package com.innova.drive.data.weather

import com.innova.drive.core.model.WeatherRepository
import com.innova.drive.core.network.Prefetcher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class WeatherModule {
    @Binds @Singleton abstract fun weatherRepository(impl: WeatherRepositoryImpl): WeatherRepository

    @Binds @IntoSet abstract fun weatherPrefetcher(impl: WeatherRepositoryImpl): Prefetcher

    companion object {
        @Provides @Singleton
        fun openMeteoClient(okHttp: OkHttpClient, json: Json): OpenMeteoClient = OpenMeteoClient(okHttp, json)
    }
}
