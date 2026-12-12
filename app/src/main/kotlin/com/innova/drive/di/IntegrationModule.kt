package com.innova.drive.di

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.innova.drive.car.CarLocationSource
import com.innova.drive.car.CarSurfaceChrome
import com.innova.drive.car.CarSurfaceContent
import com.innova.drive.car.CarSurfaceNavigator
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.ui.car.CarNavigator
import com.innova.drive.ui.car.CarUiLocationSource
import com.innova.drive.ui.car.InnovaCarRoot
import com.innova.drive.ui.car.LocalCarNavigator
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

    /**
     * Tier-3 surface host renders the full INNOVA car UI with the head unit's day/night, the host's stable insets
     * and navigation through `CarContext.startCarApp` (the only route a car app may use to open Maps).
     *
     * Host chrome ([CarSurfaceChrome]): AA always draws its own clock on the car screen (`hostShowsClock`), so the
     * car UI's status clock is hidden there (`InnovaCarRoot(showStatusClock = false)` once :ui:car offers it).
     * `handlesTopEndReserved` stays false until InnovaCarRoot keeps `chrome.topEndReserved` free; then flip it to true
     * and pass the size through, and the band next to AA's "Menü" pill becomes usable height.
     */
    @Provides
    fun carSurfaceContent(): CarSurfaceContent = object : CarSurfaceContent {
        override val handlesTopEndReserved: Boolean get() = false

        @Composable
        override fun Content(
            visibleInsets: PaddingValues,
            carDarkMode: Boolean,
            navigator: CarSurfaceNavigator,
            onRequestExit: () -> Unit,
            chrome: CarSurfaceChrome,
        ) {
            val carNavigator = remember(navigator) { CarNavigator { target -> navigator.navigate(target) } }
            CompositionLocalProvider(LocalCarNavigator provides carNavigator) {
                InnovaCarRoot(
                    Modifier.fillMaxSize(),
                    visibleInsets = visibleInsets,
                    onRequestExit = onRequestExit,
                    carDarkMode = carDarkMode,
                )
            }
        }
    }

    @Provides @Singleton
    fun carUiLocationSource(impl: CarUiLocationAdapter): CarUiLocationSource = impl
}

/** Adapts the car module's permission-safe location source to the car UI contract. */
class CarUiLocationAdapter @Inject constructor(
    private val source: CarLocationSource,
    private val locationProvider: com.innova.drive.core.location.LocationProvider,
) : CarUiLocationSource {
    /** Recent fused/last-known fix at once; the car module's stricter source only when none is usable. */
    override suspend fun current(): GeoPoint? =
        (locationProvider.quickLocation() as? DataResult.Success)?.data?.point
            ?: (source.current() as? DataResult.Success)?.data

    /** Low-power polling while collected (UI screens only collect while visible). */
    override val updates: Flow<GeoPoint?> = flow {
        while (true) {
            emit(current())
            delay(UPDATE_INTERVAL_MS)
        }
    }.distinctUntilChanged()

    private companion object { const val UPDATE_INTERVAL_MS = 15_000L }
}
