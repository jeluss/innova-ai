package com.innova.drive.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.SettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * [SettingsRepository] on Preferences DataStore. Every [AppSettings] field is stored under its own key;
 * missing or invalid values fall back to the [AppSettings] defaults, so a corrupted or partially written
 * file never crashes the app (the DataStore corruption handler additionally resets an unreadable file).
 */
@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @SettingsDataStore private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::fromPreferences)
        .distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val updated = transform(fromPreferences(prefs))
            writeTo(prefs, sanitize(updated))
        }
    }

    internal object Keys {
        val LANGUAGE = stringPreferencesKey("language_tag")
        val THEME = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent_color")
        val FUEL_TYPE = stringPreferencesKey("default_fuel_type")
        val FUEL_SORT = stringPreferencesKey("fuel_sort")
        val PREFERRED_BRANDS = stringSetPreferencesKey("preferred_brands")
        val TANK = doublePreferencesKey("tank_capacity_liters")
        val CONSUMPTION = doublePreferencesKey("consumption_l_per_100km")
        val LOW_DATA = booleanPreferencesKey("low_data_mode")
        val TRIP_RECORDING = booleanPreferencesKey("trip_recording_enabled")
        val BREAK_REMINDER = intPreferencesKey("break_reminder_minutes")
        val VOICE_ALERTS = booleanPreferencesKey("voice_alerts_enabled")
        val ALERT_FREQUENCY = stringPreferencesKey("alert_frequency")
        val LONG_TRIP = booleanPreferencesKey("long_trip_mode")
        val WINTER = booleanPreferencesKey("winter_mode")
        val REDUCE_ANIMATIONS = booleanPreferencesKey("reduce_animations")
        val LAST_MEDIA_SOURCE = stringPreferencesKey("last_media_source")
        val RESUME_ON_CONNECT = booleanPreferencesKey("resume_playback_on_connect")
        val ADVANCED_CAR_SCREEN = booleanPreferencesKey("advanced_car_screen_enabled")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
        val QUAKE_ALERTS = booleanPreferencesKey("earthquake_alerts_enabled")
        val QUAKE_MIN_MAG = doublePreferencesKey("earthquake_min_magnitude")
        val QUAKE_MAX_KM = doublePreferencesKey("earthquake_max_distance_km")
        val SPEED_LIMIT = booleanPreferencesKey("speed_limit_enabled")
        val AUTO_PARKING = booleanPreferencesKey("auto_save_parking")
        val PRE_TRIP_WEATHER = booleanPreferencesKey("pre_trip_weather_alerts")
        val NAV_AVOIDS = stringSetPreferencesKey("nav_avoids")
        val NAV_ROUTE_TYPE = stringPreferencesKey("nav_route_type")
        val NAV_VOICE = booleanPreferencesKey("nav_voice_guidance")
        val NAV_CAMERAS = booleanPreferencesKey("nav_speed_cameras")
        val NAV_BUILDINGS = booleanPreferencesKey("nav_buildings_3d")
        val NAV_MAP_THEME = stringPreferencesKey("nav_map_theme")
    }

    internal companion object {
        private val DEFAULTS = AppSettings()
        val TANK_RANGE = 5.0..200.0
        val CONSUMPTION_RANGE = 1.0..40.0
        val BREAK_RANGE = 15..600
        val QUAKE_MAG_RANGE = 2.0..9.0
        val QUAKE_KM_RANGE = 10.0..1500.0

        private inline fun <reified E : Enum<E>> parseEnum(raw: String?, default: E): E =
            raw?.let { r -> enumValues<E>().firstOrNull { it.name == r } } ?: default

        fun fromPreferences(p: Preferences): AppSettings = AppSettings(
            languageTag = p[Keys.LANGUAGE]?.takeIf { it.isNotBlank() && it.length <= 20 } ?: DEFAULTS.languageTag,
            themeMode = parseEnum(p[Keys.THEME], DEFAULTS.themeMode),
            accentColor = parseEnum(p[Keys.ACCENT], DEFAULTS.accentColor),
            defaultFuelType = parseEnum(p[Keys.FUEL_TYPE], DEFAULTS.defaultFuelType),
            fuelSort = parseEnum(p[Keys.FUEL_SORT], DEFAULTS.fuelSort),
            preferredBrands = p[Keys.PREFERRED_BRANDS] ?: DEFAULTS.preferredBrands,
            tankCapacityLiters = p[Keys.TANK]?.takeIf { it.isFinite() && it in TANK_RANGE } ?: DEFAULTS.tankCapacityLiters,
            consumptionLPer100Km = p[Keys.CONSUMPTION]?.takeIf { it.isFinite() && it in CONSUMPTION_RANGE }
                ?: DEFAULTS.consumptionLPer100Km,
            lowDataMode = p[Keys.LOW_DATA] ?: DEFAULTS.lowDataMode,
            tripRecordingEnabled = p[Keys.TRIP_RECORDING] ?: DEFAULTS.tripRecordingEnabled,
            breakReminderMinutes = p[Keys.BREAK_REMINDER]?.takeIf { it == 0 || it in BREAK_RANGE } ?: DEFAULTS.breakReminderMinutes,
            voiceAlertsEnabled = p[Keys.VOICE_ALERTS] ?: DEFAULTS.voiceAlertsEnabled,
            alertFrequency = parseEnum(p[Keys.ALERT_FREQUENCY], DEFAULTS.alertFrequency),
            longTripMode = p[Keys.LONG_TRIP] ?: DEFAULTS.longTripMode,
            winterMode = p[Keys.WINTER] ?: DEFAULTS.winterMode,
            reduceAnimations = p[Keys.REDUCE_ANIMATIONS] ?: DEFAULTS.reduceAnimations,
            lastMediaSource = parseEnum(p[Keys.LAST_MEDIA_SOURCE], DEFAULTS.lastMediaSource),
            resumePlaybackOnConnect = p[Keys.RESUME_ON_CONNECT] ?: DEFAULTS.resumePlaybackOnConnect,
            advancedCarScreenEnabled = p[Keys.ADVANCED_CAR_SCREEN] ?: DEFAULTS.advancedCarScreenEnabled,
            onboardingCompleted = p[Keys.ONBOARDING_DONE] ?: DEFAULTS.onboardingCompleted,
            demoMode = p[Keys.DEMO_MODE] ?: DEFAULTS.demoMode,
            earthquakeAlertsEnabled = p[Keys.QUAKE_ALERTS] ?: DEFAULTS.earthquakeAlertsEnabled,
            earthquakeMinMagnitude = p[Keys.QUAKE_MIN_MAG]?.takeIf { it.isFinite() && it in QUAKE_MAG_RANGE }
                ?: DEFAULTS.earthquakeMinMagnitude,
            earthquakeMaxDistanceKm = p[Keys.QUAKE_MAX_KM]?.takeIf { it.isFinite() && it in QUAKE_KM_RANGE }
                ?: DEFAULTS.earthquakeMaxDistanceKm,
            speedLimitEnabled = p[Keys.SPEED_LIMIT] ?: DEFAULTS.speedLimitEnabled,
            autoSaveParking = p[Keys.AUTO_PARKING] ?: DEFAULTS.autoSaveParking,
            preTripWeatherAlerts = p[Keys.PRE_TRIP_WEATHER] ?: DEFAULTS.preTripWeatherAlerts,
            navAvoids = p[Keys.NAV_AVOIDS]?.mapNotNull { n -> com.innova.drive.core.model.RouteAvoid.entries.firstOrNull { it.name == n } }?.toSet()
                ?: DEFAULTS.navAvoids,
            navRouteType = parseEnum(p[Keys.NAV_ROUTE_TYPE], DEFAULTS.navRouteType),
            navVoiceGuidance = p[Keys.NAV_VOICE] ?: DEFAULTS.navVoiceGuidance,
            navSpeedCameras = p[Keys.NAV_CAMERAS] ?: DEFAULTS.navSpeedCameras,
            navBuildings3d = p[Keys.NAV_BUILDINGS] ?: DEFAULTS.navBuildings3d,
            navMapTheme = parseEnum(p[Keys.NAV_MAP_THEME], DEFAULTS.navMapTheme),
        )

        /** Rejects values outside sane ranges instead of persisting them. */
        fun sanitize(s: AppSettings): AppSettings = s.copy(
            languageTag = s.languageTag.takeIf { it.isNotBlank() && it.length <= 20 } ?: DEFAULTS.languageTag,
            tankCapacityLiters = s.tankCapacityLiters.takeIf { it.isFinite() && it in TANK_RANGE } ?: DEFAULTS.tankCapacityLiters,
            consumptionLPer100Km = s.consumptionLPer100Km.takeIf { it.isFinite() && it in CONSUMPTION_RANGE }
                ?: DEFAULTS.consumptionLPer100Km,
            breakReminderMinutes = s.breakReminderMinutes.takeIf { it == 0 || it in BREAK_RANGE } ?: DEFAULTS.breakReminderMinutes,
            earthquakeMinMagnitude = s.earthquakeMinMagnitude.takeIf { it.isFinite() && it in QUAKE_MAG_RANGE }
                ?: DEFAULTS.earthquakeMinMagnitude,
            earthquakeMaxDistanceKm = s.earthquakeMaxDistanceKm.takeIf { it.isFinite() && it in QUAKE_KM_RANGE }
                ?: DEFAULTS.earthquakeMaxDistanceKm,
            preferredBrands = s.preferredBrands.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet(),
        )

        fun writeTo(p: MutablePreferences, s: AppSettings) {
            p[Keys.LANGUAGE] = s.languageTag
            p[Keys.THEME] = s.themeMode.name
            p[Keys.ACCENT] = s.accentColor.name
            p[Keys.FUEL_TYPE] = s.defaultFuelType.name
            p[Keys.FUEL_SORT] = s.fuelSort.name
            p[Keys.PREFERRED_BRANDS] = s.preferredBrands
            p[Keys.TANK] = s.tankCapacityLiters
            p[Keys.CONSUMPTION] = s.consumptionLPer100Km
            p[Keys.LOW_DATA] = s.lowDataMode
            p[Keys.TRIP_RECORDING] = s.tripRecordingEnabled
            p[Keys.BREAK_REMINDER] = s.breakReminderMinutes
            p[Keys.VOICE_ALERTS] = s.voiceAlertsEnabled
            p[Keys.ALERT_FREQUENCY] = s.alertFrequency.name
            p[Keys.LONG_TRIP] = s.longTripMode
            p[Keys.WINTER] = s.winterMode
            p[Keys.REDUCE_ANIMATIONS] = s.reduceAnimations
            p[Keys.LAST_MEDIA_SOURCE] = s.lastMediaSource.name
            p[Keys.RESUME_ON_CONNECT] = s.resumePlaybackOnConnect
            p[Keys.ADVANCED_CAR_SCREEN] = s.advancedCarScreenEnabled
            p[Keys.ONBOARDING_DONE] = s.onboardingCompleted
            p[Keys.DEMO_MODE] = s.demoMode
            p[Keys.QUAKE_ALERTS] = s.earthquakeAlertsEnabled
            p[Keys.QUAKE_MIN_MAG] = s.earthquakeMinMagnitude
            p[Keys.QUAKE_MAX_KM] = s.earthquakeMaxDistanceKm
            p[Keys.SPEED_LIMIT] = s.speedLimitEnabled
            p[Keys.AUTO_PARKING] = s.autoSaveParking
            p[Keys.PRE_TRIP_WEATHER] = s.preTripWeatherAlerts
            p[Keys.NAV_AVOIDS] = s.navAvoids.map { it.name }.toSet()
            p[Keys.NAV_ROUTE_TYPE] = s.navRouteType.name
            p[Keys.NAV_VOICE] = s.navVoiceGuidance
            p[Keys.NAV_CAMERAS] = s.navSpeedCameras
            p[Keys.NAV_BUILDINGS] = s.navBuildings3d
            p[Keys.NAV_MAP_THEME] = s.navMapTheme.name
        }
    }
}
