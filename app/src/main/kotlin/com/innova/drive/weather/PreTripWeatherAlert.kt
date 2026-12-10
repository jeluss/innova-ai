package com.innova.drive.weather

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import androidx.car.app.notification.CarAppExtender
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.innova.drive.MainActivity
import com.innova.drive.R
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.WeatherRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * When Android Auto connects (start of a drive), checks the ESTIMATED road-weather risk (Open-Meteo based, see
 * WeatherRepository) at the current position and at the saved Ev/İş places, and posts one notification if any risk
 * is MODERATE or HIGH. At most once per [MIN_INTERVAL_MS]. The text always says "tahmini". No data → no alert.
 */
@Singleton
class PreTripWeatherAlert @Inject constructor(
    @ApplicationContext private val context: Context,
    private val safety: SafetyController,
    private val location: LocationProvider,
    private val weather: WeatherRepository,
    private val favorites: FavoriteLocationRepository,
    private val settings: SettingsRepository,
    private val time: TimeSource,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            safety.state.map { it.carConnected }.distinctUntilChanged().collect { connected ->
                if (connected && settings.settings.first().preTripWeatherAlerts) check()
            }
        }
    }

    private suspend fun check() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = time.nowMillis()
        if (now - prefs.getLong(KEY_LAST, 0L) < MIN_INTERVAL_MS) return

        val places = buildList {
            (location.currentLocation(maxAgeMs = 10 * 60_000L, timeoutMs = 10_000) as? DataResult.Success)?.data?.point
                ?.let { add(Place(R.string.weather_alert_place_here, it)) }
            favorites.favorites.first().forEach { fav ->
                when (fav.kind) {
                    FavoriteKind.HOME -> add(Place(R.string.weather_alert_place_home, fav.location))
                    FavoriteKind.WORK -> add(Place(R.string.weather_alert_place_work, fav.location))
                    else -> Unit
                }
            }
        }
        val findings = places.mapNotNull { place ->
            val report = (weather.weather(place.point) as? DataResult.Success)?.data ?: return@mapNotNull null
            worstRisk(report.risk)?.let { (riskRes, level) -> Finding(place, riskRes, level) }
        }
        if (findings.isEmpty()) return
        prefs.edit().putLong(KEY_LAST, now).apply()
        notify(findings)
    }

    /** Highest of the four estimated risks, if at least MODERATE. */
    private fun worstRisk(r: RoadRiskEstimate): Pair<Int, RoadRiskLevel>? = listOf(
        R.string.weather_alert_risk_icing to r.icing,
        R.string.weather_alert_risk_fog to r.fog,
        R.string.weather_alert_risk_wind to r.wind,
        R.string.weather_alert_risk_rain to r.heavyPrecipitation,
    ).filter { it.second >= RoadRiskLevel.MODERATE }.maxByOrNull { it.second.ordinal }

    private fun notify(findings: List<Finding>) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.weather_alert_channel), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val lines = findings.map { f ->
            context.getString(
                if (f.level == RoadRiskLevel.HIGH) R.string.weather_alert_line_high else R.string.weather_alert_line_moderate,
                context.getString(f.place.label),
                context.getString(f.risk),
            )
        }
        val title = context.getString(R.string.weather_alert_title)
        val text = lines.joinToString("\n") + "\n" + context.getString(R.string.weather_alert_disclaimer)
        val open = PendingIntent.getActivity(
            context, 8, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            // Also shown on the car screen by hosts that support car-app notifications.
            .extend(CarAppExtender.Builder().setContentTitle(title).setContentText(lines.first()).build())
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        } catch (e: SecurityException) {
            // Permission revoked meanwhile.
        }
    }

    private data class Place(@StringRes val label: Int, val point: GeoPoint)
    private data class Finding(val place: Place, @StringRes val risk: Int, val level: RoadRiskLevel)

    private companion object {
        const val PREFS = "innova_pretrip_weather"
        const val KEY_LAST = "last_alert"
        const val MIN_INTERVAL_MS = 3 * 60 * 60_000L
        const val CHANNEL = "road_weather"
        const val NOTIFICATION_ID = 4712
    }
}
