package com.innova.drive.ui.phone.video

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Intents for the keyless media features. All return false instead of crashing when nothing handles them. */
object MediaIntents {
    const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    /** Official YouTube app search (ACTION_SEARCH), falling back to youtube.com search in the browser. */
    fun youTubeSearch(context: Context, query: String): Boolean {
        val q = query.trim()
        val app = Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE_PACKAGE).putExtra(SearchManager.QUERY, q)
        if (start(context, app)) return true
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)))
        return start(context, web)
    }

    /** System screen where the user enables the media-session listener ("Bildirim erişimi"). */
    fun notificationAccessSettings(context: Context, listenerComponent: String?): Boolean {
        if (listenerComponent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listenerComponent)
            if (start(context, detail)) return true
        }
        return start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return start(context, intent)
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
