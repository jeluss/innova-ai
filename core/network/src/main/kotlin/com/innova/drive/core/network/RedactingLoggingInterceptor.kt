package com.innova.drive.core.network

import okhttp3.Interceptor
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Debug-only HTTP logging that never prints API keys or tokens.
 * Query parameters named key/apikey/token/access_token and auth headers are redacted.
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

    fun redact(text: String): String = SECRET_QUERY.replace(text) { it.groupValues[1] + "███" }
}
