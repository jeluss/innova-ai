package com.innova.drive.data.fuel

import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.region.IstanbulSide
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

object FuelTestSupport {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; explicitNulls = false }

    fun client(readTimeoutMs: Long = 2_000): OkHttpClient = OkHttpClient.Builder()
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .connectTimeout(2, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("fixtures/$name")) { "missing fixture $name" }
            .bufferedReader().use { it.readText() }

    val KADIKOY = FuelRegion("İstanbul", "ISTANBUL", 34, "Kadıköy", "KADIKOY", IstanbulSide.ANADOLU)
    val ZEYTINBURNU = FuelRegion("İstanbul", "ISTANBUL", 34, "Zeytinburnu", "ZEYTINBURNU", IstanbulSide.AVRUPA)
    val BESIKTAS = FuelRegion("İstanbul", "ISTANBUL", 34, "Beşiktaş", "BESIKTAS", IstanbulSide.AVRUPA)
    val ANKARA_CANKAYA = FuelRegion("Ankara", "ANKARA", 6, "Çankaya", "CANKAYA", null)
    val ADANA = FuelRegion("Adana", "ADANA", 1, null, null, null)
}
