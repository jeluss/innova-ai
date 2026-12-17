package com.innova.drive.ui.phone.ui

import com.innova.drive.core.model.AccentColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.innova.drive.core.design.theme.InnovaTheme
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.ui.phone.common.LocalPhoneClock
import com.innova.drive.ui.phone.common.LocalPhoneZone
import com.innova.drive.ui.phone.fakes.TestData
import com.innova.drive.ui.phone.onboarding.OnboardingPlatformActions
import java.time.Clock
import java.util.TimeZone

/** Dark phone theme, Istanbul time zone, full-bleed background — same as the real app root. */
@Composable
fun PhoneTestTheme(themeMode: ThemeMode = ThemeMode.DARK, accent: AccentColor = AccentColor.AMBER, content: @Composable () -> Unit) {
    TimeZone.setDefault(TimeZone.getTimeZone(TestData.zone))
    CompositionLocalProvider(LocalPhoneZone provides TestData.zone, LocalPhoneClock provides Clock.fixed(TestData.now, TestData.zone)) {
        InnovaTheme(themeMode = themeMode, accent = accent) {
            val glass = InnovaTheme.colors.isDark
            com.innova.drive.core.design.components.InnovaGlass(glass) {
                Box(Modifier.fillMaxSize().background(InnovaTheme.colors.background)) {
                    if (glass) com.innova.drive.core.design.components.CarBackdrop(Modifier.fillMaxSize(), wave = false)
                    content()
                }
            }
        }
    }
}

/** Records platform side effects instead of launching system UI. */
class RecordingPlatform {
    val requested = mutableListOf<List<String>>()
    var settingsOpened = 0
    val opened = mutableListOf<String>()
    var aaSettingsOpened = 0
    var notificationAccessOpened = 0
    var microphone = false
    val actions = OnboardingPlatformActions(
        requestPermissions = { requested += it },
        openAppSettings = { settingsOpened++ },
        openApp = { opened += it },
        openAndroidAutoSettings = {
            aaSettingsOpened++
            com.innova.drive.ui.phone.common.AaSettingsOutcome.FAILED
        },
        openNotificationAccess = { notificationAccessOpened++ },
        microphoneGranted = { microphone },
    )
}
