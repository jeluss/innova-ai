package com.innova.drive.car

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import com.innova.drive.car.screens.HomeScreen
import com.innova.drive.car.surface.SurfaceScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Host validation: any host in debuggable builds; the Car App Library's known AA/AAOS hosts otherwise. */
internal object CarHostValidators {
    fun create(context: Context): HostValidator {
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return if (debuggable) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(context)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }
}

/** Tier 2: template car app in the POI category (ARCHITECTURE §1). */
@AndroidEntryPoint
class InnovaPoiCarAppService : CarAppService() {
    @Inject lateinit var dependencies: CarScreenDependencies

    override fun createHostValidator(): HostValidator = CarHostValidators.create(this)

    override fun onCreateSession(sessionInfo: SessionInfo): Session = InnovaCarSession(dependencies, surfaceMode = false)
}

/** Tier 3 (experimental, disabled by default): NAVIGATION category app that draws on the car surface. */
@AndroidEntryPoint
class InnovaSurfaceCarAppService : CarAppService() {
    @Inject lateinit var dependencies: CarScreenDependencies

    override fun createHostValidator(): HostValidator = CarHostValidators.create(this)

    override fun onCreateSession(sessionInfo: SessionInfo): Session = InnovaCarSession(dependencies, surfaceMode = true)
}

/**
 * Session shared by both services. Wires car connection + speed into the SafetyController for
 * its lifetime and picks the root screen.
 */
internal class InnovaCarSession(
    private val deps: CarScreenDependencies,
    private val surfaceMode: Boolean,
) : Session() {

    private var speedBridge: CarSpeedBridge? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                deps.connectionMonitor.start()
                speedBridge = CarSpeedBridge(carContext, deps.safety).also { it.start() }
                // Reconnect (connection report false → true): ask the host for the current speed again.
                owner.lifecycleScope.launch {
                    var wasConnected = deps.safety.state.value.carConnected
                    deps.safety.state.collect { s ->
                        if (s.carConnected && !wasConnected) speedBridge?.refresh()
                        wasConnected = s.carConnected
                    }
                }
            }

            override fun onDestroy(owner: LifecycleOwner) {
                speedBridge?.stop()
                speedBridge = null
            }
        })
    }

    private var surfaceScreen: SurfaceScreen? = null

    override fun onCreateScreen(intent: Intent): Screen {
        if (surfaceMode) {
            val content = deps.surfaceContent.orElse(null)
            if (content != null) return SurfaceScreen(carContext, deps, content).also { surfaceScreen = it }
        }
        return HomeScreen(carContext, deps)
    }

    /** Day/night switch of the head unit: the surface UI follows `CarContext.isDarkMode`. */
    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        surfaceScreen?.onCarConfigurationChanged()
    }
}
