package com.innova.drive.data.speedlimit

import com.innova.drive.core.model.SpeedCameraRepository
import com.innova.drive.core.model.SpeedLimitRepository
import com.innova.drive.core.network.Prefetcher
import com.innova.drive.data.speedlimit.camera.SpeedCameraRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SpeedLimitModule {
    @Binds @Singleton abstract fun speedLimitRepository(impl: SpeedLimitRepositoryImpl): SpeedLimitRepository

    @Binds @Singleton abstract fun speedCameraRepository(impl: SpeedCameraRepositoryImpl): SpeedCameraRepository

    @Binds @IntoSet abstract fun speedLimitPrefetcher(impl: SpeedLimitRepositoryImpl): Prefetcher
}
