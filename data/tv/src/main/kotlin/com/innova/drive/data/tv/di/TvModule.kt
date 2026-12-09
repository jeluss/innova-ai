package com.innova.drive.data.tv.di

import android.content.Context
import androidx.room.Room
import com.innova.drive.core.model.TvRepository
import com.innova.drive.data.tv.TvRepositoryImpl
import com.innova.drive.data.tv.community.SharedPrefsTvSourceSettings
import com.innova.drive.data.tv.community.TvSourceSettings
import com.innova.drive.data.tv.db.TvDatabase
import com.innova.drive.data.tv.source.DefaultSourceFetcher
import com.innova.drive.data.tv.source.SourceFetcher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TvModule {
    @Binds @Singleton
    abstract fun bindTvRepository(impl: TvRepositoryImpl): TvRepository

    @Binds
    abstract fun bindSourceFetcher(impl: DefaultSourceFetcher): SourceFetcher

    @Binds
    abstract fun bindTvSourceSettings(impl: SharedPrefsTvSourceSettings): TvSourceSettings
}

@Module
@InstallIn(SingletonComponent::class)
object TvDatabaseModule {
    @Provides @Singleton
    fun tvDatabase(@ApplicationContext context: Context): TvDatabase =
        Room.databaseBuilder(context, TvDatabase::class.java, TvDatabase.NAME).build()
}
