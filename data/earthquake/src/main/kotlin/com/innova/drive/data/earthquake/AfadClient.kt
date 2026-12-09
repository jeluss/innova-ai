package com.innova.drive.data.earthquake

import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.fetchJson
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * One row of the AFAD event web service (all values are JSON strings; times are UTC without offset).
 * Verified 2026-12-09, see docs/API_RESEARCH.md §9.1.
 */
@Serializable
data class AfadEventDto(
    val eventID: String,
    val location: String? = null,
    val latitude: String,
    val longitude: String,
    val depth: String? = null,
    val type: String? = null,
    val magnitude: String,
    val country: String? = null,
    val province: String? = null,
    val district: String? = null,
    val neighborhood: String? = null,
    val date: String,
    val isEventUpdate: Boolean = false,
    val lastUpdateDate: String? = null,
)

/** AFAD report plus the administrative fields only AFAD publishes. */
data class AfadEvent(val report: EarthquakeReport, val province: String?, val district: String?)

/**
 * AFAD Deprem Dairesi "event" web service (documented on deprem.afad.gov.tr/event-service). No key. The old host
 * `deprem.afad.gov.tr/apiv2/...` answers 302 to [DEFAULT_URL]. We query by time window (and optional minmag)
 * only — the user's position is never sent; distances are computed on the device.
 */
class AfadClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val url: HttpUrl = DEFAULT_URL.toHttpUrl(),
) {
    suspend fun fetch(start: Instant, end: Instant, minMagnitude: Double, limit: Int = 500): List<AfadEventDto> {
        val builder = url.newBuilder()
            .addQueryParameter("start", UTC_FORMAT.format(start.atOffset(ZoneOffset.UTC)))
            .addQueryParameter("end", UTC_FORMAT.format(end.atOffset(ZoneOffset.UTC)))
            .addQueryParameter("orderby", "timedesc")
            .addQueryParameter("limit", limit.coerceIn(1, 1000).toString())
            .addQueryParameter("format", "json")
        if (minMagnitude > 0.0) builder.addQueryParameter("minmag", String.format(Locale.US, "%.1f", minMagnitude))
        val request = Request.Builder().url(builder.build()).header("Accept", "application/json").build()
        return okHttp.fetchJson(request, json, ListSerializer(AfadEventDto.serializer()))
    }

    companion object {
        const val DEFAULT_URL = "https://servisnet.afad.gov.tr/apigateway/deprem/apiv2/event/filter"
        private val UTC_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

        /** Maps a row; rows with unparseable required fields are dropped (null), never patched with guesses. */
        fun map(dto: AfadEventDto): AfadEvent? {
            val lat = dto.latitude.trim().toDoubleOrNull() ?: return null
            val lon = dto.longitude.trim().toDoubleOrNull() ?: return null
            val mag = dto.magnitude.trim().toDoubleOrNull() ?: return null
            val depth = dto.depth?.trim()?.toDoubleOrNull() ?: return null
            val time = runCatching { LocalDateTime.parse(dto.date.trim()).toInstant(ZoneOffset.UTC) }.getOrNull() ?: return null
            val point = runCatching { GeoPoint(lat, lon) }.getOrNull() ?: return null
            val place = dto.location?.trim()?.ifBlank { null }
                ?: listOfNotNull(dto.district, dto.province).joinToString(", ").ifBlank { null }
                ?: return null
            return AfadEvent(
                report = EarthquakeReport(
                    source = EarthquakeSource.AFAD,
                    sourceEventId = dto.eventID.trim(),
                    time = time,
                    location = point,
                    depthKm = depth,
                    magnitude = mag,
                    magnitudeType = dto.type?.trim()?.ifBlank { null } ?: "M",
                    place = place,
                    solutionStatus = if (dto.isEventUpdate) "güncellendi" else null,
                ),
                province = dto.province?.trim()?.ifBlank { null },
                district = dto.district?.trim()?.ifBlank { null },
            )
        }
    }
}
