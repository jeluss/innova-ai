package com.innova.drive.ui.phone

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.ui.car.InnovaCarRoot
import dagger.hilt.android.AndroidEntryPoint

/**
 * Landscape preview of the full car UI on the phone, for testing and screenshots (ARCHITECTURE §5).
 * Video gating uses [DisplayTarget.PHONE] (allowed unless connected to a moving car). Dependencies are
 * resolved by `InnovaCarRoot` through its Hilt entry point.
 */
@AndroidEntryPoint
class CarPreviewActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            InnovaTheme(surface = InnovaSurface.CAR) {
                Box(Modifier.fillMaxSize().background(InnovaTheme.colors.background)) {
                    InnovaCarRoot(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        displayTarget = DisplayTarget.PHONE,
                        onRequestExit = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, CarPreviewActivity::class.java)
    }
}
