package com.innova.drive.data.youtube

import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.network.toAppError
import com.innova.drive.data.youtube.api.ErrorEnvelope
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException

/** Maps YouTube Data API failures (https://developers.google.com/youtube/v3/docs/errors) to [AppError]. */
internal object YouTubeErrors {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val QUOTA = setOf("quotaexceeded", "dailylimitexceeded", "ratelimitexceeded", "userratelimitexceeded", "rate_limit_exceeded")
    private val KEY = setOf(
        "keyinvalid", "keyexpired", "api_key_invalid", "api_key_expired", "accessnotconfigured", "service_disabled",
        "api_key_service_blocked", "api_key_android_app_blocked", "api_key_http_referrer_blocked", "api_key_ip_address_blocked",
        "iprefererblocked", "forbidden_by_restriction",
    )

    /** Resource-level 403/404 reasons that say nothing about the key. */
    private val CONTENT = setOf(
        "playlistitemsnotaccessible", "playlistforbidden", "playlistnotfound", "channelnotfound", "channelclosed",
        "channelsuspended", "videonotfound", "subscriptionforbidden",
    )

    fun map(t: Throwable): AppError = when (t) {
        is CancellationException -> throw t
        is HttpException -> fromHttp(t.code(), runCatching { t.response()?.errorBody()?.string() }.getOrNull())
        else -> t.toAppError()
    }

    fun fromHttp(code: Int, body: String?): AppError {
        val error = body?.let { runCatching { json.decodeFromString(ErrorEnvelope.serializer(), it).error }.getOrNull() }
        val reasons = buildList {
            error?.errors?.mapNotNullTo(this) { it.reason?.lowercase() }
            error?.details?.mapNotNullTo(this) { it.reason?.lowercase() }
        }
        val message = error?.message.orEmpty().lowercase()
        return when {
            reasons.any { it in QUOTA } -> AppError.RateLimited(null)
            reasons.any { it in KEY } || message.contains("api key") -> AppError.InvalidApiKey(ApiService.YOUTUBE_DATA)
            reasons.any { it in CONTENT } -> AppError.NoData
            code == 403 || code == 401 -> AppError.InvalidApiKey(ApiService.YOUTUBE_DATA)
            code == 429 -> AppError.RateLimited(null)
            code == 404 -> AppError.NoData
            else -> AppError.Http(code)
        }
    }
}

/** ISO-8601 durations as used by `contentDetails.duration` (e.g. `PT1H2M3S`, `P1DT2H`, `P0D` for live). */
object IsoDuration {
    private val PATTERN = Regex("^P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)(?:\\.\\d+)?S)?)?$")

    /** Seconds, or null if [value] is not a valid duration. */
    fun parseSeconds(value: String?): Long? {
        val v = value?.trim()?.uppercase() ?: return null
        if (v == "P" || v.endsWith("T")) return null
        val m = PATTERN.matchEntire(v) ?: return null
        val (w, d, h, min, s) = m.destructured
        fun n(x: String) = if (x.isEmpty()) 0L else x.toLong()
        return n(w) * 604_800 + n(d) * 86_400 + n(h) * 3_600 + n(min) * 60 + n(s)
    }
}
