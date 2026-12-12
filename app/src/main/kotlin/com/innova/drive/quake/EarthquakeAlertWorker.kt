package com.innova.drive.quake

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.innova.drive.MainActivity
import com.innova.drive.R
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.EarthquakeAlert
import com.innova.drive.core.model.EarthquakeAlertPoller
import com.innova.drive.core.model.EarthquakeAlertThreshold
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * Periodic post-event earthquake check (AFAD + Kandilli via [EarthquakeAlertPoller]). This is NOT an early-warning
 * system; every notification says so. Location: a fresh/cached fix when the platform allows it in the background,
 * otherwise the last coarse area (rounded to ~10 km) remembered on this device only.
 */
class EarthquakeAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun poller(): EarthquakeAlertPoller
        fun settings(): SettingsRepository
        fun location(): LocationProvider
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java)
        val settings = deps.settings().settings.first()
        if (!settings.earthquakeAlertsEnabled) return Result.success()
        val near = currentArea(deps.location()) ?: return Result.success()
        val threshold = EarthquakeAlertThreshold(
            minMagnitude = settings.earthquakeMinMagnitude,
            maxDistanceKm = settings.earthquakeMaxDistanceKm,
        )
        val result = deps.poller().pollOnce(near, threshold)
        result.newAlerts.forEach { notify(it) }
        return if (result.shouldRetry) Result.retry() else Result.success()
    }

    private suspend fun currentArea(location: LocationProvider): GeoPoint? {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Battery: a coarse area is enough, so the worker never turns on GPS while an area is known. The newest fix
        // the system already has is used; a fresh (network-level) fix only before the very first area exists.
        val fix = location.lastKnownLocation()?.point
            ?: if (prefs.contains(KEY_LAT)) null
            else when (val r = location.currentLocation(maxAgeMs = 24 * 60 * 60_000L, timeoutMs = 8_000)) {
                is DataResult.Success -> r.data.point
                is DataResult.Error -> r.cached?.point
            }
        if (fix != null) {
            // Coarse only: one decimal (~11 km) is plenty for a 200 km radius and keeps no precise trace.
            val lat = (fix.latitude * 10).roundToInt() / 10.0
            val lon = (fix.longitude * 10).roundToInt() / 10.0
            prefs.edit().putFloat(KEY_LAT, lat.toFloat()).putFloat(KEY_LON, lon.toFloat()).apply()
            return GeoPoint(lat, lon)
        }
        if (!prefs.contains(KEY_LAT)) return null
        return GeoPoint(prefs.getFloat(KEY_LAT, 0f).toDouble(), prefs.getFloat(KEY_LON, 0f).toDouble())
    }

    private fun notify(alert: EarthquakeAlert) {
        val ctx = applicationContext
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        ensureChannel(ctx)
        val e = alert.event
        val time = TIME.format(e.time.atZone(ZoneId.of("Europe/Istanbul")))
        val title = ctx.getString(
            R.string.quake_notification_title,
            String.format(Locale.forLanguageTag("tr"), "%.1f", e.magnitude),
            e.place,
        )
        val distance = e.distanceKm?.let { ctx.getString(R.string.quake_notification_distance, it.roundToInt()) }.orEmpty()
        val body = listOf(time, distance).filter { it.isNotEmpty() }.joinToString(" · ")
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(ctx.getString(R.string.quake_notification_source))
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(e.id.hashCode(), n)
        } catch (se: SecurityException) {
            // Permission revoked between check and post: nothing to do.
        }
    }

    companion object {
        private const val UNIQUE = "earthquake-alerts"
        private const val CHANNEL = "earthquake"
        private const val PREFS = "innova_quake_area"
        private const val KEY_LAT = "lat"
        private const val KEY_LON = "lon"
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")

        /** Enqueue or cancel according to the user's setting. WorkManager's minimum period is 15 min. */
        fun schedule(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(UNIQUE)
                return
            }
            val request = PeriodicWorkRequestBuilder<EarthquakeAlertWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.quake_channel_name), NotificationManager.IMPORTANCE_HIGH),
            )
        }
    }
}
