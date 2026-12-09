package com.innova.drive

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.innova.drive.core.design.components.PrimaryButton
import com.innova.drive.core.design.theme.InnovaTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Interim phone entry (integration build): asks for the permissions INNOVA needs and opens the
 * car-screen preview. Replaced by the full phone app (:ui:phone) when it is merged.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            InnovaTheme {
                Column(
                    Modifier.fillMaxSize().background(InnovaTheme.colors.background).safeDrawingPadding().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.app_name), style = InnovaTheme.typography.headline, color = InnovaTheme.colors.textPrimary)
                    Text(stringResource(R.string.interim_intro), style = InnovaTheme.typography.body, color = InnovaTheme.colors.textSecondary)
                    PrimaryButton(text = stringResource(R.string.interim_permissions), onClick = { permissionLauncher.launch(perms.toTypedArray()) }, modifier = Modifier.fillMaxWidth())
                    PrimaryButton(text = stringResource(R.string.interim_preview), onClick = { startActivity(Intent(this@MainActivity, CarPreviewHostActivity::class.java)) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
