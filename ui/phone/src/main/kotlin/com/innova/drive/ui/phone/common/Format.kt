package com.innova.drive.ui.phone.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.model.AlertFrequency
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.SpotifyConnectionState
import com.innova.drive.core.model.ThemeMode
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.ui.phone.R
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val TurkishLocale: Locale = Locale.forLanguageTag("tr-TR")

/** Zone for every date/time label; tests pin it so screenshots are deterministic. */
val LocalPhoneZone = staticCompositionLocalOf<ZoneId> { ZoneId.systemDefault() }

private val DateTime: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", TurkishLocale)
private val Time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishLocale)

fun formatDateTime(instant: Instant, zone: ZoneId): String = DateTime.withZone(zone).format(instant)
fun formatTime(instant: Instant, zone: ZoneId): String = Time.withZone(zone).format(instant)

fun oneDecimal(value: Double): String = String.format(TurkishLocale, "%.1f", value)

fun formatPriceNumber(price: BigDecimal): String =
    DecimalFormat("0.00", DecimalFormatSymbols(TurkishLocale)).format(price.setScale(2, RoundingMode.HALF_UP))

@Composable
fun priceText(price: BigDecimal): String = stringResource(R.string.phone_price_try, formatPriceNumber(price))

@Composable
fun distanceText(meters: Double): String =
    if (meters < 1000) {
        stringResource(R.string.phone_distance_m, ((meters / 10).roundToInt() * 10).coerceAtLeast(0))
    } else {
        stringResource(R.string.phone_distance_km, oneDecimal(meters / 1000.0))
    }

@Composable
fun durationText(d: Duration): String {
    val h = d.toHours()
    val m = d.toMinutes() % 60
    return if (h > 0) stringResource(R.string.phone_duration_h_m, h.toInt(), m.toInt()) else stringResource(R.string.phone_duration_m, m.toInt())
}

@Composable
fun speedText(kmh: Double): String = stringResource(R.string.phone_speed_kmh, oneDecimal(kmh))

@Composable
fun fuelTypeLabel(type: FuelType): String = stringResource(
    when (type) {
        FuelType.GASOLINE -> R.string.phone_fuel_gasoline
        FuelType.DIESEL -> R.string.phone_fuel_diesel
        FuelType.LPG -> R.string.phone_fuel_lpg
    },
)

@Composable
fun fuelSortLabel(sort: FuelSort): String = stringResource(
    when (sort) {
        FuelSort.NEAREST -> R.string.phone_fuel_sort_nearest
        FuelSort.CHEAPEST -> R.string.phone_fuel_sort_cheapest
        FuelSort.PREFERRED_BRAND -> R.string.phone_fuel_sort_brand
        FuelSort.BALANCED -> R.string.phone_fuel_sort_balanced
    },
)

@Composable
fun priceKindLabel(kind: PriceKind): String = stringResource(
    when (kind) {
        PriceKind.STATION -> R.string.phone_price_kind_station
        PriceKind.BRAND_DISTRICT -> R.string.phone_price_kind_brand
        PriceKind.REGIONAL_AVERAGE -> R.string.phone_price_kind_regional
    },
)

@Composable
fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.AUTO -> R.string.phone_theme_auto
        ThemeMode.DARK -> R.string.phone_theme_dark
        ThemeMode.LIGHT -> R.string.phone_theme_light
    },
)

@Composable
fun alertFrequencyLabel(f: AlertFrequency): String = stringResource(
    when (f) {
        AlertFrequency.OFF -> R.string.phone_alert_off
        AlertFrequency.IMPORTANT_ONLY -> R.string.phone_alert_important
        AlertFrequency.NORMAL -> R.string.phone_alert_normal
    },
)

@Composable
fun motionLabel(m: MotionState): String = stringResource(
    when (m) {
        MotionState.PARKED -> R.string.phone_motion_parked
        MotionState.STOPPED_UNCONFIRMED -> R.string.phone_motion_stopped
        MotionState.MOVING -> R.string.phone_motion_moving
        MotionState.UNKNOWN -> R.string.phone_motion_unknown
    },
)

@Composable
fun spotifyStateLabel(s: SpotifyConnectionState): String = stringResource(
    when (s) {
        SpotifyConnectionState.NOT_CONFIGURED -> R.string.phone_spotify_state_not_configured
        SpotifyConnectionState.SPOTIFY_NOT_INSTALLED -> R.string.phone_spotify_state_not_installed
        SpotifyConnectionState.DISCONNECTED -> R.string.phone_spotify_state_disconnected
        SpotifyConnectionState.CONNECTING -> R.string.phone_spotify_state_connecting
        SpotifyConnectionState.CONNECTED -> R.string.phone_spotify_state_connected
        SpotifyConnectionState.AUTH_REQUIRED -> R.string.phone_spotify_state_auth
        SpotifyConnectionState.PREMIUM_REQUIRED -> R.string.phone_spotify_state_premium
        SpotifyConnectionState.ERROR -> R.string.phone_spotify_state_error
    },
)

@Composable
fun weatherLabel(c: WeatherCondition): String = stringResource(
    when (c) {
        WeatherCondition.CLEAR -> R.string.phone_wx_clear
        WeatherCondition.PARTLY_CLOUDY -> R.string.phone_wx_partly_cloudy
        WeatherCondition.CLOUDY -> R.string.phone_wx_cloudy
        WeatherCondition.FOG -> R.string.phone_wx_fog
        WeatherCondition.DRIZZLE -> R.string.phone_wx_drizzle
        WeatherCondition.RAIN -> R.string.phone_wx_rain
        WeatherCondition.HEAVY_RAIN -> R.string.phone_wx_heavy_rain
        WeatherCondition.FREEZING_RAIN -> R.string.phone_wx_freezing_rain
        WeatherCondition.SNOW -> R.string.phone_wx_snow
        WeatherCondition.HEAVY_SNOW -> R.string.phone_wx_heavy_snow
        WeatherCondition.THUNDERSTORM -> R.string.phone_wx_thunder
        WeatherCondition.UNKNOWN -> R.string.phone_wx_unknown
    },
)

fun weatherIcon(c: WeatherCondition, isDay: Boolean): ImageVector = when (c) {
    WeatherCondition.CLEAR -> if (isDay) InnovaIcons.Sun else InnovaIcons.Night
    WeatherCondition.PARTLY_CLOUDY -> InnovaIcons.PartlyCloudy
    WeatherCondition.CLOUDY -> InnovaIcons.Cloud
    WeatherCondition.FOG -> InnovaIcons.Fog
    WeatherCondition.DRIZZLE -> InnovaIcons.Drizzle
    WeatherCondition.RAIN, WeatherCondition.HEAVY_RAIN, WeatherCondition.FREEZING_RAIN -> InnovaIcons.Rain
    WeatherCondition.SNOW, WeatherCondition.HEAVY_SNOW -> InnovaIcons.Snow
    WeatherCondition.THUNDERSTORM -> InnovaIcons.Thunder
    WeatherCondition.UNKNOWN -> InnovaIcons.Cloud
}

/** Brand keys from `FuelStation.brand` that the user can mark as preferred, with display names. */
val FuelBrands: List<Pair<String, String>> = listOf(
    "opet" to "Opet",
    "po" to "Petrol Ofisi",
    "shell" to "Shell",
    "bp" to "BP",
    "totalenergies" to "TotalEnergies",
    "tp" to "TP",
    "aytemiz" to "Aytemiz",
)
