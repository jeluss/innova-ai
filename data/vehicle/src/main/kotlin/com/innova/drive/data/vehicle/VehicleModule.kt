package com.innova.drive.data.vehicle

import android.content.Context
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.model.VehicleRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher

@Module
@InstallIn(SingletonComponent::class)
object VehicleModule {
    /** Araçlarım + Bakım: app-private file, phone only. */
    @Provides @Singleton
    fun vehicles(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher): VehicleRepository =
        VehicleStore(File(context.filesDir, VehicleStore.FILE_NAME), io)
}
