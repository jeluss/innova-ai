package com.innova.drive.ui.phone.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** App chrome the phone shell owns; a fullscreen player hides it (bottom navigation). */
@Stable
class PhoneChrome {
    var immersive: Boolean by mutableStateOf(false)
}

/** Provided by the phone shell (`InnovaPhoneApp`); screens outside it (tests) get a detached instance. */
val LocalPhoneChrome = staticCompositionLocalOf { PhoneChrome() }

/**
 * While [enabled]: landscape (sensor), system bars hidden (swipe shows them transiently), screen kept on, and the
 * phone shell's bottom bar hidden. Everything is restored when [enabled] turns false or the caller leaves
 * composition (back, gate closed, channel closed).
 */
@Composable
fun ImmersiveFullscreen(enabled: Boolean) {
    val activity = LocalContext.current.findActivity()
    val chrome = LocalPhoneChrome.current
    DisposableEffect(enabled, activity) {
        if (!enabled) return@DisposableEffect onDispose { }
        chrome.immersive = true
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previousOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            chrome.immersive = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = previousOrientation
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
