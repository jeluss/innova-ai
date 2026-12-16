package com.innova.drive.data.traffic

import android.content.Context
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.common.TomTomMapHttp
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.innova.drive.data.traffic.search.YandexGeocoderClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class TrafficModule {
    @Binds @Singleton abstract fun trafficRepository(impl: TrafficRepositoryImpl): TrafficRepository
    @Binds @Singleton abstract fun navigationRepository(impl: NavigationRepositoryImpl): NavigationRepository
    @Binds @Singleton abstract fun placeSearch(impl: com.innova.drive.data.traffic.search.CompositePlaceSearchRepository): com.innova.drive.core.model.PlaceSearchRepository

    companion object {
        /** No HTTP disk cache: request URLs carry the user's key and must not be persisted by OkHttp. */
        @Provides @Singleton
        fun tomTomClient(okHttp: OkHttpClient, json: Json): TomTomTrafficClient =
            TomTomTrafficClient(okHttp.newBuilder().cache(null).build(), json)

        @Provides @Singleton
        fun tomTomRoutingClient(okHttp: OkHttpClient, json: Json): TomTomRoutingClient =
            TomTomRoutingClient(okHttp.newBuilder().cache(null).build(), json)

        /** Search sends the key as a query parameter: no HTTP disk cache on this client. */
        @Provides @Singleton
        fun tomTomSearchClient(okHttp: OkHttpClient, json: Json): TomTomSearchClient =
            TomTomSearchClient(okHttp.newBuilder().cache(null).build(), json)

        /** Yandex Geocoder takes the user's key as a query parameter: no HTTP disk cache on this client either. */
        @Provides @Singleton
        fun yandexGeocoderClient(okHttp: OkHttpClient, json: Json): YandexGeocoderClient =
            YandexGeocoderClient(okHttp.newBuilder().cache(null).readTimeout(8, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build(), json)

        @Provides @Singleton
        fun tomTomQuota(@ApplicationContext context: Context, json: Json, time: TimeSource): TomTomQuota =
            TomTomQuota(File(context.filesDir, TomTomQuota.FILE_NAME), json, time)

        @Provides @Singleton
        fun tomTomMapInterceptor(secrets: SecretStore, quota: TomTomQuota): TomTomMapInterceptor = TomTomMapInterceptor(secrets, quota)

        /** In-app map (MapLibre): key header + monthly tile budget; MapLibre's own tile cache stays on. */
        @Provides @Singleton @TomTomMapHttp
        fun tomTomMapHttp(okHttp: OkHttpClient, interceptor: TomTomMapInterceptor): OkHttpClient =
            okHttp.newBuilder().cache(null).addInterceptor(interceptor).build()

        /** Ev / İş places for the keyless traffic shortcuts (app-private file, not the network cache). */
        @Provides @Singleton
        fun favoriteLocations(
            @ApplicationContext context: Context,
            json: Json,
            @IoDispatcher io: CoroutineDispatcher,
        ): FavoriteLocationRepository =
            FavoriteLocationStore(File(context.filesDir, FavoriteLocationStore.FILE_NAME), json, io)
    }
}
