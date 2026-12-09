package com.innova.drive.core.model

import java.util.Locale
import kotlinx.coroutines.flow.Flow

/**
 * User-saved places (Ev / İş …), kept only on the device. Used for "Eve/İşe trafik durumu": the destination is
 * handed to Google Maps, which shows live traffic and the ETA itself. Precise coordinates are never logged.
 */
interface FavoriteLocationRepository {
    /** Current favourites, at most one per [FavoriteKind]. Emits the stored list immediately. */
    val favorites: Flow<List<FavoriteLocation>>

    /** Saves (or replaces) the place of [kind]. [address] is an optional user note shown under the label. */
    suspend fun save(kind: FavoriteKind, location: GeoPoint, address: String? = null)

    suspend fun remove(kind: FavoriteKind)
}

/**
 * Official Google Maps URLs (https://developers.google.com/maps/documentation/urls/get-started, "Displaying a
 * map": `map_action=map`, optional `center`, `zoom` 0–21, `layer` none|transit|traffic|bicycling). Pure string
 * builder so every UI module (phone, car preview) can open the same keyless traffic view. Google Maps is never
 * re-implemented; this only asks Maps to show its own traffic layer.
 */
object GoogleMapsUrls {
    const val DEFAULT_TRAFFIC_ZOOM = 13

    /**
     * Map with the live traffic layer. Without [center] Google Maps centres on the user's own position.
     * Coordinates are rounded to 5 decimals (~1 m).
     */
    fun trafficMap(center: GeoPoint?, zoom: Int = DEFAULT_TRAFFIC_ZOOM): String {
        val base = "https://www.google.com/maps/@?api=1&map_action=map"
        val z = zoom.coerceIn(0, 21)
        return if (center == null) {
            "$base&layer=traffic"
        } else {
            String.format(Locale.US, "%s&center=%.5f%%2C%.5f&zoom=%d&layer=traffic", base, center.latitude, center.longitude, z)
        }
    }
}

/** Parses "41.0123, 29.0456" (as copied from Google Maps' long-press pin) into a [GeoPoint]; null if invalid. */
object CoordinateText {
    private val PATTERN = Regex("""^\s*(-?\d{1,2}(?:[.]\d+)?)\s*[,;\s]\s*(-?\d{1,3}(?:[.]\d+)?)\s*$""")

    fun parse(text: String): GeoPoint? {
        val m = PATTERN.matchEntire(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        // 0,0 is never a real home/work place and usually means "no fix".
        if (lat == 0.0 && lon == 0.0) return null
        return GeoPoint(lat, lon)
    }
}
