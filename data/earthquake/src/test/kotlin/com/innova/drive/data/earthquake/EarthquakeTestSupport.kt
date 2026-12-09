package com.innova.drive.data.earthquake

import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.SettingsRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer

object EarthquakeTestSupport {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    fun client(readTimeoutMs: Long = 2_000): OkHttpClient = OkHttpClient.Builder()
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .connectTimeout(2, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun bytes(name: String): ByteArray =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("fixtures/$name")) { "missing fixture $name" }.use { it.readBytes() }

    fun text(name: String): String = String(bytes(name), Charsets.UTF_8)

    /** Real Kandilli page bytes (windows-1254) as served. */
    fun kandilliResponse(): MockResponse = MockResponse()
        .setHeader("Content-Type", "text/html")
        .setBody(Buffer().write(bytes("kandilli_lst0.html")))

    fun afadResponse(name: String = "afad_recent.json"): MockResponse = MockResponse()
        .setHeader("Content-Type", "application/json;charset=utf-8")
        .setBody(text(name))

    /** Routes /afad… and /kandilli… to independently replaceable responses. */
    class Router : Dispatcher() {
        @Volatile var afad: () -> MockResponse = { afadResponse() }
        @Volatile var kandilli: () -> MockResponse = { kandilliResponse() }
        val requests = java.util.concurrent.CopyOnWriteArrayList<RecordedRequest>()

        override fun dispatch(request: RecordedRequest): MockResponse {
            requests += request
            val path = request.path.orEmpty()
            return when {
                path.startsWith("/afad") -> afad()
                path.startsWith("/kandilli") -> kandilli()
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    class FakeSettings : SettingsRepository {
        val state = MutableStateFlow(AppSettings())
        override val settings = state
        override suspend fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }
}
