package com.innova.drive.car.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import com.innova.drive.car.R
import com.innova.drive.core.common.NavigationIntents
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.NavigationTarget
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.WeatherCondition
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Locale-aware formatting for car rows (Turkish by default). */
internal object CarFormat {
    private val TR = Locale.forLanguageTag("tr-TR")
    private val time = DateTimeFormatter.ofPattern("HH:mm", TR)
    private val dateTime = DateTimeFormatter.ofPattern("dd.MM HH:mm", TR)

    fun distance(meters: Double): String = if (meters < 1_000) {
        "${(Math.round(meters / 10.0) * 10).coerceAtLeast(0)} m"
    } else {
        decimal(meters / 1_000.0, 1) + " km"
    }

    fun decimal(value: Double, digits: Int): String = NumberFormat.getNumberInstance(TR).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(value)

    fun price(value: BigDecimal): String = NumberFormat.getNumberInstance(TR).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value.setScale(2, RoundingMode.HALF_UP))

    fun integer(value: Double): String = Math.round(value).toString()

    /** "14:26" today, "07.12 14:26" otherwise. */
    fun timestamp(instant: Instant, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val dt = instant.atZone(zone)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return if (dt.toLocalDate() == today) time.format(dt) else dateTime.format(dt)
    }

    fun hour(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String = time.format(instant.atZone(zone))

    fun duration(context: Context, d: Duration): String {
        val totalMinutes = d.toMinutes().coerceAtLeast(0)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) {
            context.getString(R.string.car_duration_hm, hours.toInt(), minutes.toInt())
        } else {
            context.getString(R.string.car_duration_m, minutes.toInt())
        }
    }

    fun coordinate(value: Double): String = String.format(Locale.US, "%.5f", value)
}

@StringRes
internal fun FuelType.labelRes(): Int = when (this) {
    FuelType.GASOLINE -> R.string.fuel_gasoline
    FuelType.DIESEL -> R.string.fuel_diesel
    FuelType.LPG -> R.string.fuel_lpg
}

@StringRes
internal fun PriceKind.labelRes(): Int = when (this) {
    PriceKind.STATION -> R.string.price_kind_station
    PriceKind.BRAND_DISTRICT -> R.string.price_kind_brand_district
    PriceKind.REGIONAL_AVERAGE -> R.string.price_kind_regional
}

@StringRes
internal fun PlaceCategory.labelRes(): Int = when (this) {
    PlaceCategory.FUEL -> R.string.place_fuel
    PlaceCategory.RESTAURANT -> R.string.place_restaurant
    PlaceCategory.REST_AREA -> R.string.place_rest_area
    PlaceCategory.PARKING -> R.string.place_parking
    PlaceCategory.SUPERMARKET -> R.string.place_supermarket
    PlaceCategory.PHARMACY -> R.string.place_pharmacy
    PlaceCategory.HOSPITAL -> R.string.place_hospital
    PlaceCategory.TIRE_SHOP -> R.string.place_tire_shop
    PlaceCategory.CAR_REPAIR -> R.string.place_car_repair
    PlaceCategory.EV_CHARGING -> R.string.place_ev_charging
    PlaceCategory.CAFE -> R.string.place_cafe
}

@DrawableRes
internal fun PlaceCategory.iconRes(): Int = when (this) {
    PlaceCategory.FUEL -> R.drawable.ic_car_fuel
    PlaceCategory.RESTAURANT -> R.drawable.ic_place_restaurant
    PlaceCategory.REST_AREA -> R.drawable.ic_place_rest_area
    PlaceCategory.PARKING -> R.drawable.ic_car_parking
    PlaceCategory.SUPERMARKET -> R.drawable.ic_place_supermarket
    PlaceCategory.PHARMACY -> R.drawable.ic_place_pharmacy
    PlaceCategory.HOSPITAL -> R.drawable.ic_place_hospital
    PlaceCategory.TIRE_SHOP -> R.drawable.ic_place_tire
    PlaceCategory.CAR_REPAIR -> R.drawable.ic_place_repair
    PlaceCategory.EV_CHARGING -> R.drawable.ic_place_ev
    PlaceCategory.CAFE -> R.drawable.ic_place_cafe
}

@StringRes
internal fun RoadRiskLevel.labelRes(): Int = when (this) {
    RoadRiskLevel.NONE -> R.string.risk_none
    RoadRiskLevel.LOW -> R.string.risk_low
    RoadRiskLevel.MODERATE -> R.string.risk_moderate
    RoadRiskLevel.HIGH -> R.string.risk_high
}

@StringRes
internal fun WeatherCondition.labelRes(): Int = when (this) {
    WeatherCondition.CLEAR -> R.string.weather_clear
    WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
    WeatherCondition.CLOUDY -> R.string.weather_cloudy
    WeatherCondition.FOG -> R.string.weather_fog
    WeatherCondition.DRIZZLE -> R.string.weather_drizzle
    WeatherCondition.RAIN -> R.string.weather_rain
    WeatherCondition.HEAVY_RAIN -> R.string.weather_heavy_rain
    WeatherCondition.FREEZING_RAIN -> R.string.weather_freezing_rain
    WeatherCondition.SNOW -> R.string.weather_snow
    WeatherCondition.HEAVY_SNOW -> R.string.weather_heavy_snow
    WeatherCondition.THUNDERSTORM -> R.string.weather_thunderstorm
    WeatherCondition.UNKNOWN -> R.string.weather_unknown
}

/** Maps a typed error to a Turkish sentence for the car screen. */
internal fun AppError.message(context: Context): String = when (this) {
    AppError.NoNetwork -> context.getString(R.string.car_error_no_network)
    AppError.Timeout -> context.getString(R.string.car_error_timeout)
    is AppError.Http -> context.getString(R.string.car_error_http, code)
    is AppError.RateLimited -> context.getString(R.string.car_error_rate_limited)
    is AppError.MissingApiKey -> context.getString(R.string.car_error_missing_key)
    is AppError.InvalidApiKey -> context.getString(R.string.car_error_invalid_key)
    is AppError.PermissionDenied -> context.getString(R.string.car_error_permission)
    AppError.LocationUnavailable -> context.getString(R.string.car_error_location)
    is AppError.Unsupported -> context.getString(R.string.car_error_unsupported)
    AppError.NoData -> context.getString(R.string.car_error_no_data)
    is AppError.Parse -> context.getString(R.string.car_error_parse)
    is AppError.Unknown -> context.getString(R.string.car_error_unknown)
}

/** Host Car API level, or 1 when the handshake has not completed (never throws). */
fun CarContext.safeApiLevel(): Int = try {
    carAppApiLevel
} catch (e: IllegalStateException) {
    1
}

/**
 * Monochrome icon tinted by the host ([CarColor.DEFAULT]), so it has the right contrast in the host's day (light)
 * and night (dark) themes; an untinted white icon would vanish on a light AAOS theme.
 */
internal fun CarContext.icon(@DrawableRes res: Int): CarIcon =
    CarIcon.Builder(IconCompat.createWithResource(this, res)).setTint(CarColor.DEFAULT).build()

/** Host content limit with a conservative fallback (ConstraintManager needs Car API 2). */
internal fun CarContext.contentLimit(type: Int, fallback: Int): Int {
    if (safeApiLevel() < 2) return fallback
    return try {
        getCarService(ConstraintManager::class.java).getContentLimit(type).takeIf { it > 0 } ?: fallback
    } catch (e: RuntimeException) {
        fallback
    }
}

internal fun CarContext.listLimit(): Int = contentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST, DEFAULT_LIST_LIMIT)
internal fun CarContext.gridLimit(): Int = contentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_GRID, DEFAULT_GRID_LIMIT)
internal fun CarContext.paneLimit(): Int = contentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PANE, DEFAULT_PANE_LIMIT)

internal const val DEFAULT_LIST_LIMIT = 6
internal const val DEFAULT_GRID_LIMIT = 6
internal const val DEFAULT_PANE_LIMIT = 4

/**
 * Hands the destination to the car's navigation app (Google Maps on AA) — we never navigate
 * ourselves. Shows a toast if the host refuses.
 */
internal fun CarContext.navigateTo(target: NavigationTarget) {
    if (!startNavigation(target)) {
        CarToast.makeText(this, R.string.car_navigation_failed, CarToast.LENGTH_LONG).show()
    }
}

/**
 * `startCarApp(ACTION_NAVIGATE, geo:…)` — the only way a car app may open the navigation app. False when the host
 * refused (no navigation app, host error, call from the wrong state); never throws.
 */
internal fun CarContext.startNavigation(target: NavigationTarget): Boolean = try {
    startCarApp(Intent(CarContext.ACTION_NAVIGATE, NavigationIntents.carNavigationUri(target)))
    true
} catch (e: HostException) {
    false
} catch (e: SecurityException) {
    false
} catch (e: IllegalStateException) {
    false
}

/**
 * Opens the phone dialer on the car screen (`ACTION_DIAL` + `tel:`, one of the intents `startCarApp` supports).
 * The user still confirms the call; nothing is dialled automatically. Returns false when the number is unusable.
 */
internal fun CarContext.dial(phone: String): Boolean {
    val number = dialableNumber(phone) ?: return false
    try {
        startCarApp(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        return true
    } catch (e: HostException) {
        CarToast.makeText(this, R.string.car_call_failed, CarToast.LENGTH_LONG).show()
    } catch (e: SecurityException) {
        CarToast.makeText(this, R.string.car_call_failed, CarToast.LENGTH_LONG).show()
    } catch (e: IllegalStateException) {
        CarToast.makeText(this, R.string.car_call_failed, CarToast.LENGTH_LONG).show()
    }
    return false
}

/** Digits (and a leading +) of a published phone number; null when fewer than 7 digits remain. */
internal fun dialableNumber(phone: String): String? {
    val trimmed = phone.trim()
    val digits = trimmed.filter { it.isDigit() }
    if (digits.length < 7) return null
    return if (trimmed.startsWith("+")) "+$digits" else digits
}

/** Error state with a retry action (and a permission request when location is missing). */
internal fun CarContext.errorTemplate(
    error: AppError,
    onRetry: () -> Unit,
    onRequestPermission: (() -> Unit)? = null,
): Template {
    val builder = MessageTemplate.Builder(error.message(this))
        .setTitle(getString(R.string.car_error_title))
        .setHeaderAction(Action.BACK)
    if (error is AppError.PermissionDenied && onRequestPermission != null) {
        builder.addAction(Action.Builder().setTitle(getString(R.string.car_action_request_permission)).setOnClickListener(onRequestPermission).build())
    }
    builder.addAction(Action.Builder().setTitle(getString(R.string.car_action_retry)).setOnClickListener(onRetry).build())
    return builder.build()
}
