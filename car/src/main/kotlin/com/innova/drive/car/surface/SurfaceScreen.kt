package com.innova.drive.car.surface

import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.innova.drive.car.CarScreenDependencies
import com.innova.drive.car.CarSurfaceContent
import com.innova.drive.car.R
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.screens.icon
import com.innova.drive.car.screens.safeApiLevel

/**
 * Root screen of the experimental surface service: a NavigationTemplate whose map area is our own
 * Compose UI (via [CarSurfaceHost]). The single "Menü" action opens the template screens; the
 * Compose UI may ask to exit through `onRequestExit`.
 */
internal class SurfaceScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
    content: CarSurfaceContent,
) : Screen(carContext) {

    private val host = CarSurfaceHost(carContext, content, onRequestExit = { carContext.finishCarApp() })

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                try {
                    carContext.getCarService(AppManager::class.java).setSurfaceCallback(host)
                } catch (e: RuntimeException) {
                    // Host refused the surface (no ACCESS_SURFACE / not a navigation host): template fallback.
                    screenManager.push(HomeScreen(carContext, deps, pushedFromSurface = true))
                }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                runCatching { carContext.getCarService(AppManager::class.java).setSurfaceCallback(null) }
                host.release()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val menu = Action.Builder()
            .setTitle(carContext.getString(R.string.car_action_menu))
            .setIcon(carContext.icon(R.drawable.ic_car_menu))
            .setOnClickListener { screenManager.push(HomeScreen(carContext, deps, pushedFromSurface = true)) }
            .build()
        val builder = NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(menu).build())
        if (carContext.safeApiLevel() >= PAN_API_LEVEL) {
            // Pan lets the host deliver onScroll/onFling to the surface.
            builder.setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
        }
        return builder.build()
    }

    private companion object { const val PAN_API_LEVEL = 2 }
}
