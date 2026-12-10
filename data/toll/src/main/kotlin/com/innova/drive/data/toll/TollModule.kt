package com.innova.drive.data.toll

import android.content.Context
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.model.TollRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class TollModule {
    @Binds @Singleton abstract fun tollRepository(impl: TollRepositoryImpl): TollRepository

    companion object {
        const val ASSET = "toll_tariffs.json"

        @Provides
        fun asset(@ApplicationContext context: Context): TollAssetSource = TollAssetSource { context.assets.open(ASSET) }

        @Provides
        fun avrasya(okHttp: OkHttpClient, json: Json): AvrasyaClient = AvrasyaClient(okHttp, json)

        @Provides
        fun kgmIndex(okHttp: OkHttpClient): KgmTariffIndexClient = KgmTariffIndexClient(okHttp)

        @Provides @Singleton
        fun routeStore(@ApplicationContext context: Context, json: Json, @IoDispatcher io: CoroutineDispatcher): TollRouteStore =
            TollRouteStore(File(context.filesDir, "toll_routes.json"), json, io)
    }
}
