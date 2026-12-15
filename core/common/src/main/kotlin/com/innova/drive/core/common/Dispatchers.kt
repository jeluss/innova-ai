package com.innova.drive.core.common

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class IoDispatcher
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class DefaultDispatcher
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object DispatchersModule {
    @Provides @IoDispatcher fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
    @Provides @DefaultDispatcher fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides @Singleton @ApplicationScope
    fun appScope(@DefaultDispatcher d: CoroutineDispatcher): CoroutineScope =
        // A failure in one background job (DB full, DataStore error) must not kill the process.
        CoroutineScope(
            SupervisorJob() + d + CoroutineExceptionHandler { _, e ->
                android.util.Log.e("INNOVA", "unhandled error in application scope: ${e.javaClass.simpleName}")
            },
        )
}

/** Injectable clock so time-dependent logic (cache TTL, safety timers) is testable. */
fun interface TimeSource { fun nowMillis(): Long }

@Module
@InstallIn(SingletonComponent::class)
object TimeModule {
    @Provides fun timeSource(): TimeSource = TimeSource { System.currentTimeMillis() }
}

/**
 * OkHttp client for the in-app map (TomTom Orbis tiles, styles, sprites, fonts): adds the user's TomTom key as a
 * header (never in URLs or logs) and enforces the local monthly tile budget. Provided by `:data:traffic`.
 */
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class TomTomMapHttp
