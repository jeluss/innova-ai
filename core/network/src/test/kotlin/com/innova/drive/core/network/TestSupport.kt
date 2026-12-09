package com.innova.drive.core.network

import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

object TestSupport {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    fun client(readTimeoutMs: Long = 2_000): OkHttpClient = OkHttpClient.Builder()
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .connectTimeout(2, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("fixtures/$name")) { "missing fixture $name" }
            .bufferedReader().use { it.readText() }
}
