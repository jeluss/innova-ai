package com.innova.drive.ui.phone.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.innova.drive.ui.phone.platform.KnownPackages

/** What [PhoneIntents.openAndroidAutoSettings] managed to open. */
enum class AaSettingsOutcome {
    /** Android Auto's own settings screen (APPLICATION_PREFERENCES entry point). */
    SETTINGS,

    /** Android's "App info" page of Android Auto; the user taps "Uygulamadaki ek ayarlar" from there. */
    APP_INFO,

    /** Android Auto is not installed; the Play Store page was opened instead. */
    STORE,

    /** Nothing could be opened. */
    FAILED,
}

/** Platform intents used by the phone UI. All return false instead of crashing when nothing can handle them. */
object PhoneIntents {

    /** App details page: where the user can grant a permission that was denied twice. */
    fun openAppSettings(context: Context): Boolean = openAppDetails(context, context.packageName)

    /** Android "App info" page of [packageName] (also hosts "Kısıtlanmış ayarlara izin ver" for sideloaded apps). */
    fun openAppDetails(context: Context, packageName: String): Boolean = start(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    )

    /** Notification settings of this app (Android 8+), falling back to the app details page. */
    fun openNotificationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        return start(context, intent) || openAppSettings(context)
    }

    /** System location settings ("Konum" switch). */
    fun openLocationSettings(context: Context): Boolean = start(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

    /**
     * Opens Android Auto's settings. Android Auto has no launcher icon on Android 10+, so the candidates are, in order:
     * 1. the standard `APPLICATION_PREFERENCES` entry point (what "Uygulamadaki ek ayarlar" in App info launches),
     * 2. Android Auto's launch intent, if this version has one,
     * 3. Android Auto's App info page (the user continues with "Uygulamadaki ek ayarlar"),
     * 4. the Play Store page when Android Auto is not installed.
     * None of these is guaranteed on every Android Auto version; not verified on a real device.
     */
    fun openAndroidAutoSettings(context: Context, installed: Boolean): AaSettingsOutcome {
        val pkg = KnownPackages.ANDROID_AUTO
        if (!installed) return if (openStore(context, pkg)) AaSettingsOutcome.STORE else AaSettingsOutcome.FAILED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (start(context, Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(pkg))) return AaSettingsOutcome.SETTINGS
        }
        val launch = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
        if (launch != null && start(context, launch)) return AaSettingsOutcome.SETTINGS
        if (openAppDetails(context, pkg)) return AaSettingsOutcome.APP_INFO
        return AaSettingsOutcome.FAILED
    }

    /** Opens an installed app's launcher activity, else its Play Store page. */
    fun openApp(context: Context, packageName: String): Boolean {
        if (packageName == KnownPackages.ANDROID_AUTO) {
            val installed = runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess
            return openAndroidAutoSettings(context, installed) != AaSettingsOutcome.FAILED
        }
        val intent = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return openStore(context, packageName)
        return start(context, intent)
    }

    /** Play Store page, used when an app is missing. */
    fun openStore(context: Context, packageName: String): Boolean =
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))

    /** Opens the dialer with [phone] pre-filled (ACTION_DIAL: no CALL_PHONE permission, the user presses call). */
    fun dial(context: Context, phone: String): Boolean {
        val digits = phone.filter { it.isDigit() || it == '+' }
        if (digits.isEmpty()) return false
        return start(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", digits, null)))
    }

    /** Map search for an address (used only when the source gives no coordinates). */
    fun mapSearch(context: Context, query: String): Boolean =
        start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query))))

    /**
     * Walking navigation to [lat],[lon] in Google Maps (`google.navigation:…&mode=w`), falling back to a plain
     * `geo:` pin in any map app. Returns false when no map app can handle either.
     */
    fun walkTo(context: Context, lat: Double, lon: Double, label: String): Boolean {
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse(walkingNavigationUri(lat, lon))).setPackage(MAPS_PACKAGE)
        if (start(context, maps)) return true
        val geo = String.format(java.util.Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lon, lat, lon, Uri.encode(label))
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse(geo)))
    }

    /** Driving navigation to [lat],[lon] in Google Maps, falling back to a `geo:` pin in any map app. */
    fun driveTo(context: Context, lat: Double, lon: Double, label: String): Boolean {
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse(String.format(java.util.Locale.US, "google.navigation:q=%.6f,%.6f", lat, lon))).setPackage(MAPS_PACKAGE)
        if (start(context, maps)) return true
        val geo = String.format(java.util.Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lon, lat, lon, Uri.encode(label))
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse(geo)))
    }

    /** Opens Google Maps (any map app as fallback) on its home view. */
    fun openMaps(context: Context): Boolean {
        context.packageManager.getLaunchIntentForPackage(MAPS_PACKAGE)?.let { if (start(context, it)) return true }
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))
    }

    /** Google Maps walking-navigation URI; pure so tests can check it. */
    fun walkingNavigationUri(lat: Double, lon: Double): String =
        String.format(java.util.Locale.US, "google.navigation:q=%.6f,%.6f&mode=w", lat, lon)

    private const val MAPS_PACKAGE = "com.google.android.apps.maps"

    /** Opens an http(s) link in the browser. Other schemes are refused. */
    fun openUrl(context: Context, url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (uri.scheme != "https" && uri.scheme != "http") return false
        return start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    /** Plain-text share sheet. */
    fun shareText(context: Context, subject: String, text: String, chooserTitle: String): Boolean {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        return start(context, Intent.createChooser(send, chooserTitle))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
