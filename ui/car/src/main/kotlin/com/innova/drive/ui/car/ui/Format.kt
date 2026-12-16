package com.innova.drive.ui.car.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.innova.drive.core.design.icons.InnovaIcons
import com.innova.drive.core.model.CongestionLevel
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.ui.car.R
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

internal val TurkishLocale: Locale = Locale.forLanguageTag("tr-TR")

/** Time zone used for all clock/"updated at" labels; tests pin it for deterministic screenshots. */
internal val LocalCarZone = staticCompositionLocalOf<ZoneId> { ZoneId.systemDefault() }

/** Low-data mode: no artwork/thumbnail downloads. */
internal val LocalLowDataMode = staticCompositionLocalOf { false }

private val HourMinute: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun formatClock(instant: Instant, zone: ZoneId): String = HourMinute.withZone(zone).format(instant)

/**
 * Current time of the car UI (the frame's minute ticker; tests pin it), as a state: only composables that read
 * [carNow] recompose when the minute changes, not the frame that provides it. Null value → system clock.
 */
internal val LocalCarClock = staticCompositionLocalOf<State<Instant?>> { mutableStateOf(null) }

/** The frame clock's current minute, or null when no clock is provided. Recomposes the caller once a minute. */
@Composable
@ReadOnlyComposable
internal fun carNow(): Instant? = LocalCarClock.current.value

private val DayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", TurkishLocale)

/** "14:26" for today, "9 Ara 14:26" for any other day, so an old price/record never looks current. */
internal fun formatUpdated(instant: Instant, zone: ZoneId, now: Instant): String {
    val sameDay = instant.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()
    return if (sameDay) formatClock(instant, zone) else DayMonth.withZone(zone).format(instant) + " " + formatClock(instant, zone)
}

@Composable
internal fun updatedText(instant: Instant): String =
    formatUpdated(instant, LocalCarZone.current, carNow() ?: Instant.now())

/** "43,62" — 2 decimals, Turkish separators. */
internal fun formatPriceNumber(price: BigDecimal): String {
    val df = DecimalFormat("0.00", DecimalFormatSymbols(TurkishLocale))
    return df.format(price.setScale(2, RoundingMode.HALF_UP))
}

@Composable
internal fun priceText(price: BigDecimal): String = stringResource(R.string.car_price_try, formatPriceNumber(price))

/**
 * "43,48 ₺" as one string (one semantic text) whose unit is smaller and dimmer than the number: v4 numerals are the
 * hero, units are annotations.
 */
@Composable
internal fun priceAnnotated(price: BigDecimal, unitScale: Float = 0.5f): androidx.compose.ui.text.AnnotatedString {
    val full = priceText(price)
    val number = formatPriceNumber(price)
    val unitColor = com.innova.drive.core.design.theme.InnovaTheme.colors.textSecondary
    return androidx.compose.ui.text.buildAnnotatedString {
        append(full)
        val i = full.indexOf(number)
        val unitStart = if (i >= 0) i + number.length else full.length
        if (unitStart < full.length) {
            addStyle(
                androidx.compose.ui.text.SpanStyle(fontSize = androidx.compose.ui.unit.TextUnit(unitScale, androidx.compose.ui.unit.TextUnitType.Em), color = unitColor, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                unitStart,
                full.length,
            )
        }
    }
}

@Composable
internal fun distanceText(meters: Double): String =
    if (meters < 1000) {
        stringResource(R.string.car_distance_m, ((meters / 10).roundToInt() * 10).coerceAtLeast(0))
    } else {
        stringResource(R.string.car_distance_km, oneDecimal(meters / 1000.0))
    }

internal fun oneDecimal(value: Double): String = String.format(TurkishLocale, "%.1f", value)

@Composable
internal fun durationText(d: Duration): String {
    val h = d.toHours()
    val m = d.toMinutes() % 60
    return if (h > 0) stringResource(R.string.car_duration_h_m, h.toInt(), m.toInt()) else stringResource(R.string.car_duration_m, m.toInt())
}

@Composable
internal fun minutesText(minutes: Long): String = durationText(Duration.ofMinutes(minutes))

@Composable
internal fun fuelTypeLabel(type: FuelType): String = stringResource(
    when (type) {
        FuelType.GASOLINE -> R.string.car_fuel_gasoline
        FuelType.DIESEL -> R.string.car_fuel_diesel
        FuelType.LPG -> R.string.car_fuel_lpg
    },
)

@Composable
internal fun priceKindLabel(kind: PriceKind): String = stringResource(
    when (kind) {
        PriceKind.STATION -> R.string.car_fuel_kind_station
        PriceKind.BRAND_DISTRICT -> R.string.car_fuel_kind_brand
        PriceKind.REGIONAL_AVERAGE -> R.string.car_fuel_kind_regional
    },
)

@Composable
internal fun conditionLabel(c: WeatherCondition): String = stringResource(
    when (c) {
        WeatherCondition.CLEAR -> R.string.car_cond_clear
        WeatherCondition.PARTLY_CLOUDY -> R.string.car_cond_partly_cloudy
        WeatherCondition.CLOUDY -> R.string.car_cond_cloudy
        WeatherCondition.FOG -> R.string.car_cond_fog
        WeatherCondition.DRIZZLE -> R.string.car_cond_drizzle
        WeatherCondition.RAIN -> R.string.car_cond_rain
        WeatherCondition.HEAVY_RAIN -> R.string.car_cond_heavy_rain
        WeatherCondition.FREEZING_RAIN -> R.string.car_cond_freezing_rain
        WeatherCondition.SNOW -> R.string.car_cond_snow
        WeatherCondition.HEAVY_SNOW -> R.string.car_cond_heavy_snow
        WeatherCondition.THUNDERSTORM -> R.string.car_cond_thunderstorm
        WeatherCondition.UNKNOWN -> R.string.car_cond_unknown
    },
)

internal fun conditionIcon(c: WeatherCondition, isDay: Boolean = true): ImageVector = when (c) {
    WeatherCondition.CLEAR -> if (isDay) InnovaIcons.Sun else InnovaIcons.Night
    WeatherCondition.PARTLY_CLOUDY -> InnovaIcons.PartlyCloudy
    WeatherCondition.CLOUDY -> InnovaIcons.Cloud
    WeatherCondition.FOG -> InnovaIcons.Fog
    WeatherCondition.DRIZZLE -> InnovaIcons.Drizzle
    WeatherCondition.RAIN, WeatherCondition.HEAVY_RAIN -> InnovaIcons.Rain
    WeatherCondition.FREEZING_RAIN, WeatherCondition.SNOW, WeatherCondition.HEAVY_SNOW -> InnovaIcons.Snow
    WeatherCondition.THUNDERSTORM -> InnovaIcons.Thunder
    WeatherCondition.UNKNOWN -> InnovaIcons.Cloud
}

@Composable
internal fun riskLabel(level: RoadRiskLevel): String = stringResource(
    when (level) {
        RoadRiskLevel.NONE -> R.string.car_risk_none
        RoadRiskLevel.LOW -> R.string.car_risk_low
        RoadRiskLevel.MODERATE -> R.string.car_risk_moderate
        RoadRiskLevel.HIGH -> R.string.car_risk_high
    },
)

@Composable
internal fun congestionLabel(level: CongestionLevel): String = stringResource(
    when (level) {
        CongestionLevel.FREE -> R.string.car_congestion_free
        CongestionLevel.LIGHT -> R.string.car_congestion_light
        CongestionLevel.MODERATE -> R.string.car_congestion_moderate
        CongestionLevel.HEAVY -> R.string.car_congestion_heavy
        CongestionLevel.STANDSTILL -> R.string.car_congestion_standstill
        CongestionLevel.UNKNOWN -> R.string.car_congestion_unknown
    },
)

@Composable
internal fun placeCategoryLabel(c: PlaceCategory): String = stringResource(
    when (c) {
        PlaceCategory.FUEL -> R.string.car_place_fuel
        PlaceCategory.RESTAURANT -> R.string.car_place_restaurant
        PlaceCategory.REST_AREA -> R.string.car_place_rest_area
        PlaceCategory.PARKING -> R.string.car_place_parking
        PlaceCategory.SUPERMARKET -> R.string.car_place_supermarket
        PlaceCategory.PHARMACY -> R.string.car_place_pharmacy
        PlaceCategory.HOSPITAL -> R.string.car_place_hospital
        PlaceCategory.TIRE_SHOP -> R.string.car_place_tire
        PlaceCategory.CAR_REPAIR -> R.string.car_place_repair
        PlaceCategory.EV_CHARGING -> R.string.car_place_ev
        PlaceCategory.CAFE -> R.string.car_place_cafe
    },
)

internal fun placeCategoryIcon(c: PlaceCategory): ImageVector = when (c) {
    PlaceCategory.FUEL -> InnovaIcons.Fuel
    PlaceCategory.RESTAURANT -> InnovaIcons.Restaurant
    PlaceCategory.REST_AREA -> InnovaIcons.RestArea
    PlaceCategory.PARKING -> InnovaIcons.Parking
    PlaceCategory.SUPERMARKET -> InnovaIcons.Market
    PlaceCategory.PHARMACY -> InnovaIcons.Pharmacy
    PlaceCategory.HOSPITAL -> InnovaIcons.Hospital
    PlaceCategory.TIRE_SHOP -> InnovaIcons.Tire
    PlaceCategory.CAR_REPAIR -> InnovaIcons.Repair
    PlaceCategory.EV_CHARGING -> InnovaIcons.EvCharging
    PlaceCategory.CAFE -> InnovaIcons.Cafe
}

@Composable
internal fun compassLabel(bearing: Float): String {
    val idx = (((bearing % 360 + 360) % 360 + 22.5f) / 45f).toInt() % 8
    return stringResource(
        listOf(
            R.string.car_dir_n, R.string.car_dir_ne, R.string.car_dir_e, R.string.car_dir_se,
            R.string.car_dir_s, R.string.car_dir_sw, R.string.car_dir_w, R.string.car_dir_nw,
        )[idx],
    )
}

/** "1,2 B" style compact counts for view numbers (bin / milyon / milyar). */
@Composable
internal fun compactCount(n: Long): String = when {
    n >= 1_000_000_000 -> stringResource(R.string.car_count_billion, oneDecimal(n / 1e9))
    n >= 1_000_000 -> stringResource(R.string.car_count_million, oneDecimal(n / 1e6))
    n >= 1_000 -> stringResource(R.string.car_count_thousand, oneDecimal(n / 1e3))
    else -> n.toString()
}

// ---------------- Guidance readouts (navigation only; additive, the generic helpers above stay as they are)

/**
 * Guidance distance as (number, isKm): 10 m steps below 300 m, 50 m steps below 1 km, then "1,0"–"99,9" km with a
 * Turkish decimal comma and whole km from 100 km. A value that rounds to 1000 m is shown as "1,0 km", never "1000 m".
 * Pure.
 */
internal fun navDistanceParts(meters: Double): Pair<String, Boolean> {
    val m = meters.coerceAtLeast(0.0)
    val rounded = if (m < 300) (m / 10).roundToInt() * 10 else (m / 50).roundToInt() * 50
    if (rounded < 1000) return rounded.toString() to false
    val km = m / 1000.0
    return (if (km >= 99.95) km.roundToInt().toString() else oneDecimal(km)) to true
}

@Composable
internal fun navDistanceText(meters: Double): String {
    val (n, km) = navDistanceParts(meters)
    return stringResource(if (km) R.string.car_navi_dist_km else R.string.car_navi_dist_m, n)
}

/**
 * Whole minutes left until [arrival] as the two clocks on screen show them: minute of [arrival] − minute of [now] in
 * [zone], so "14:26" and "12 dk" never disagree with the status clock; at least 1 while time remains. Pure.
 */
internal fun navRemainingMinutes(arrival: Instant, now: Instant, zone: ZoneId): Long {
    if (!arrival.isAfter(now)) return 0
    val a = arrival.atZone(zone).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
    val n = now.atZone(zone).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
    return Duration.between(n, a).toMinutes().coerceAtLeast(1)
}

/** "12 dk", "1 sa 5 dk", "2 sa". */
@Composable
internal fun navMinutesText(minutes: Long): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0L -> stringResource(R.string.car_navi_dur_m, m.toInt())
        m == 0L -> stringResource(R.string.car_navi_dur_h, h.toInt())
        else -> stringResource(R.string.car_navi_dur_h_m, h.toInt(), m.toInt())
    }
}
