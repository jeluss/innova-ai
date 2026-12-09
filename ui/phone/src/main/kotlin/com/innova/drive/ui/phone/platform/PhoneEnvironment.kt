package com.innova.drive.ui.phone.platform

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.LocaleList
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import com.innova.drive.core.common.ConnectivityMonitor
import com.innova.drive.core.common.NetworkStatus
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.ui.car.CarUiLocationSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow

/** An installed package as seen by the compatibility check / diagnostics. */
data class InstalledApp(val packageName: String, val versionName: String?, val versionCode: Long)

/** Runtime permissions the phone app asks for. */
enum class PhonePermission(val manifestName: String) {
    NOTIFICATIONS(Manifest.permission.POST_NOTIFICATIONS),
    FINE_LOCATION(Manifest.permission.ACCESS_FINE_LOCATION),
    COARSE_LOCATION(Manifest.permission.ACCESS_COARSE_LOCATION),
}

object KnownPackages {
    const val ANDROID_AUTO = "com.google.android.projection.gearhead"
    const val GOOGLE_MAPS = "com.google.android.apps.maps"
    const val SPOTIFY = "com.spotify.music"
}

/**
 * Everything the phone ViewModels need from the Android platform, behind an interface so they can be
 * unit-tested with fakes. Implemented by [AndroidPhoneEnvironment].
 */
interface PhoneEnvironment {
    val appVersion: String
    /** e.g. "15" */
    val androidRelease: String
    val sdkInt: Int
    val deviceModel: String
    val network: StateFlow<NetworkStatus>

    fun installedApp(packageName: String): InstalledApp?
    fun isGranted(permission: PhonePermission): Boolean

    /** POST_NOTIFICATIONS only exists on Android 13+. */
    fun applies(permission: PhonePermission): Boolean =
        permission != PhonePermission.NOTIFICATIONS || sdkInt >= Build.VERSION_CODES.TIRAMISU

    /** Best current location fix, null when unavailable or not permitted. */
    suspend fun currentLocation(): GeoPoint?

    /**
     * Applies a per-app language (Android 13+ `LocaleManager`). Returns false when the platform has no
     * per-app language support; the choice is still stored in settings.
     */
    fun applyLanguage(languageTag: String): Boolean
}

/** Remembers the onboarding step so the wizard can resume after the app is closed. */
interface OnboardingStepStore {
    fun load(): Int
    fun save(step: Int)
}

@Singleton
class AndroidPhoneEnvironment @Inject constructor(
    @ApplicationContext private val context: Context,
    connectivity: ConnectivityMonitor,
    private val location: CarUiLocationSource,
) : PhoneEnvironment {

    override val appVersion: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"

    override val androidRelease: String = Build.VERSION.RELEASE ?: "?"
    override val sdkInt: Int = Build.VERSION.SDK_INT
    override val deviceModel: String = listOfNotNull(Build.MANUFACTURER, Build.MODEL).joinToString(" ")
    override val network: StateFlow<NetworkStatus> = connectivity.status

    override fun installedApp(packageName: String): InstalledApp? = try {
        val info = context.packageManager.getPackageInfo(packageName, 0)
        InstalledApp(packageName, info.versionName, PackageInfoCompat.getLongVersionCode(info))
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    override fun isGranted(permission: PhonePermission): Boolean =
        if (!applies(permission)) {
            true
        } else {
            ContextCompat.checkSelfPermission(context, permission.manifestName) == PackageManager.PERMISSION_GRANTED
        }

    override suspend fun currentLocation(): GeoPoint? = runCatching { location.current() }.getOrNull()

    override fun applyLanguage(languageTag: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return runCatching {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(languageTag)
        }.isSuccess
    }
}

@Singleton
class PrefsOnboardingStepStore @Inject constructor(@ApplicationContext context: Context) : OnboardingStepStore {
    private val prefs = context.getSharedPreferences("innova_phone_onboarding", Context.MODE_PRIVATE)
    override fun load(): Int = prefs.getInt(KEY_STEP, 0)
    override fun save(step: Int) = prefs.edit().putInt(KEY_STEP, step).apply()

    private companion object { const val KEY_STEP = "step" }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PhoneUiModule {
    @Binds abstract fun environment(impl: AndroidPhoneEnvironment): PhoneEnvironment
    @Binds abstract fun stepStore(impl: PrefsOnboardingStepStore): OnboardingStepStore
}
