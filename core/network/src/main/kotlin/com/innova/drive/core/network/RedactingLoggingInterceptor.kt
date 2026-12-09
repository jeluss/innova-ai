package com.innova.drive.core.network

import okhttp3.Interceptor
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Debug-only HTTP logging that never prints API keys or tokens.
 * Query parameters named key/apikey/token/access_token and auth headers are redacted, and so is the
 * user's position (lat/lon query parameters and coordinate path segments, e.g. TomTom `.../json?point=`).
 */
object RedactingLoggingInterceptor {
    private val SECRET_QUERY = Regex("(?i)([?&](?:key|api_key|apikey|token|access_token|client_secret)=)[^&\\s]+")

    fun create(): Interceptor {
        val logger = HttpLoggingInterceptor { message ->
            android.util.Log.d("INNOVA-HTTP", redact(message))
        }
        logger.level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        logger.redactHeader("Authorization")
        logger.redactHeader("X-Api-Key")
        return logger
    }

    private val LOCATION_QUERY =
        Regex("(?i)([?&](?:lat|lon|lng|latitude|longitude|point|center|data|q|query)=)[^&\\s]+")
    /** Coordinates anywhere else in the line (paths, Overpass bodies): "40.99090,29.03030". */
    private val COORDINATES = Regex("-?\\d{1,3}\\.\\d{3,}\\s*(?:,|%2C)\\s*-?\\d{1,3}\\.\\d{3,}", RegexOption.IGNORE_CASE)

    fun redact(text: String): String {
        var out = SECRET_QUERY.replace(text) { it.groupValues[1] + "███" }
        out = LOCATION_QUERY.replace(out) { it.groupValues[1] + "███" }
        return COORDINATES.replace(out, "███")
    }
}
