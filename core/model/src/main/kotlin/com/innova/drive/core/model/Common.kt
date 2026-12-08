package com.innova.drive.core.model

import java.time.Instant

/** WGS84 coordinate. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "longitude out of range: $longitude" }
    }

    /** Great-circle distance in meters (haversine). */
    fun distanceTo(other: GeoPoint): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(other.latitude - latitude)
        val dLon = Math.toRadians(other.longitude - longitude)
        val a = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(latitude)) * Math.cos(Math.toRadians(other.latitude)) *
            Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.min(1.0, Math.sqrt(a)))
    }
}

/** Where a piece of data came from. Shown to the user so nothing is presented as more certain than it is. */
data class DataProvenance(
    val sourceName: String,
    val fetchedAt: Instant,
    /** True when served from cache because the network request failed or was skipped. */
    val fromCache: Boolean = false,
)

/** Typed, user-presentable failure reasons. UI maps each to a string resource. */
sealed interface AppError {
    data object NoNetwork : AppError
    data object Timeout : AppError
    data class Http(val code: Int) : AppError
    data class RateLimited(val retryAfterSeconds: Long?) : AppError
    /** The service needs an API key the user has not entered (Ayarlar > API anahtarları). */
    data class MissingApiKey(val service: ApiService) : AppError
    data class InvalidApiKey(val service: ApiService) : AppError
    data class PermissionDenied(val permission: String) : AppError
    data object LocationUnavailable : AppError
    /** Feature cannot work in this environment (e.g. Android Auto host does not expose it). */
    data class Unsupported(val reason: String) : AppError
    data object NoData : AppError
    data class Parse(val detail: String) : AppError
    data class Unknown(val detail: String?) : AppError
}

/**
 * Result of a data request. [Error] may still carry stale cached data which the UI may show
 * with an explicit "güncel değil" label.
 */
sealed interface DataResult<out T> {
    data class Success<T>(val data: T, val provenance: DataProvenance) : DataResult<T>
    data class Error<T>(val error: AppError, val cached: T? = null, val cachedProvenance: DataProvenance? = null) :
        DataResult<T>
}

inline fun <T, R> DataResult<T>.map(transform: (T) -> R): DataResult<R> = when (this) {
    is DataResult.Success -> DataResult.Success(transform(data), provenance)
    is DataResult.Error -> DataResult.Error(error, cached?.let(transform), cachedProvenance)
}

fun <T> DataResult<T>.dataOrNull(): T? = when (this) {
    is DataResult.Success -> data
    is DataResult.Error -> cached
}

/** UI-level loading wrapper. */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Ready<T>(val data: T, val provenance: DataProvenance? = null, val staleError: AppError? = null) :
        UiState<T>
    data class Failed(val error: AppError) : UiState<Nothing>
}

/** External services that may require a user-supplied key. */
enum class ApiService(val requiresKey: Boolean) {
    OPEN_METEO(false),
    RADIO_BROWSER(false),
    OVERPASS(false),
    TOMTOM_TRAFFIC(true),
    YOUTUBE_DATA(true),
    SPOTIFY(true), // client id
}
