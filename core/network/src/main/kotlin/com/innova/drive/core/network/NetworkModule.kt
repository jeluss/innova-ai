package com.innova.drive.core.network

import android.content.Context
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimConfig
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
import okhttp3.ConnectionPool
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
        // One shared pool: keep-alive connections to the ~10 hosts we use are reused (no TLS handshake per request).
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        // Fail fast and fall back to the cache instead of leaving a screen on a spinner for half a minute.
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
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
        // Queries carry [timeout:10..15]; each instance attempt is capped by OverpassConfig.attemptTimeoutMs and slow
        // instances are hedged, so the socket timeouts are only a backstop.
        okHttp.newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build(),
        json,
        OverpassConfig.DEFAULT,
    )

    @Provides @Singleton
    fun nominatimClient(@ApplicationContext context: Context, okHttp: OkHttpClient, json: Json, time: TimeSource, cache: CacheStore): NominatimClient = NominatimClient(
        okHttp.newBuilder().readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build(),
        json,
        time,
        NominatimConfig(userAgent = "INNOVA-Drive/${appVersion(context)} (Android)"),
        cache = cache,
    )

    /** versionName only (no device or user data) for the identifying User-Agent the OSMF policy asks for. */
    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0"

    @Provides
    fun reverseGeocoder(client: NominatimClient): ReverseGeocoder = client
}
