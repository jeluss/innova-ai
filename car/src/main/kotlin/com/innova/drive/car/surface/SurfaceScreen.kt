package com.innova.drive.car.surface

import androidx.activity.OnBackPressedCallback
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
import com.innova.drive.car.CarSurfaceNavigator
import com.innova.drive.car.R
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.screens.icon
import com.innova.drive.car.screens.safeApiLevel
import com.innova.drive.car.screens.startNavigation

/**
 * Root screen of the experimental surface service: a NavigationTemplate whose map area is our own
 * Compose UI (via [CarSurfaceHost]). The single "Menü" action opens the template screens; the
 * Compose UI may ask to exit through `onRequestExit`.
 *
 * - Day/night: `CarContext.isDarkMode`, refreshed by [onCarConfigurationChanged] (forwarded by the session).
 * - Navigation from the Compose UI: `CarContext.startCarApp(ACTION_NAVIGATE, geo:…)`.
 * - Back: the car UI goes one level up; at its root the template screen stack decides (a no-op on this root screen,
 *   so the app stays open and the Presentation is never dismissed).
 * - Rotary / D-pad: only through pan mode (`Action.PAN`); while it is active the map action strip offers "Seç",
 *   which activates the focused control.
 */
internal class SurfaceScreen(
    carContext: CarContext,
    private val deps: CarScreenDependencies,
    content: CarSurfaceContent,
) : Screen(carContext) {

    internal val host = CarSurfaceHost(
        context = carContext,
        content = content,
        onRequestExit = { carContext.finishCarApp() },
        navigator = CarSurfaceNavigator { target -> carContext.startNavigation(target) },
        initialDarkMode = carContext.isDarkMode,
    )

    private var inPanMode = false

    private val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (host.handleBack()) return
            // Car UI at its root: default behaviour (ScreenManager.pop — nothing to pop on the root screen).
            isEnabled = false
            try {
                carContext.onBackPressedDispatcher.onBackPressed()
            } finally {
                isEnabled = true
            }
        }
    }

    init {
        // Bound to this screen's lifecycle: only active while the surface screen is on top.
        carContext.onBackPressedDispatcher.addCallback(this, backCallback)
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

    /** Called by the session after the car configuration (day/night) changed. */
    fun onCarConfigurationChanged() {
        host.setDarkMode(carContext.isDarkMode)
    }

    internal fun onPanModeChanged(isInPanMode: Boolean) {
        host.panMode = isInPanMode
        if (inPanMode != isInPanMode) {
            inPanMode = isInPanMode
            invalidate() // same template type: a refresh, not a new step in the task quota
        }
    }

    override fun onGetTemplate(): Template {
        // Icon only: Android Auto draws a small round button instead of a wide "Menü" pill over the INNOVA screen.
        // (The action strip itself is required by NavigationTemplate; the taskbar/dock belongs to Android Auto.)
        val menu = Action.Builder()
            .setIcon(carContext.icon(R.drawable.ic_car_menu))
            .setOnClickListener { screenManager.push(HomeScreen(carContext, deps, pushedFromSurface = true)) }
            .build()
        val builder = NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(menu).build())
        if (carContext.safeApiLevel() >= PAN_API_LEVEL) {
            // Pan lets the host deliver onScroll/onFling/onScale to the surface (touch always, rotary in pan mode).
            val mapActions = ActionStrip.Builder().addAction(Action.PAN)
            if (inPanMode) {
                mapActions.addAction(
                    Action.Builder()
                        .setIcon(carContext.icon(R.drawable.ic_car_select))
                        .setOnClickListener { host.sendKey(FocusKey.SELECT) }
                        .build(),
                )
            }
            builder.setMapActionStrip(mapActions.build())
            builder.setPanModeListener { isInPanMode -> onPanModeChanged(isInPanMode) }
        }
        return builder.build()
    }

    private companion object { const val PAN_API_LEVEL = 2 }
}
