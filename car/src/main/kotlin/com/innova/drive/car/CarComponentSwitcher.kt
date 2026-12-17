package com.innova.drive.car

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.innova.drive.core.model.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Swaps Tier 2 (POI templates) ↔ Tier 3 (experimental surface) per ARCHITECTURE §1 based on
 * `AppSettings.advancedCarScreenEnabled`. Exactly one of the two car app services is enabled at any
 * time: the one being turned off is always disabled before the other is enabled.
 *
 * Android Auto caches the car app list; the change is picked up on the next AA connection.
 */
@Singleton
class CarComponentSwitcher @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val poiComponent = ComponentName(context, InnovaPoiCarAppService::class.java)
    val surfaceComponent = ComponentName(context, InnovaSurfaceCarAppService::class.java)

    /** Ordered changes: disable first, then enable. */
    fun plan(advancedCarScreenEnabled: Boolean): List<Pair<ComponentName, Int>> = if (advancedCarScreenEnabled) {
        listOf(poiComponent to PackageManager.COMPONENT_ENABLED_STATE_DISABLED, surfaceComponent to PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    } else {
        listOf(surfaceComponent to PackageManager.COMPONENT_ENABLED_STATE_DISABLED, poiComponent to PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    }

    /** Applies the setting. Returns false if the package manager refused (state left unchanged where possible). */
    fun apply(advancedCarScreenEnabled: Boolean): Boolean {
        val pm = context.packageManager
        return plan(advancedCarScreenEnabled).all { (component, state) ->
            try {
                if (pm.getComponentEnabledSetting(component) != state) {
                    pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
                }
                true
            } catch (e: RuntimeException) {
                Log.w(TAG, "could not set $component to $state", e)
                false
            }
        }
    }

    /** True when the experimental surface service is the active car app. */
    fun isAdvancedActive(): Boolean =
        context.packageManager.getComponentEnabledSetting(surfaceComponent) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    /**
     * The full car screen is always the active car app (no setting since 2026-12-17). Re-applied at start-up because
     * component states written by older builds (setting off) survive app updates and override the manifest.
     */
    fun bind(scope: CoroutineScope, @Suppress("UNUSED_PARAMETER") settings: SettingsRepository): Job = scope.launch {
        apply(advancedCarScreenEnabled = true)
    }

    private companion object { const val TAG = "CarComponentSwitcher" }
}
