package com.innova.drive.data.pharmacy

import com.innova.drive.core.model.PharmacyRepository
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

/** Add a province by contributing another verified [OnDutySource] into the set (see docs/API_RESEARCH.md §10). */
@Module
@InstallIn(SingletonComponent::class)
abstract class PharmacyModule {
    @Binds @Singleton abstract fun pharmacyRepository(impl: PharmacyRepositoryImpl): PharmacyRepository

    @Binds @IntoSet abstract fun pharmacyPrefetcher(impl: PharmacyRepositoryImpl): Prefetcher

    companion object {
        @Provides @IntoSet
        fun izmir(okHttp: OkHttpClient, json: Json): OnDutySource = IzmirOnDutySource(okHttp, json)

        @Provides @IntoSet
        fun ankara(okHttp: OkHttpClient, json: Json): OnDutySource = AnkaraOnDutySource(okHttp, json)
    }
}
