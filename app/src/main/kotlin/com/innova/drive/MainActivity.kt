package com.innova.drive

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.innova.drive.ui.phone.CarPreviewActivity
import com.innova.drive.ui.phone.InnovaPhoneApp
import dagger.hilt.android.AndroidEntryPoint

/** Phone entry point: onboarding wizard on first run, then the phone app (:ui:phone). */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            InnovaPhoneApp(onOpenCarPreview = { startActivity(CarPreviewActivity.intent(this)) })
        }
    }

    override fun onStart() {
        super.onStart()
        (application as InnovaApplication).prefetchNearby()
    }
}
