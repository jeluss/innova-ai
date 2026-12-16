package com.innova.drive.data.traffic.search

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.SearchResult
import com.innova.drive.core.network.geocode.NominatimClient
import com.innova.drive.core.network.geocode.NominatimPlace
import javax.inject.Inject
import javax.inject.Singleton

/** An extra geocoder consulted when the primary (TomTom) answer is weak. */
interface FallbackPlaceSource {
    val sourceName: String

    /** Null = not configured (no key); throws on network / parse failure. */
    suspend fun search(query: String, near: GeoPoint?): List<SearchResult>?
}

/**
 * Keyless OpenStreetMap search via Nominatim (docs/API_RESEARCH.md §6d). The client spaces requests one per second and
 * keeps answers for 10 minutes. "Şenser Sitesi" has no OSM match while "Şenser" does ("Şenser Konutları"), so an empty
 * answer is retried once without generic words.
 */
@Singleton
class NominatimPlaceSource @Inject constructor(private val client: NominatimClient) : FallbackPlaceSource {
    override val sourceName: String = SOURCE

    override suspend fun search(query: String, near: GeoPoint?): List<SearchResult> {
        val q = query.trim()
        if (SearchText.fold(q).length < MIN_QUERY) return emptyList()
        var hits = client.search(q, near)
        if (hits.isEmpty()) {
            SearchText.withoutGenericWords(q)?.takeIf { SearchText.fold(it).length >= MIN_QUERY }?.let { hits = client.search(it, near) }
        }
        return hits.mapNotNull { toResult(it, near) }
    }

    companion object {
        const val SOURCE = "OpenStreetMap Nominatim"
        const val MIN_QUERY = 3

        private val POI_CATEGORIES = setOf(
            "amenity", "shop", "tourism", "leisure", "office", "man_made", "building", "healthcare", "craft", "historic", "aeroway",
        )
        private val POSTAL = Regex("\\d{5}")

        /** Maps one hit; null when it has no usable position or name. Pure. */
        fun toResult(p: NominatimPlace, near: GeoPoint?): SearchResult? {
            val lat = p.lat?.toDoubleOrNull() ?: return null
            val lon = p.lon?.toDoubleOrNull() ?: return null
            val point = runCatching { GeoPoint(lat, lon) }.getOrNull() ?: return null
            val name = p.name?.trim()?.ifEmpty { null }
                ?: p.displayName?.substringBefore(',')?.trim()?.ifEmpty { null }
                ?: return null
            return SearchResult(
                id = "osm:${p.osmType ?: "x"}:${p.osmId ?: p.placeId ?: "$lat,$lon"}",
                name = name,
                address = subtitle(p, name),
                location = point,
                distanceMeters = near?.distanceTo(point),
                isPoi = p.category in POI_CATEGORIES,
            )
        }

        /** "Ata Mahallesi, Yenimahalle, Ankara": street, neighbourhood, district, province without repeats or the name. */
        internal fun subtitle(p: NominatimPlace, name: String): String? {
            val a = p.address
            val parts = if (a != null) {
                listOf(
                    a.road?.let { r -> a.houseNumber?.let { "$r $it" } ?: r },
                    a.suburb ?: a.neighbourhood ?: a.quarter ?: a.village,
                    a.town ?: a.cityDistrict ?: a.county,
                    a.province ?: a.city ?: a.state,
                )
            } else {
                // No address details: the display name minus region, postcode and country.
                p.displayName?.split(',')?.map { it.trim() }
                    ?.filter { !POSTAL.matches(it) && !it.endsWith("Bölgesi") && it != "Türkiye" }
                    .orEmpty()
            }
            return parts.filterNotNull().filter { it.isNotEmpty() && it != name }.distinct().joinToString(", ").ifEmpty { null }
        }
    }
}
