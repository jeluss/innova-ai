package com.innova.drive.parking

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.innova.drive.R
import com.innova.drive.core.common.ApplicationScope
import com.innova.drive.core.location.LocationFix
import com.innova.drive.core.location.LocationProvider
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TripRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * "Arabam nerede?": when Android Auto disconnects, saves where the car is. While connected it keeps the latest
 * good fix (the app is visible on the car screen then); on disconnect it tries one fresh fix and otherwise uses
 * that remembered fix if it is recent and accurate enough. If neither exists nothing is saved — never a guess.
 */
@Singleton
class ParkingAutoSaver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val safety: SafetyController,
    private val location: LocationProvider,
    private val trips: TripRepository,
    private val settings: SettingsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var tracker: Job? = null
    @Volatile private var lastGood: LocationFix? = null

    fun start() {
        scope.launch {
            var wasConnected = false
            safety.state.map { it.carConnected }.distinctUntilChanged().collect { connected ->
                if (connected) {
                    startTracking()
                } else {
                    tracker?.cancel()
                    if (wasConnected && settings.settings.first().autoSaveParking) saveNow()
                }
                wasConnected = connected
            }
        }
    }

    private fun startTracking() {
        tracker?.cancel()
        lastGood = null
        tracker = scope.launch {
            while (isActive) {
                (location.currentLocation(maxAgeMs = 30_000, timeoutMs = 10_000) as? DataResult.Success)?.data
                    ?.takeIf(::accurate)?.let { lastGood = it }
                delay(TRACK_INTERVAL_MS)
            }
        }
    }

    private suspend fun saveNow() {
        val fresh = (location.currentLocation(maxAgeMs = 60_000, timeoutMs = 8_000) as? DataResult.Success)?.data
            ?.takeIf(::accurate)
        val fix = fresh ?: lastGood?.takeIf { ageMs(it) <= MAX_FALLBACK_AGE_MS } ?: return
        trips.saveParkedLocation(fix.point, context.getString(R.string.parking_auto_note))
        notifySaved(fix.point)
    }

    private fun accurate(fix: LocationFix): Boolean = (fix.accuracyMeters ?: Float.MAX_VALUE) <= MAX_ACCURACY_M

    private fun ageMs(fix: LocationFix): Long = (SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos) / 1_000_000L

    private fun notifySaved(point: GeoPoint) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.parking_channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
        // Walking navigation back to the car in Google Maps (intent only).
        val coords = String.format(Locale.US, "%.6f,%.6f", point.latitude, point.longitude)
        val walk = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$coords&mode=w"))
            .setPackage("com.google.android.apps.maps")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val target = if (walk.resolveActivity(context.packageManager) != null) walk
        else Intent(Intent.ACTION_VIEW, Uri.parse("geo:$coords?q=$coords")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(context, 7, target, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.parking_saved_title))
            .setContentText(context.getString(R.string.parking_saved_text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        } catch (e: SecurityException) {
            // Permission revoked meanwhile.
        }
    }

    private companion object {
        const val TRACK_INTERVAL_MS = 30_000L
        const val MAX_FALLBACK_AGE_MS = 5 * 60_000L
        const val MAX_ACCURACY_M = 100f
        const val CHANNEL = "parking"
        const val NOTIFICATION_ID = 4711
    }
}
