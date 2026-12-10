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

    /** Where [openYouTubeHome] ended up. */
    enum class YouTubeOpen { APP, WEB, FAILED }

    /**
     * Opens the official YouTube app on its home page (its launcher intent); without the app, m.youtube.com in the
     * external browser. INNOVA never embeds YouTube's site in a phone WebView.
     */
    fun openYouTubeHome(context: Context): YouTubeOpen {
        val launch = runCatching { context.packageManager.getLaunchIntentForPackage(YOUTUBE_PACKAGE) }.getOrNull()
        if (launch != null && start(context, launch)) return YouTubeOpen.APP
        if (start(context, Intent(Intent.ACTION_VIEW, Uri.parse(YOUTUBE_MOBILE_WEB)).addCategory(Intent.CATEGORY_BROWSABLE))) return YouTubeOpen.WEB
        return YouTubeOpen.FAILED
    }

    const val YOUTUBE_MOBILE_WEB = "https://m.youtube.com"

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
