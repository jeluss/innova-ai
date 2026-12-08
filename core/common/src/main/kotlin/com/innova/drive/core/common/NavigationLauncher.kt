package com.innova.drive.core.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.innova.drive.core.model.NavigationTarget
import java.util.Locale

/**
 * Builds intents that hand a destination to Google Maps (or any geo: handler).
 * Google Maps is never re-implemented; we only ask it to navigate.
 */
object NavigationIntents {
    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

    /** Turn-by-turn navigation in Google Maps (works on phone; AA Maps picks up the session). */
    fun googleMapsNavigation(target: NavigationTarget): Intent {
        val uri = Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f&mode=d", target.location.latitude, target.location.longitude))
        return Intent(Intent.ACTION_VIEW, uri).setPackage(GOOGLE_MAPS_PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Generic geo: intent for alternative map apps. */
    fun genericGeo(target: NavigationTarget): Intent {
        val label = Uri.encode(target.name)
        val uri = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", target.location.latitude, target.location.longitude, target.location.latitude, target.location.longitude, label))
        return Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Android Auto car-app navigation intent URI (CarContext.ACTION_NAVIGATE, "geo:" scheme). */
    fun carNavigationUri(target: NavigationTarget): Uri =
        Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f", target.location.latitude, target.location.longitude))

    fun isGoogleMapsInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(GOOGLE_MAPS_PACKAGE, 0); true
    } catch (_: Exception) { false }

    /** Starts navigation on phone side, falling back to any geo handler. Returns false if nothing can handle it. */
    fun launch(context: Context, target: NavigationTarget): Boolean {
        val candidates = listOf(googleMapsNavigation(target), genericGeo(target))
        for (intent in candidates) {
            if (intent.resolveActivity(context.packageManager) != null) {
                return runCatching { context.startActivity(intent) }.isSuccess
            }
        }
        return false
    }
}
