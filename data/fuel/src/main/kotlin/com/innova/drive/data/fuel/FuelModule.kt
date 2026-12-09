package com.innova.drive.data.fuel

import com.innova.drive.core.model.FuelRepository
import com.innova.drive.data.fuel.source.AytemizSource
import com.innova.drive.data.fuel.source.EpdkLpgSource
import com.innova.drive.data.fuel.source.EpdkPetrolSource
import com.innova.drive.data.fuel.source.FuelPriceSource
import com.innova.drive.data.fuel.source.PetrolOfisiSource
import com.innova.drive.data.fuel.source.ShellSource
import com.innova.drive.data.fuel.source.TpSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
abstract class FuelModule {
    @Binds @Singleton abstract fun fuelRepository(impl: FuelRepositoryImpl): FuelRepository

    companion object {
        /**
         * Verified price sources only (docs/API_RESEARCH.md §5). Order matters: distributors first, EPDK last.
         * Opet, BP and TotalEnergies have no verified distributor source; Opet/TotalEnergies get EPDK province prices.
         */
        @Provides @Singleton
        fun priceSources(okHttp: OkHttpClient, json: Json): List<@JvmSuppressWildcards FuelPriceSource> {
            // EPDK SOAP can be slow to answer; give it more time than the default client.
            val slow = okHttp.newBuilder().readTimeout(45, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
            return listOf(
                PetrolOfisiSource(okHttp),
                ShellSource(okHttp, json),
                TpSource(okHttp),
                AytemizSource(okHttp),
                EpdkPetrolSource(slow),
                EpdkLpgSource(slow),
            )
        }
    }
}
