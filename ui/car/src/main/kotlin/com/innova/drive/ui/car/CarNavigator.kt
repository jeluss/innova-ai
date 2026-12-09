package com.innova.drive.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.innova.drive.core.common.NavigationIntents
import com.innova.drive.core.model.NavigationTarget

/**
 * Hands a destination to the navigation app. Returns false when nothing could handle it.
 * Google Maps is never re-implemented.
 */
fun interface CarNavigator {
    fun navigate(target: NavigationTarget): Boolean
}

/**
 * Host-provided navigator. On the car screen the `:car` host should provide one that calls
 * `CarContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, NavigationIntents.carNavigationUri(target)))`:
 *
 * ```
 * CompositionLocalProvider(LocalCarNavigator provides CarNavigator { t -> ... }) { InnovaCarRoot(...) }
 * ```
 *
 * When nothing is provided (phone preview), [NavigationIntents.launch] is used.
 */
val LocalCarNavigator = staticCompositionLocalOf<CarNavigator?> { null }

@Composable
internal fun rememberCarNavigator(): CarNavigator {
    val provided = LocalCarNavigator.current
    val context = LocalContext.current
    return provided ?: remember(context) { CarNavigator { target -> NavigationIntents.launch(context, target) } }
}
