package com.innova.drive.core.model

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Whether a pharmacy is known to be on duty (nöbetçi).
 * - [ON_DUTY]: an official provincial source (municipality open data / pharmacists' chamber) lists it for [PharmacyDuty.date].
 * - [UNKNOWN]: OpenStreetMap pharmacy; OSM has no duty roster. UI label: "Eczane (nöbet durumu bilinmiyor)".
 *   An OSM pharmacy is never shown as on duty.
 */
enum class PharmacyDutyStatus { ON_DUTY, UNKNOWN }

/** Duty period exactly as the source states it. Fields the source does not give stay null (never inferred). */
data class PharmacyDuty(
    /** Duty date as given by the source ("nöbet tarihi"). */
    val date: LocalDate,
    /** Start of duty if the source states a time (İzmir gives e.g. 08:00). Null = source gives no time. */
    val startsAt: LocalDateTime?,
    /** Raw date/time text from the source, for display ("2026-12-09T08:00:00"). */
    val sourceText: String?,
)

data class Pharmacy(
    /** Stable id, prefixed with the source ("izmir:…", "ankara:…", "osm:node/…"). */
    val id: String,
    val name: String,
    val address: String?,
    /** Phone as published by the source (business number), digits/spaces only; null if none. */
    val phone: String?,
    /** Coordinates from the source itself; null if the source has none (addresses are never bulk-geocoded). */
    val location: GeoPoint?,
    /** Distance from the query point; null when either point is unknown. */
    val distanceMeters: Double?,
    /** İlçe / duty region as named by the source. */
    val district: String?,
    /** Free-text hint from the source ("Gazi Tıp Fakültesi karşısı", "24:00DEN SONRA- ÇAMDİBİ"). Show verbatim. */
    val note: String?,
    val dutyStatus: PharmacyDutyStatus,
    /** Non-null only for [PharmacyDutyStatus.ON_DUTY]. */
    val duty: PharmacyDuty?,
    /** Human-readable source, e.g. "İzmir Büyükşehir Belediyesi Açık Veri". */
    val sourceName: String,
)

/** A province for which a verified on-duty source exists. */
data class PharmacyCoverage(
    /** İl plaka kodu (35 = İzmir, 6 = Ankara). */
    val plateCode: Int,
    val provinceName: String,
    val sourceName: String,
    val sourceUrl: String,
    /** Licence / terms note to show in the attribution screen. */
    val attribution: String,
)

data class OnDutyPharmacies(
    val coverage: PharmacyCoverage,
    /** Duty date reported by the source (null only if the source returned no rows). */
    val dutyDate: LocalDate?,
    /** Sorted by distance when the query point is known, else by district + name. */
    val pharmacies: List<Pharmacy>,
)

/**
 * On-duty pharmacies (nöbetçi eczaneler).
 *
 * Only provinces listed in [coverage] have on-duty data; any other province yields
 * `DataResult.Error(AppError.Unsupported("pharmacy-duty:<plate>"))`. The always-honest fallback is
 * [nearbyDutyUnknown] (OSM `amenity=pharmacy`, duty status UNKNOWN).
 */
interface PharmacyRepository {
    /** Provinces with a verified on-duty source. */
    val coverage: List<PharmacyCoverage>

    /** Resolves the province of [near] (reverse geocoding, cached per ~1 km cell) and returns its on-duty list. */
    suspend fun onDutyNear(near: GeoPoint, forceRefresh: Boolean = false): DataResult<OnDutyPharmacies>

    /** On-duty list of a province chosen by the user; [near] (optional) is used only for distances. */
    suspend fun onDutyInProvince(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean = false): DataResult<OnDutyPharmacies>

    /** OSM pharmacies around [near]; every entry has [PharmacyDutyStatus.UNKNOWN]. */
    suspend fun nearbyDutyUnknown(near: GeoPoint, radiusMeters: Int = 3_000, forceRefresh: Boolean = false): DataResult<List<Pharmacy>>

    /** Cache-first stream of [onDutyNear] (see [PlacesRepository.observeNearby]). */
    fun observeOnDutyNear(near: GeoPoint, forceRefresh: Boolean = false): Flow<DataResult<OnDutyPharmacies>> =
        flow { emit(onDutyNear(near, forceRefresh)) }

    /** Cache-first stream of [nearbyDutyUnknown]. */
    fun observeNearbyDutyUnknown(near: GeoPoint, radiusMeters: Int = 3_000, forceRefresh: Boolean = false): Flow<DataResult<List<Pharmacy>>> =
        flow { emit(nearbyDutyUnknown(near, radiusMeters, forceRefresh)) }
}
