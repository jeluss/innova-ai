package com.innova.drive.data.youtube.di

import android.content.Context
import androidx.room.Room
import com.innova.drive.core.model.YouTubeRepository
import com.innova.drive.data.youtube.AndroidKeyRestrictionInterceptor
import com.innova.drive.data.youtube.YouTubeRepositoryImpl
import com.innova.drive.data.youtube.api.YouTubeApi
import com.innova.drive.data.youtube.db.YouTubeDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@Module
@InstallIn(SingletonComponent::class)
abstract class YouTubeModule {
    @Binds @Singleton
    abstract fun bindYouTubeRepository(impl: YouTubeRepositoryImpl): YouTubeRepository
}

@Module
@InstallIn(SingletonComponent::class)
object YouTubeProvidersModule {
    @Provides @Singleton
    fun youTubeApi(@ApplicationContext context: Context, okHttpClient: OkHttpClient, json: Json): YouTubeApi =
        Retrofit.Builder()
            .baseUrl(YouTubeApi.BASE_URL)
            // The shared client's logger redacts `key=`; the API key is never logged here either.
            // The API key travels as `?key=`: no HTTP disk cache, otherwise OkHttp would store the full URL
            // (key included) in plain text under cacheDir, bypassing SecretStore.
            .client(
                okHttpClient.newBuilder()
                    .cache(null)
                    .addInterceptor(AndroidKeyRestrictionInterceptor.forContext(context))
                    .build(),
            )
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(YouTubeApi::class.java)

    @Provides @Singleton
    fun youTubeDatabase(@ApplicationContext context: Context): YouTubeDatabase =
        Room.databaseBuilder(context, YouTubeDatabase::class.java, YouTubeDatabase.NAME).build()
}
