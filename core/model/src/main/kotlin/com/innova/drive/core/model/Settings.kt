package com.innova.drive.core.model

import java.math.BigDecimal

enum class ThemeMode { AUTO, DARK, LIGHT }

/** User-selectable accent colour of the UI (selection bars, active icons, progress, the one call to action). */
enum class AccentColor { AMBER, PURPLE, BLUE, RED, YELLOW, GREEN }
enum class AlertFrequency { OFF, IMPORTANT_ONLY, NORMAL }
enum class MediaSource { RADIO, LOCAL, SPOTIFY, TV, YOUTUBE }

data class AppSettings(
    val languageTag: String = "tr",
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val accentColor: AccentColor = AccentColor.BLUE,
    val defaultFuelType: FuelType = FuelType.GASOLINE,
    val fuelSort: FuelSort = FuelSort.NEAREST,
    val preferredBrands: Set<String> = emptySet(),
    val tankCapacityLiters: Double = 50.0,
    /** L/100 km, user-entered. Elantra CN7 1.6 MPI mixed ~6.5. */
    val consumptionLPer100Km: Double = 6.5,
    val lowDataMode: Boolean = false,
    val tripRecordingEnabled: Boolean = true,
    val breakReminderMinutes: Int = 120,
    val voiceAlertsEnabled: Boolean = true,
    val alertFrequency: AlertFrequency = AlertFrequency.IMPORTANT_ONLY,
    val longTripMode: Boolean = false,
    val winterMode: Boolean = false,
    val reduceAnimations: Boolean = false,
    val lastMediaSource: MediaSource = MediaSource.RADIO,
    val resumePlaybackOnConnect: Boolean = true,
    /** Unused since 2026-12-17: the full car screen is always on (kept for stored-settings compatibility). */
    val advancedCarScreenEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val demoMode: Boolean = false,
    /** Post-event earthquake notifications (AFAD/Kandilli). Not an early-warning system. */
    val earthquakeAlertsEnabled: Boolean = true,
    val earthquakeMinMagnitude: Double = EarthquakeAlertThreshold.DEFAULT_MIN_MAGNITUDE,
    val earthquakeMaxDistanceKm: Double = EarthquakeAlertThreshold.DEFAULT_MAX_DISTANCE_KM,
    /** OSM speed-limit display on car/phone screens. */
    val speedLimitEnabled: Boolean = true,
    /** Save the car's position automatically when Android Auto disconnects ("Arabam nerede?"). */
    val autoSaveParking: Boolean = true,
    /** On Android Auto connect: warn about estimated road-weather risk here and at saved Ev/İş places. */
    val preTripWeatherAlerts: Boolean = true,
    // ---- Navigation (phone Ayarlar › Navigasyon)
    val navAvoids: Set<RouteAvoid> = emptySet(),
    val navRouteType: NavRouteType = NavRouteType.FAST,
    val navVoiceGuidance: Boolean = true,
    /** Speed-camera warnings during guidance (OSM). Explicit opt-in, off by default (KTY md. 101, API_RESEARCH §11.4). */
    val navSpeedCameras: Boolean = false,
    val navBuildings3d: Boolean = true,
    val navMapTheme: NavMapTheme = NavMapTheme.AUTO,
)

/** Roads to avoid when routing (TomTom `avoids`). */
enum class RouteAvoid(val tomtom: String) { TOLL_ROADS("tollRoads"), MOTORWAYS("motorways"), FERRIES("ferries"), UNPAVED("unpavedRoads"), TUNNELS("tunnels") }

/** TomTom `routeType`: fastest, shorter, or fuel-efficient. */
enum class NavRouteType(val tomtom: String) { FAST("fast"), SHORT("short"), EFFICIENT("efficient") }

/** Map colours: follow the car/phone night mode, or always dark / light. */
enum class NavMapTheme { AUTO, DARK, LIGHT }

/** Keys for secrets kept encrypted with Android Keystore. Never logged. */
enum class SecretKey { TOMTOM_API_KEY, YOUTUBE_API_KEY, SPOTIFY_CLIENT_ID, YANDEX_API_KEY }

interface SettingsRepository {
    val settings: kotlinx.coroutines.flow.Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

interface SecretStore {
    suspend fun get(key: SecretKey): String?
    suspend fun put(key: SecretKey, value: String?)
    fun observeConfigured(): kotlinx.coroutines.flow.Flow<Set<SecretKey>>
}

/** Pure fuel cost math. */
object FuelMath {
    fun litersFor(amountTry: BigDecimal, pricePerLiter: BigDecimal): Double =
        if (pricePerLiter.signum() <= 0) 0.0 else amountTry.toDouble() / pricePerLiter.toDouble()

    fun costFor(liters: Double, pricePerLiter: BigDecimal): BigDecimal =
        pricePerLiter.multiply(BigDecimal.valueOf(liters)).setScale(2, java.math.RoundingMode.HALF_UP)

    fun tripCost(distanceKm: Double, consumptionLPer100Km: Double, pricePerLiter: BigDecimal): BigDecimal =
        costFor(distanceKm * consumptionLPer100Km / 100.0, pricePerLiter)
}
