package com.innova.drive.car

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.SpeedLimitRepository
import com.innova.drive.core.model.TollRepository
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.WeatherRepository
import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.Optional
import javax.inject.Inject

/**
 * Full-screen Compose content rendered on the car surface by [InnovaSurfaceCarAppService]
 * (ARCHITECTURE §5). Bound during integration to `com.innova.drive.ui.car.InnovaCarRoot`:
 *
 * ```
 * @Provides fun carSurfaceContent(): CarSurfaceContent = object : CarSurfaceContent {
 *     @Composable override fun Content(visibleInsets, carDarkMode, navigator, onRequestExit) =
 *         CompositionLocalProvider(LocalCarNavigator provides CarNavigator(navigator::navigate)) {
 *             InnovaCarRoot(Modifier.fillMaxSize(), visibleInsets, onRequestExit = onRequestExit, carDarkMode = carDarkMode)
 *         }
 * }
 * ```
 * When nothing is bound the surface service falls back to the template screens.
 *
 * The hosting view tree also provides an `OnBackPressedDispatcherOwner`, so content may use
 * `androidx.activity.compose.BackHandler`: the car's back button reaches it before the template screen stack.
 */
interface CarSurfaceContent {
    /**
     * @param visibleInsets part of the surface not covered by the host's own UI. The stable area is preferred (it does
     *   not change when the action strip auto-hides, so the layout never jumps under the user's finger).
     * @param carDarkMode `CarContext.isDarkMode`, updated on car configuration changes.
     * @param navigator hands a destination to the car's navigation app (`CarContext.startCarApp` + `geo:`).
     */
    @Composable
    fun Content(
        visibleInsets: PaddingValues,
        carDarkMode: Boolean,
        navigator: CarSurfaceNavigator,
        onRequestExit: () -> Unit,
    )
}

/** Starts navigation in the car's navigation app. Returns false when the host refused. */
fun interface CarSurfaceNavigator {
    fun navigate(target: NavigationTarget): Boolean
}

/** Everything the car sessions and screens need, injected once per service. */
class CarScreenDependencies @Inject constructor(
    val fuel: FuelRepository,
    val places: PlacesRepository,
    val weather: WeatherRepository,
    val trip: TripRepository,
    val settings: SettingsRepository,
    val safety: SafetyController,
    val location: CarLocationSource,
    val time: TimeSource,
    val connectionMonitor: CarConnectionMonitor,
    val surfaceContent: Optional<CarSurfaceContent>,
    /** Optional TomTom detail (MissingApiKey without a user key — rendered as the keyless view). */
    val traffic: TrafficRepository,
    /** Ev / İş places for "Eve/İşe git" (Google Maps shows live traffic + ETA). */
    val favorites: FavoriteLocationRepository,
    /** Nöbetçi eczane (İzmir/Ankara on-duty lists, else OSM pharmacies with unknown duty status). */
    val pharmacy: PharmacyRepository,
    /** Post-event earthquake list (AFAD + Kandilli). Not an early warning. */
    val earthquake: EarthquakeRepository,
    /** OSM speed limit of the current road. Speed cameras are never shown on the car screen. */
    val speedLimit: SpeedLimitRepository,
    /** Otoyol / köprü geçiş ücretleri (bundled official tariff, otomobil). */
    val toll: TollRepository,
)

@Module
@InstallIn(SingletonComponent::class)
abstract class CarModule {
    @Binds
    abstract fun bindCarLocationSource(impl: LocationManagerCarLocationSource): CarLocationSource

    @BindsOptionalOf
    abstract fun optionalSurfaceContent(): CarSurfaceContent
}
