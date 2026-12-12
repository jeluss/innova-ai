package com.innova.drive.car.surface

import android.content.Context

/** Last geometry of the car surface, for the phone's Tanılama page. Contains no personal data. */
internal data class SurfaceMetrics(
    val width: Int,
    val height: Int,
    val hostDpi: Int,
    val usedDpi: Int,
    val stable: AreaPx?,
    val visible: AreaPx?,
    val content: AreaPx?,
)

/**
 * SharedPreferences file [FILE] (private, plain values):
 *
 * | key | type | meaning |
 * |---|---|---|
 * | `width`, `height` | Int | surface size in px |
 * | `host_dpi` | Int | `SurfaceContainer.dpi` |
 * | `used_dpi` | Int | density chosen for the virtual display ([SurfaceDensity]) |
 * | `stable`, `visible` | String | host-reported areas as "l,t,r,b" in px; "" while unknown |
 * | `content` | String | area the car UI lays out in, "l,t,r,b" |
 * | `updated_at` | Long | epoch millis of the last write |
 *
 * Also gives back the last chosen density as the starting density for the same surface, so a reconnect to the same
 * car does not re-create the display once the areas arrive.
 */
internal class SurfaceMetricsStore(
    context: Context,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun save(m: SurfaceMetrics) {
        prefs.edit()
            .putInt(KEY_WIDTH, m.width)
            .putInt(KEY_HEIGHT, m.height)
            .putInt(KEY_HOST_DPI, m.hostDpi)
            .putInt(KEY_USED_DPI, m.usedDpi)
            .putString(KEY_STABLE, m.stable?.encode().orEmpty())
            .putString(KEY_VISIBLE, m.visible?.encode().orEmpty())
            .putString(KEY_CONTENT, m.content?.encode().orEmpty())
            .putLong(KEY_UPDATED_AT, now())
            .apply()
    }

    /** Density used last time for a surface of exactly this size and host dpi, or null. */
    fun lastDpiFor(width: Int, height: Int, hostDpi: Int): Int? {
        if (prefs.getInt(KEY_WIDTH, -1) != width || prefs.getInt(KEY_HEIGHT, -1) != height) return null
        if (prefs.getInt(KEY_HOST_DPI, -1) != hostDpi) return null
        return prefs.getInt(KEY_USED_DPI, 0).takeIf { it > 0 }
            ?.coerceIn(SurfaceDensity.floorDpi(hostDpi), SurfaceDensity.hostOrDefault(hostDpi))
    }

    companion object {
        const val FILE = "car_surface_metrics"
        const val KEY_WIDTH = "width"
        const val KEY_HEIGHT = "height"
        const val KEY_HOST_DPI = "host_dpi"
        const val KEY_USED_DPI = "used_dpi"
        const val KEY_STABLE = "stable"
        const val KEY_VISIBLE = "visible"
        const val KEY_CONTENT = "content"
        const val KEY_UPDATED_AT = "updated_at"
    }
}
