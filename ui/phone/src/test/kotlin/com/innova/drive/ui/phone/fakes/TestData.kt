package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.model.CurrentWeather
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.ui.car.playback.PlaybackUiState
import com.innova.drive.ui.phone.platform.InstalledApp
import com.innova.drive.ui.phone.platform.KnownPackages
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * TEST-ONLY sample data for unit tests and review screenshots. Names are prefixed "Örnek"/"Test" so they can
 * never be mistaken for real stations, prices or programmes. Never referenced from main code.
 */
object TestData {
    val zone: ZoneId = ZoneId.of("Europe/Istanbul")
    val now: Instant = Instant.parse("2026-01-20T11:26:00Z")
    val here = GeoPoint(41.0, 29.0)
    val provenance = DataProvenance("Test kaynağı", now)

    /** Fake values shaped like real keys; not valid credentials. */
    const val SPOTIFY_ID = "0123456789abcdef0123456789abcd9f"
    const val YOUTUBE_KEY = "AIzaTEST-not-a-real-key-000000wxyz"

    val apps = mapOf(
        KnownPackages.ANDROID_AUTO to InstalledApp(KnownPackages.ANDROID_AUTO, "13.9.0-test", 1L),
        KnownPackages.GOOGLE_MAPS to InstalledApp(KnownPackages.GOOGLE_MAPS, "25.01-test", 1L),
    )

    private fun price(type: FuelType, value: String, kind: PriceKind) = FuelPrice(type, BigDecimal(value), kind, now, "Test kaynağı")

    val stations = listOf(
        FuelStation("s1", "Örnek Petrol Kadıköy", "ornek", "Örnek Petrol", GeoPoint(41.01, 29.02), 1400.0, null, null,
            listOf(price(FuelType.GASOLINE, "43.62", PriceKind.BRAND_DISTRICT), price(FuelType.DIESEL, "45.11", PriceKind.BRAND_DISTRICT))),
        FuelStation("s2", "Test Enerji Üsküdar", "test", "Test Enerji", GeoPoint(41.02, 29.03), 2800.0, null, null,
            listOf(price(FuelType.GASOLINE, "43.48", PriceKind.STATION))),
        FuelStation("s3", "Deneme Akaryakıt", null, null, GeoPoint(41.0, 29.001), 600.0, null, null, emptyList()),
    )

    val weather = WeatherReport(
        placeName = "Örnek Konum",
        location = here,
        current = CurrentWeather(3.4, -1.0, 78, 14.0, 30.0, 0.0, 8000.0, WeatherCondition.CLOUDY, true),
        hourly = emptyList(),
        sunrise = null,
        sunset = null,
        risk = RoadRiskEstimate(RoadRiskLevel.HIGH, RoadRiskLevel.LOW, RoadRiskLevel.NONE, RoadRiskLevel.NONE, listOf("test")),
    )

    val trips = listOf(
        TripStats(1, now.minusSeconds(86_400 * 2), now.minusSeconds(86_400 * 2 - 2_880), 32_600.0, Duration.ofMinutes(42), Duration.ofMinutes(48), 46.6, 92.0, null, null, BigDecimal("98.40")),
        TripStats(2, now.minusSeconds(86_400), now.minusSeconds(86_400 - 1_500), 12_150.0, Duration.ofMinutes(21), Duration.ofMinutes(25), 34.7, 71.0, null, null, null),
    )

    val parked = ParkedLocation(GeoPoint(41.0123, 29.0456), now.minusSeconds(3_600), "Test otoparkı, B2")

    val playlists = listOf(
        Playlist(1, "Test listesi", "https://test.invalid/list.m3u", 48, now, "https://test.invalid/epg.xml"),
        Playlist(2, "Örnek yerel liste", "content://test/örnek.m3u", 12, now.minusSeconds(86_400), null),
    )

    val folders = listOf(LocalFolder("content://test/tree/muzik", "Test Müzik", 128), LocalFolder("content://test/tree/video", "Örnek Videolar", 9))

    val radioFavorites = listOf(
        RadioStation("r1", "Örnek Radyo 1", "https://test.invalid/1", null, null, "TR", "turkish", listOf("pop"), "MP3", 128, true),
        RadioStation("r2", "Test FM", "https://test.invalid/2", null, null, "TR", "turkish", listOf("news"), "AAC", 64, true),
    )

    fun samplePlaying() = PlaybackUiState(
        connected = true,
        mediaId = "local:item:content://test/1",
        title = "Örnek Parça — Gece Yolu",
        subtitle = "Test Sanatçısı",
        isPlaying = true,
        positionMs = 134_000,
        durationMs = 267_000,
        canSkipNext = true,
        canSkipPrevious = true,
    )
}
