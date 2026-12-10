package com.innova.drive.data.toll

import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.SettingsRepository
import java.io.File
import java.math.BigDecimal
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

internal object TollTestSupport {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    /** The real bundled asset (unit tests run with the module directory as working directory). */
    val assetFile = File("src/main/assets/toll_tariffs.json")

    val assetText: String get() = assetFile.readText()

    val table: TollTable by lazy { TollTableParser.parse(assetText) }

    fun client(readTimeoutMs: Long = 2_000): OkHttpClient = OkHttpClient.Builder()
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .connectTimeout(2, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("fixtures/$name")) { "missing fixture $name" }
            .use { String(it.readBytes(), Charsets.UTF_8) }

    fun tl(value: String) = BigDecimal(value).setScale(2)

    class FakeSettings : SettingsRepository {
        val state = MutableStateFlow(AppSettings())
        override val settings = state
        override suspend fun update(transform: (AppSettings) -> AppSettings) { state.value = transform(state.value) }
    }
}
