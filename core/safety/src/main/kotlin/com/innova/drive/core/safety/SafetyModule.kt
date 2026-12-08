package com.innova.drive.core.safety

import com.innova.drive.core.model.SafetyController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SafetyModule {
    @Binds @Singleton
    abstract fun bindSafetyController(impl: SafetyControllerImpl): SafetyController

    @Binds
    abstract fun bindGpsSpeedSource(impl: LocationManagerGpsSpeedSource): GpsSpeedSource
}
