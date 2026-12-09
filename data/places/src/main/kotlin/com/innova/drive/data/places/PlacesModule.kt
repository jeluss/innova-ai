package com.innova.drive.data.places

import com.innova.drive.core.model.PlacesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlacesModule {
    @Binds @Singleton abstract fun placesRepository(impl: PlacesRepositoryImpl): PlacesRepository
}
