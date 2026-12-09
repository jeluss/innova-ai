package com.innova.drive.core.network

import android.content.Context
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.ReverseGeocoder
import com.innova.drive.core.network.overpass.OverpassClient
import com.innova.drive.core.network.overpass.OverpassConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /** Identifies the client to free public APIs (Radio Browser, Overpass, Open-Meteo ask for this). No personal data. */
    const val USER_AGENT = "INNOVA-Drive/1.0 (Android; personal car media app)"

    @Provides @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Provides @Singleton
    fun okHttp(@ApplicationContext context: Context): OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "http"), 50L * 1024 * 1024))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            val req = chain.request()
            val builder = req.newBuilder()
            if (req.header("User-Agent") == null) builder.header("User-Agent", USER_AGENT)
            chain.proceed(builder.build())
        }
        .addInterceptor(RedactingLoggingInterceptor.create())
        .build()

    /** File-backed "last good result" cache shared by all data repositories (no secrets stored). */
    @Provides @Singleton
    fun cacheStore(@ApplicationContext context: Context, json: Json, @IoDispatcher io: CoroutineDispatcher): CacheStore =
        CacheStore(File(context.filesDir, "innova-data-cache"), json, io)

    @Provides @Singleton
    fun overpassClient(okHttp: OkHttpClient, json: Json): OverpassClient = OverpassClient(
        // Overpass queries carry [timeout:25]; give the server a little longer than that.
        okHttp.newBuilder().readTimeout(35, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build(),
        json,
        OverpassConfig.DEFAULT,
    )

    @Provides @Singleton
    fun nominatimClient(okHttp: OkHttpClient, json: Json, time: TimeSource): NominatimClient = NominatimClient(okHttp, json, time)

    @Provides
    fun reverseGeocoder(client: NominatimClient): ReverseGeocoder = client
}
