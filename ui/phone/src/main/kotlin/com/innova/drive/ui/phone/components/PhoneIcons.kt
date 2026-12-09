package com.innova.drive.ui.phone.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Phone-only additions to `InnovaIcons` (same Material **Outlined** family). Kept here because
 * `:core:design` is not owned by this module; candidates to be merged into `InnovaIcons`.
 */
object PhoneIcons {
    val Add: ImageVector get() = Icons.Outlined.Add
    val Remove: ImageVector get() = Icons.Outlined.Remove
    val Delete: ImageVector get() = Icons.Outlined.Delete
    val Share: ImageVector get() = Icons.Outlined.Share
    val Language: ImageVector get() = Icons.Outlined.Translate
    val Notifications: ImageVector get() = Icons.Outlined.Notifications
    val Link: ImageVector get() = Icons.Outlined.Link
    val Diagnostics: ImageVector get() = Icons.Outlined.BugReport
    val CarConnection: ImageVector get() = Icons.Outlined.Usb
    val Preferences: ImageVector get() = Icons.Outlined.Tune
    val VideoLibrary: ImageVector get() = Icons.Outlined.VideoLibrary
    val Map: ImageVector get() = Icons.Outlined.Map
    val DeveloperMode: ImageVector get() = Icons.Outlined.DeveloperMode
    val Save: ImageVector get() = Icons.Outlined.Save
    val AddFolder: ImageVector get() = Icons.Outlined.CreateNewFolder
    val AddPlaylist: ImageVector get() = Icons.AutoMirrored.Outlined.PlaylistAdd
    val File: ImageVector get() = Icons.Outlined.InsertDriveFile
    val Security: ImageVector get() = Icons.Outlined.Security
    val Voice: ImageVector get() = Icons.Outlined.RecordVoiceOver
    val ResumePlayback: ImageVector get() = Icons.Outlined.PlayCircle
    val AdvancedScreen: ImageVector get() = Icons.Outlined.Dashboard
    val Restart: ImageVector get() = Icons.Outlined.RestartAlt
}
