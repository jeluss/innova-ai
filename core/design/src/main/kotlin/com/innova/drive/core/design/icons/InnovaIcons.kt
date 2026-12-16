package com.innova.drive.core.design.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DataSaverOn
import androidx.compose.material.icons.outlined.Dehaze
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EvStation
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterDrama
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Grain
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.LocalPharmacy
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MotionPhotosOff
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Thunderstorm
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TireRepair
import androidx.compose.material.icons.outlined.Traffic
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The single icon set used across INNOVA. Every icon is from the Material **Outlined** family
 * (auto-mirrored variants where direction matters), so the set can be swapped in one place.
 * Never reference `Icons.*` directly from feature code.
 */
object InnovaIcons {
    // Navigation rail / sections
    val Home: ImageVector get() = Icons.Outlined.Home
    val Media: ImageVector get() = Icons.Outlined.MusicNote
    val Fuel: ImageVector get() = Icons.Outlined.LocalGasStation
    val Trip: ImageVector get() = Icons.Outlined.Route
    val Weather: ImageVector get() = Icons.Outlined.Cloud
    val Places: ImageVector get() = Icons.Outlined.Place
    val Settings: ImageVector get() = Icons.Outlined.Settings
    val Traffic: ImageVector get() = Icons.Outlined.Traffic

    // Media
    val Play: ImageVector get() = Icons.Outlined.PlayArrow
    val Pause: ImageVector get() = Icons.Outlined.Pause
    val Next: ImageVector get() = Icons.Outlined.SkipNext
    val Previous: ImageVector get() = Icons.Outlined.SkipPrevious
    val Shuffle: ImageVector get() = Icons.Outlined.Shuffle
    val Repeat: ImageVector get() = Icons.Outlined.Repeat
    val RepeatOne: ImageVector get() = Icons.Outlined.RepeatOne
    val Favorite: ImageVector get() = Icons.Outlined.Favorite
    val FavoriteBorder: ImageVector get() = Icons.Outlined.FavoriteBorder
    val Star: ImageVector get() = Icons.Outlined.Star
    val StarBorder: ImageVector get() = Icons.Outlined.StarBorder
    val Radio: ImageVector get() = Icons.Outlined.Radio
    val Tv: ImageVector get() = Icons.Outlined.Tv
    val LiveTv: ImageVector get() = Icons.Outlined.LiveTv
    val YouTube: ImageVector get() = Icons.Outlined.SmartDisplay
    val Spotify: ImageVector get() = Icons.Outlined.GraphicEq
    val Folder: ImageVector get() = Icons.Outlined.Folder
    val AudioFile: ImageVector get() = Icons.Outlined.AudioFile
    val VideoFile: ImageVector get() = Icons.Outlined.VideoFile
    val Queue: ImageVector get() = Icons.AutoMirrored.Outlined.QueueMusic
    val Equalizer: ImageVector get() = Icons.Outlined.GraphicEq
    val Recent: ImageVector get() = Icons.Outlined.History

    // Generic
    val Back: ImageVector get() = Icons.AutoMirrored.Outlined.ArrowBack
    val Chevron: ImageVector get() = Icons.AutoMirrored.Outlined.KeyboardArrowRight
    val Search: ImageVector get() = Icons.Outlined.Search
    val Close: ImageVector get() = Icons.Outlined.Close
    val Work: ImageVector get() = Icons.Outlined.Work
    val History: ImageVector get() = Icons.Outlined.History
    val VolumeOn: ImageVector get() = Icons.AutoMirrored.Outlined.VolumeUp
    val Mic: ImageVector get() = Icons.Outlined.Mic
    val AddStop: ImageVector get() = Icons.Outlined.AddLocationAlt
    val Bookmarked: ImageVector get() = Icons.Outlined.Bookmark
    val Edit: ImageVector get() = Icons.Outlined.Edit
    val RouteMap: ImageVector get() = Icons.Outlined.Route
    val Delete: ImageVector get() = Icons.Outlined.DeleteOutline
    val VolumeOff: ImageVector get() = Icons.AutoMirrored.Outlined.VolumeOff
    val Refresh: ImageVector get() = Icons.Outlined.Refresh
    val Lock: ImageVector get() = Icons.Outlined.Lock
    val Key: ImageVector get() = Icons.Outlined.Key
    val Info: ImageVector get() = Icons.Outlined.Info
    val Warning: ImageVector get() = Icons.Outlined.WarningAmber
    val Error: ImageVector get() = Icons.Outlined.ErrorOutline
    val Success: ImageVector get() = Icons.Outlined.CheckCircle
    val OpenExternal: ImageVector get() = Icons.AutoMirrored.Outlined.OpenInNew
    val Phone: ImageVector get() = Icons.Outlined.PhoneAndroid
    val Sort: ImageVector get() = Icons.AutoMirrored.Outlined.Sort
    val Backspace: ImageVector get() = Icons.AutoMirrored.Outlined.Backspace
    val Exit: ImageVector get() = Icons.AutoMirrored.Outlined.Logout
    val Offline: ImageVector get() = Icons.Outlined.CloudOff
    val AllApps: ImageVector get() = Icons.Outlined.Apps
    val Fullscreen: ImageVector get() = Icons.Outlined.Fullscreen
    val FullscreenExit: ImageVector get() = Icons.Outlined.FullscreenExit
    /** Video scaling: whole picture inside the screen (bars allowed). */
    val VideoFit: ImageVector get() = Icons.Outlined.FitScreen
    /** Video scaling: picture fills the screen (edges cropped). */
    val VideoFill: ImageVector get() = Icons.Outlined.ZoomOutMap
    val ChannelUp: ImageVector get() = Icons.Outlined.KeyboardArrowUp
    val ChannelDown: ImageVector get() = Icons.Outlined.KeyboardArrowDown

    // Status bar
    val Wifi: ImageVector get() = Icons.Outlined.Wifi
    val WifiOff: ImageVector get() = Icons.Outlined.WifiOff
    val Cellular: ImageVector get() = Icons.Outlined.SignalCellularAlt
    val Parking: ImageVector get() = Icons.Outlined.LocalParking

    // Driving
    val Navigate: ImageVector get() = Icons.Outlined.Navigation
    val NearMe: ImageVector get() = Icons.Outlined.NearMe
    val Car: ImageVector get() = Icons.Outlined.DirectionsCar
    val Compass: ImageVector get() = Icons.Outlined.Explore
    val Altitude: ImageVector get() = Icons.Outlined.Terrain
    val Timer: ImageVector get() = Icons.Outlined.Timer
    val Speed: ImageVector get() = Icons.Outlined.Speed
    val Distance: ImageVector get() = Icons.Outlined.Straighten
    val Clock: ImageVector get() = Icons.Outlined.Schedule
    val SaveLocation: ImageVector get() = Icons.Outlined.BookmarkAdd

    // Safety information
    /** Earthquakes (seismic waves); post-event information. */
    val Earthquake: ImageVector get() = Icons.Outlined.Waves
    val SpeedLimit: ImageVector get() = Icons.Outlined.Speed
    val Verify: ImageVector get() = Icons.Outlined.PhoneInTalk

    // Browser
    val Browser: ImageVector get() = Icons.Outlined.Language
    val Forward: ImageVector get() = Icons.AutoMirrored.Outlined.ArrowForward
    val Bookmark: ImageVector get() = Icons.Outlined.Bookmark
    val BookmarkBorder: ImageVector get() = Icons.Outlined.BookmarkBorder

    // Weather
    val Sun: ImageVector get() = Icons.Outlined.WbSunny
    val Night: ImageVector get() = Icons.Outlined.NightsStay
    val PartlyCloudy: ImageVector get() = Icons.Outlined.FilterDrama
    val Cloud: ImageVector get() = Icons.Outlined.Cloud
    val Fog: ImageVector get() = Icons.Outlined.Dehaze
    val Drizzle: ImageVector get() = Icons.Outlined.Grain
    val Rain: ImageVector get() = Icons.Outlined.Umbrella
    val Snow: ImageVector get() = Icons.Outlined.AcUnit
    val Thunder: ImageVector get() = Icons.Outlined.Thunderstorm
    val Wind: ImageVector get() = Icons.Outlined.Air
    val Humidity: ImageVector get() = Icons.Outlined.WaterDrop
    val Sunrise: ImageVector get() = Icons.Outlined.WbTwilight

    // Places
    val Restaurant: ImageVector get() = Icons.Outlined.Restaurant
    val Cafe: ImageVector get() = Icons.Outlined.LocalCafe
    val RestArea: ImageVector get() = Icons.Outlined.Weekend
    val Pharmacy: ImageVector get() = Icons.Outlined.LocalPharmacy
    val Hospital: ImageVector get() = Icons.Outlined.LocalHospital
    val Market: ImageVector get() = Icons.Outlined.ShoppingCart
    val Tire: ImageVector get() = Icons.Outlined.TireRepair
    val Repair: ImageVector get() = Icons.Outlined.Build
    val EvCharging: ImageVector get() = Icons.Outlined.EvStation

    // Settings
    val ThemeAuto: ImageVector get() = Icons.Outlined.BrightnessAuto
    val ThemeDark: ImageVector get() = Icons.Outlined.DarkMode
    val ThemeLight: ImageVector get() = Icons.Outlined.LightMode
    val LowData: ImageVector get() = Icons.Outlined.DataSaverOn
    val ReduceMotion: ImageVector get() = Icons.Outlined.MotionPhotosOff
    val Accent: ImageVector get() = Icons.Outlined.Palette
    val Check: ImageVector get() = Icons.Outlined.Check
}
