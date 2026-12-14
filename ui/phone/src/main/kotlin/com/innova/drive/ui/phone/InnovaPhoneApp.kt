package com.innova.drive.ui.phone

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.innova.drive.ui.phone.video.LocalPhoneChrome
import com.innova.drive.ui.phone.video.PhoneChrome
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.AccentColor
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.components.BottomItem
import com.innova.drive.ui.phone.components.PhoneBottomBar
import com.innova.drive.ui.phone.compat.CarCompatibilityRoute
import com.innova.drive.ui.phone.diagnostics.DiagnosticsRoute
import com.innova.drive.ui.phone.earthquake.EarthquakeRoute
import com.innova.drive.ui.phone.pharmacy.PharmacyRoute
import com.innova.drive.ui.phone.home.HomeRoute
import com.innova.drive.ui.phone.keys.ApiKeysRoute
import com.innova.drive.ui.phone.media.MediaHubRoute
import com.innova.drive.ui.phone.media.rememberPhonePlayback
import com.innova.drive.ui.phone.onboarding.OnboardingRoute
import com.innova.drive.ui.phone.settings.DataSourcesRoute
import com.innova.drive.ui.phone.settings.SettingsRoute
import com.innova.drive.ui.phone.toll.TollRoute
import com.innova.drive.ui.phone.toll.TollRouteBuilderRoute
import com.innova.drive.ui.phone.toll.TollRouteViewModel
import com.innova.drive.ui.phone.settings.SettingsViewModel
import com.innova.drive.ui.phone.sources.MediaSourcesRoute
import com.innova.drive.ui.phone.traffic.TrafficSettingsRoute
import com.innova.drive.ui.phone.trip.TripRoute
import com.innova.drive.ui.phone.video.LocalVideoRoute
import com.innova.drive.ui.phone.video.TvRoute
import com.innova.drive.ui.phone.video.YouTubeRoute

/** Navigation routes of the phone app. */
object PhoneRoutes {
    const val HOME = "home"
    const val MEDIA = "media"
    const val TRIP = "trip"
    const val SETTINGS = "settings"
    const val KEYS = "settings/keys"
    const val SOURCES = "settings/sources"
    const val DIAGNOSTICS = "settings/diagnostics"
    const val TRAFFIC = "settings/traffic"
    const val TV = "media/tv"
    const val YOUTUBE = "media/youtube"
    const val LOCAL_VIDEO = "media/local"
    const val PHARMACY = "home/pharmacy"
    const val EARTHQUAKES = "home/earthquakes"
    const val COMPAT = "settings/compat"
    const val DATA_SOURCES = "settings/data_sources"
    const val TOLL = "home/toll"
    const val TOLL_ROUTE = "home/toll/route?${TollRouteViewModel.ARG_ID}={${TollRouteViewModel.ARG_ID}}"

    /** Route builder for [id], or a new route. */
    fun tollRoute(id: String?): String =
        if (id == null) "home/toll/route" else "home/toll/route?${TollRouteViewModel.ARG_ID}=${android.net.Uri.encode(id)}"

    val tabs = listOf(HOME, MEDIA, TRIP, SETTINGS)

    /** Which bottom tab a (possibly nested) route belongs to. */
    fun tabOf(route: String?): String? = when {
        route == null -> null
        route.startsWith(MEDIA) -> MEDIA
        route.startsWith(SETTINGS) -> SETTINGS
        route.startsWith(TRIP) -> TRIP
        route.startsWith(HOME) -> HOME
        else -> null
    }
}

/**
 * Phone app entry point (portrait-first, works in landscape). Hosted by `MainActivity` (a Hilt
 * `ComponentActivity`). Shows the onboarding wizard until `AppSettings.onboardingCompleted`, then the
 * main UI with bottom navigation. [onOpenCarPreview] should start [CarPreviewActivity].
 */
@Composable
fun InnovaPhoneApp(onOpenCarPreview: () -> Unit) {
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val s = settings
    InnovaTheme(
        themeMode = s?.themeMode ?: ThemeMode.AUTO,
        accent = s?.accentColor ?: AccentColor.AMBER,
        surface = InnovaSurface.PHONE,
        reduceMotion = s?.reduceAnimations ?: false,
    ) {
        Box(Modifier.fillMaxSize().background(InnovaTheme.colors.background)) {
            when {
                // Settings not read yet: keep the plain background (the splash screen covers this moment).
                s == null -> Unit
                !s.onboardingCompleted -> OnboardingRoute()
                else -> PhoneMain(onOpenCarPreview)
            }
        }
    }
}

@Composable
private fun PhoneMain(onOpenCarPreview: () -> Unit) {
    val nav = rememberNavController()
    val playback = rememberPhonePlayback()
    val entry by nav.currentBackStackEntryAsState()
    val currentTab = PhoneRoutes.tabOf(entry?.destination?.route)
    val motion = InnovaTheme.motion
    val enter: EnterTransition = if (motion.enabled) fadeIn(tween(motion.medium)) else EnterTransition.None
    val exit: ExitTransition = if (motion.enabled) fadeOut(tween(motion.short)) else ExitTransition.None
    val chrome = remember { PhoneChrome() }

    CompositionLocalProvider(LocalPhoneChrome provides chrome) {
    Column(Modifier.fillMaxSize()) {
        NavHost(
            navController = nav,
            startDestination = PhoneRoutes.HOME,
            modifier = Modifier.fillMaxWidth().weight(1f),
            enterTransition = { enter },
            exitTransition = { exit },
            popEnterTransition = { enter },
            popExitTransition = { exit },
        ) {
            composable(PhoneRoutes.HOME) {
                HomeRoute(playback, onOpenCarPreview, onNavigate = { nav.go(it) })
            }
            composable(PhoneRoutes.MEDIA) { MediaHubRoute(playback, onNavigate = { nav.go(it) }) }
            composable(PhoneRoutes.TRIP) { TripRoute() }
            composable(PhoneRoutes.SETTINGS) { SettingsRoute(onNavigate = { nav.go(it) }) }
            composable(PhoneRoutes.KEYS) { ApiKeysRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.SOURCES) { MediaSourcesRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.DIAGNOSTICS) { DiagnosticsRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.TRAFFIC) { TrafficSettingsRoute(onBack = { nav.popBackStack() }, onOpenKeys = { nav.go(PhoneRoutes.KEYS) }) }
            composable(PhoneRoutes.TV) { TvRoute(playback, onBack = { nav.popBackStack() }, onOpenSources = { nav.go(PhoneRoutes.SOURCES) }) }
            composable(PhoneRoutes.YOUTUBE) { YouTubeRoute(playback, onBack = { nav.popBackStack() }, onOpenKeys = { nav.go(PhoneRoutes.KEYS) }) }
            composable(PhoneRoutes.PHARMACY) { PharmacyRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.EARTHQUAKES) { EarthquakeRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.COMPAT) { CarCompatibilityRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.DATA_SOURCES) { DataSourcesRoute(onBack = { nav.popBackStack() }) }
            composable(PhoneRoutes.TOLL) { TollRoute(onBack = { nav.popBackStack() }, onOpenRoute = { nav.go(PhoneRoutes.tollRoute(it)) }) }
            composable(
                PhoneRoutes.TOLL_ROUTE,
                arguments = listOf(navArgument(TollRouteViewModel.ARG_ID) { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { TollRouteBuilderRoute(onDone = { nav.popBackStack() }) }
            composable(PhoneRoutes.LOCAL_VIDEO) { LocalVideoRoute(playback, onBack = { nav.popBackStack() }, onOpenSources = { nav.go(PhoneRoutes.SOURCES) }) }
        }
        if (!chrome.immersive) PhoneBottomBar(
            items = listOf(
                BottomItem(PhoneRoutes.HOME, stringResource(R.string.phone_tab_home), InnovaIcons.Home),
                BottomItem(PhoneRoutes.MEDIA, stringResource(R.string.phone_tab_media), InnovaIcons.Media),
                BottomItem(PhoneRoutes.TRIP, stringResource(R.string.phone_tab_trip), InnovaIcons.Trip),
                BottomItem(PhoneRoutes.SETTINGS, stringResource(R.string.phone_tab_settings), InnovaIcons.Settings),
            ),
            selected = currentTab,
            onSelect = { nav.selectTab(it) },
        )
    }
    }
}

/** Top-level tab switch: single top, state saved/restored per tab. */
private fun NavHostController.selectTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Navigates to a tab or nested destination. */
private fun NavHostController.go(route: String) {
    if (route in PhoneRoutes.tabs) selectTab(route) else navigate(route) { launchSingleTop = true }
}
