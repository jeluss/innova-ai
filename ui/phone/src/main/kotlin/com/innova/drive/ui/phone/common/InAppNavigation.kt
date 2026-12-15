package com.innova.drive.ui.phone.common

import androidx.compose.runtime.staticCompositionLocalOf
import com.innova.drive.core.model.Destination

/**
 * "Yol tarifi" inside the phone app: opens INNOVA's own TomTom navigation with a route to the destination (no other
 * navigation app); null opens the map with live traffic. Provided by the phone NavHost; null in isolated screen tests and previews.
 */
val LocalInAppNavigate = staticCompositionLocalOf<((Destination?) -> Unit)?> { null }
