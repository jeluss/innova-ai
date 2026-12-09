package com.innova.drive.di

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.innova.drive.car.CarLocationSource
import com.innova.drive.car.CarSurfaceContent
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.ui.car.CarUiLocationSource
import com.innova.drive.ui.car.InnovaCarRoot
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * Glue between modules that must not depend on each other (:car ↔ :ui:car).
 * Owned by the orchestrator.
 */
@Module
@InstallIn(SingletonComponent::class)
object IntegrationModule {

    /** Tier-3 surface host renders the full INNOVA car UI. */
    @Provides
    fun carSurfaceContent(): CarSurfaceContent = object : CarSurfaceContent {
        @Composable
        override fun Content(visibleInsets: PaddingValues, onRequestExit: () -> Unit) {
            InnovaCarRoot(Modifier.fillMaxSize(), visibleInsets = visibleInsets, onRequestExit = onRequestExit)
        }
    }

    @Provides @Singleton
    fun carUiLocationSource(impl: CarUiLocationAdapter): CarUiLocationSource = impl
}

/** Adapts the car module's permission-safe location source to the car UI contract. */
class CarUiLocationAdapter @Inject constructor(private val source: CarLocationSource) : CarUiLocationSource {
    override suspend fun current(): GeoPoint? = (source.current() as? DataResult.Success)?.data

    /** Low-power polling while collected (UI screens only collect while visible). */
    override val updates: Flow<GeoPoint?> = flow {
        while (true) {
            emit(current())
            delay(UPDATE_INTERVAL_MS)
        }
    }.distinctUntilChanged()

    private companion object { const val UPDATE_INTERVAL_MS = 15_000L }
}
