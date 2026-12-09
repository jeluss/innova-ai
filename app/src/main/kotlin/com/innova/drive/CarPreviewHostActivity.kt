package com.innova.drive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.Modifier
import com.innova.drive.core.design.theme.InnovaSurface
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.DisplayTarget
import com.innova.drive.ui.car.InnovaCarRoot
import dagger.hilt.android.AndroidEntryPoint

/** Landscape preview of the car-screen UI on the phone (video gated by phone rules). */
@AndroidEntryPoint
class CarPreviewHostActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            InnovaTheme(surface = InnovaSurface.CAR) {
                InnovaCarRoot(
                    modifier = Modifier.fillMaxSize(),
                    visibleInsets = WindowInsets.safeDrawing.asPaddingValues(),
                    displayTarget = DisplayTarget.PHONE,
                    onRequestExit = { finish() },
                )
            }
        }
    }
}
