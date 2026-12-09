package com.innova.drive.ui.car.fakes

import com.innova.drive.core.model.ChannelGroup
import com.innova.drive.core.model.CurrentWeather
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.EpgProgram
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.TvChannel
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.core.model.WeatherReport
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * TEST-ONLY sample data for UI tests and review screenshots. Every name is prefixed "Örnek"/"Test" so it can
 * never be mistaken for real prices, stations or programmes. Never referenced from main code.
 */
object TestData {
    val zone: ZoneId = ZoneId.of("Europe/Istanbul")
    /** 14:26 local. */
    val now: Instant = Instant.parse("2026-01-20T11:26:00Z")
    val here = GeoPoint(41.0, 29.0)
    val provenance = DataProvenance("Test kaynağı", now)

    const val TRACK_TITLE = "Örnek Parça — Gece Yolu"
    const val TRACK_ARTIST = "Test Sanatçısı"
    const val TRACK_ALBUM = "Örnek Albüm"
    const val LONG_TURKISH = "Çok uzun Türkçe istasyon adı: Şişli Göğüsçü Ağaçlıyol Özel Akaryakıt İstasyonu ve Dinlenme Tesisleri"

    private fun price(type: FuelType, value: String, kind: PriceKind, minutesAgo: Long = 0) =
        FuelPrice(type, BigDecimal(value), kind, now.minusSeconds(minutesAgo * 60), "Test kaynağı")

    val stations: List<FuelStation> = listOf(
        FuelStation(
            id = "s1", name = "Örnek Petrol Kadıköy", brand = "ornek-a", brandDisplayName = "Örnek Petrol",
            location = GeoPoint(41.01, 29.02), distanceMeters = 1400.0, address = "Örnek Cad. No:1",
            openingHours = null,
            prices = listOf(
                price(FuelType.GASOLINE, "43.62", PriceKind.BRAND_DISTRICT),
                price(FuelType.DIESEL, "45.11", PriceKind.BRAND_DISTRICT),
                price(FuelType.LPG, "26.38", PriceKind.BRAND_DISTRICT),
            ),
        ),
        FuelStation(
            id = "s2", name = "Test Enerji Üsküdar", brand = "test-b", brandDisplayName = "Test Enerji",
            location = GeoPoint(41.02, 29.03), distanceMeters = 2800.0, address = "Deneme Sok. 5",
            openingHours = null,
            prices = listOf(price(FuelType.GASOLINE, "43.48", PriceKind.STATION, 20), price(FuelType.DIESEL, "45.02", PriceKind.STATION, 20)),
        ),
        FuelStation(
            id = "s3", name = "Deneme Akaryakıt Altunizade", brand = null, brandDisplayName = null,
            location = GeoPoint(41.03, 29.04), distanceMeters = 3100.0, address = null,
            openingHours = null,
            prices = listOf(price(FuelType.GASOLINE, "43.79", PriceKind.REGIONAL_AVERAGE, 90)),
        ),
        FuelStation(
            id = "s4", name = "Örnek Servis Ataşehir", brand = null, brandDisplayName = null,
            location = GeoPoint(41.04, 29.05), distanceMeters = 4600.0, address = "Test Bulvarı",
            openingHours = null,
            prices = emptyList(),
        ),
    )

    val weather = WeatherReport(
        placeName = "Örnek Konum",
        location = here,
        current = CurrentWeather(
            temperatureC = 3.4, apparentTemperatureC = -1.0, humidityPercent = 78, windSpeedKmh = 14.0,
            windGustKmh = 30.0, precipitationMm = 0.0, visibilityMeters = 8000.0, condition = WeatherCondition.CLOUDY, isDay = true,
        ),
        hourly = (0 until 8).map { h ->
            HourlyForecast(
                time = now.plusSeconds(3600L * (h + 1)).minusSeconds(26 * 60),
                temperatureC = 3.0 - h * 0.6,
                precipitationProbabilityPercent = listOf(10, 20, 40, 60, 60, 40, 20, 10)[h],
                precipitationMm = 0.0,
                snowfallCm = 0.0,
                condition = if (h in 2..4) WeatherCondition.SNOW else WeatherCondition.CLOUDY,
            )
        },
        sunrise = LocalTime.of(8, 21),
        sunset = LocalTime.of(17, 6),
        risk = RoadRiskEstimate(icing = RoadRiskLevel.HIGH, fog = RoadRiskLevel.LOW, wind = RoadRiskLevel.NONE, heavyPrecipitation = RoadRiskLevel.MODERATE, reasons = listOf("test")),
    )

    val places = listOf(
        Place("p1", "Örnek Otopark", PlaceCategory.PARKING, GeoPoint(41.0, 29.01), 650.0, "Test Sok.", null, null, isOpenNow = true),
        Place("p2", "Test Otopark 2", PlaceCategory.PARKING, GeoPoint(41.0, 29.02), 1200.0, null, null, null, isOpenNow = null),
    )

    val trip = TripStats(
        id = 1, startedAt = now.minusSeconds(48 * 60), endedAt = null, distanceMeters = 32_600.0,
        movingDuration = Duration.ofMinutes(42), totalDuration = Duration.ofMinutes(48), averageSpeedKmh = 46.6,
        maxSpeedKmh = 92.0, currentAltitudeMeters = 112.0, currentBearingDegrees = 48f, estimatedFuelCostTry = null,
    )

    val radioStations = (1..6).map { i ->
        RadioStation(
            id = "r$i", name = if (i == 1) LONG_TURKISH else "Örnek Radyo $i", streamUrl = "https://test.invalid/stream$i",
            homepage = null, faviconUrl = null, countryCode = "TR", language = "turkish",
            tags = listOf("pop", "test"), codec = "MP3", bitrateKbps = 128, lastCheckOk = i != 4,
        )
    }

    val playlist = Playlist(1, "Test listesi", "https://test.invalid/list.m3u", 3, now, null)

    val channels = listOf(
        TvChannel("c1", "Örnek Haber TV", "https://test.invalid/c1.m3u8", null, ChannelGroup.NEWS, "Haber", "c1", 1, isFavorite = true),
        TvChannel("c2", "Test Spor", "https://test.invalid/c2.m3u8", null, ChannelGroup.SPORTS, "Spor", "c2", 1, isFavorite = false),
        TvChannel("c3", "Deneme Belgesel", "https://test.invalid/c3.m3u8", null, ChannelGroup.DOCUMENTARY, "Belgesel", null, 1, isFavorite = false),
    )

    fun nowNext(channel: TvChannel): Pair<EpgProgram?, EpgProgram?> {
        val id = channel.epgId ?: return null to null
        return EpgProgram(id, "Örnek Program", now.minusSeconds(26 * 60), now.plusSeconds(34 * 60), null) to
            EpgProgram(id, "Test Bülteni", now.plusSeconds(34 * 60), now.plusSeconds(94 * 60), null)
    }
}
