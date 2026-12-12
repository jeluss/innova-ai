package com.innova.drive.ui.phone.diagnostics

import kotlin.math.roundToInt

/**
 * Last geometry of the Android Auto car surface as written by `:car` (SharedPreferences file [FILE]). Plain values,
 * no personal data. Areas are "l,t,r,b" in px; null when unknown.
 */
data class CarSurfaceMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val hostDpi: Int,
    val usedDpi: Int,
    val stable: String?,
    val visible: String?,
    val content: String?,
    val updatedAtMillis: Long?,
) {
    /** Content area in dp at the density the car UI uses ("800×390"), or null when it is unknown. */
    val contentDp: Pair<Int, Int>?
        get() {
            val parts = content?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 4 } ?: return null
            val (l, t, r, b) = parts
            if (usedDpi <= 0 || r <= l || b <= t) return null
            val k = 160f / usedDpi
            return ((r - l) * k).roundToInt() to ((b - t) * k).roundToInt()
        }

    companion object {
        const val FILE = "car_surface_metrics"

        /** Parses the preferences map; null when nothing (or no surface size) has been written yet. Pure. */
        fun from(values: Map<String, *>): CarSurfaceMetrics? {
            fun int(key: String): Int? = when (val v = values[key]) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
            fun long(key: String): Long? = when (val v = values[key]) {
                is Number -> v.toLong()
                is String -> v.trim().toLongOrNull()
                else -> null
            }
            fun area(key: String): String? = (values[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            val w = int("width")?.takeIf { it > 0 } ?: return null
            val h = int("height")?.takeIf { it > 0 } ?: return null
            return CarSurfaceMetrics(
                widthPx = w,
                heightPx = h,
                hostDpi = int("host_dpi") ?: 0,
                usedDpi = int("used_dpi") ?: 0,
                stable = area("stable"),
                visible = area("visible"),
                content = area("content"),
                updatedAtMillis = long("updated_at")?.takeIf { it > 0 },
            )
        }
    }
}
