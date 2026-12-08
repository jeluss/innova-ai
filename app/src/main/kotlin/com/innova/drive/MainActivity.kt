package com.innova.drive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.innova.drive.core.design.theme.InnovaTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            InnovaTheme {
                Box(Modifier.fillMaxSize().background(InnovaTheme.colors.background), contentAlignment = Alignment.Center) {
                    Text("INNOVA Drive", style = InnovaTheme.typography.headline, color = InnovaTheme.colors.textPrimary)
                }
            }
        }
    }
}
