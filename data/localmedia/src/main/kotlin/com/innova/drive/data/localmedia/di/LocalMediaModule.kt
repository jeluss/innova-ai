package com.innova.drive.data.localmedia.di

import android.content.Context
import androidx.room.Room
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.data.localmedia.LocalMediaRepositoryImpl
import com.innova.drive.data.localmedia.db.LocalMediaDatabase
import com.innova.drive.data.localmedia.scan.DocumentTree
import com.innova.drive.data.localmedia.scan.MetadataReader
import com.innova.drive.data.localmedia.scan.RetrieverMetadataReader
import com.innova.drive.data.localmedia.scan.SafDocumentTree
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LocalMediaModule {
    @Binds @Singleton
    abstract fun bindLocalMediaRepository(impl: LocalMediaRepositoryImpl): LocalMediaRepository

    @Binds
    abstract fun bindDocumentTree(impl: SafDocumentTree): DocumentTree

    @Binds
    abstract fun bindMetadataReader(impl: RetrieverMetadataReader): MetadataReader
}

@Module
@InstallIn(SingletonComponent::class)
object LocalMediaDatabaseModule {
    @Provides @Singleton
    fun localMediaDatabase(@ApplicationContext context: Context): LocalMediaDatabase =
        Room.databaseBuilder(context, LocalMediaDatabase::class.java, LocalMediaDatabase.NAME).build()
}
