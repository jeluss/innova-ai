package com.innova.drive.car

import android.content.Context
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.CurrentWeather
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelQuery
import com.innova.drive.core.model.FuelRepository
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.HourlyForecast
import com.innova.drive.core.model.MotionState
import com.innova.drive.core.model.ParkedLocation
import com.innova.drive.core.model.Place
import com.innova.drive.core.model.PlaceCategory
import com.innova.drive.core.model.PlacesRepository
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.model.RoadRiskEstimate
import com.innova.drive.core.model.RoadRiskLevel
import com.innova.drive.core.model.SafetyController
import com.innova.drive.core.model.SafetyState
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TrafficRepository
import com.innova.drive.core.model.TrafficSummary
import com.innova.drive.core.model.TripRepository
import com.innova.drive.core.model.TripStats
import com.innova.drive.core.model.WeatherCondition
import com.innova.drive.core.model.WeatherReport
import com.innova.drive.core.model.WeatherRepository
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.util.Optional
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyDuty
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal val NOW: Instant = Instant.parse("2026-12-08T11:26:00Z")
internal val HERE = GeoPoint(39.92, 32.85)
private val provenance = DataProvenance("test", NOW)

internal fun <T> ok(data: T): DataResult<T> = DataResult.Success(data, provenance)

internal class FakeFuel : FuelRepository {
    var result: DataResult<List<FuelStation>> = ok(emptyList())
    val queries = mutableListOf<FuelQuery>()
    override suspend fun nearbyStations(query: FuelQuery, forceRefresh: Boolean): DataResult<List<FuelStation>> {
        queries += query
        return result
    }
}

internal class FakePlaces : PlacesRepository {
    var result: DataResult<List<Place>> = ok(emptyList())
    val categories = mutableListOf<PlaceCategory>()
    override suspend fun nearby(center: GeoPoint, category: PlaceCategory, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Place>> {
        categories += category
        return result
    }
}

internal class FakeWeather : WeatherRepository {
    var result: DataResult<WeatherReport> = DataResult.Error(AppError.NoData)
    override suspend fun weather(at: GeoPoint, forceRefresh: Boolean) = result
}

internal class FakeTrip : TripRepository {
    override val activeTrip = MutableStateFlow<TripStats?>(null)
    override val history = MutableStateFlow<List<TripStats>>(emptyList())
    override val lastParkedLocation = MutableStateFlow<ParkedLocation?>(null)
    override suspend fun startTrip() = Unit
    override suspend fun stopTrip() = Unit
    override suspend fun saveParkedLocation(location: GeoPoint, note: String?) {
        lastParkedLocation.value = ParkedLocation(location, NOW, note)
    }
    override suspend fun deleteHistory() = Unit
}

internal class FakeSettings(initial: AppSettings = AppSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settings.value = transform(settings.value)
    }
}

internal class FakeSafety : SafetyController {
    override val state: StateFlow<SafetyState> =
        MutableStateFlow(SafetyState(MotionState.UNKNOWN, false, false, null, null, false))
    val speeds = mutableListOf<Float?>()
    var unavailableCalls = 0
    override fun onCarConnectionChanged(connected: Boolean) = Unit
    override fun onCarSpeed(metersPerSecond: Float?) { speeds += metersPerSecond }
    override fun onCarSpeedUnavailable() { unavailableCalls++ }
    override fun confirmParked(): Boolean = false
}

internal class FakeLocation : CarLocationSource {
    var result: DataResult<GeoPoint> = ok(HERE)
    override suspend fun current(): DataResult<GeoPoint> = result
}

/** Default: no TomTom key configured (the keyless path). */
internal class FakeTraffic : TrafficRepository {
    var result: DataResult<TrafficSummary> = DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))
    var calls = 0
    override suspend fun summary(center: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<TrafficSummary> {
        calls++
        return result
    }
}

internal class FakeFavorites : FavoriteLocationRepository {
    override val favorites = MutableStateFlow<List<FavoriteLocation>>(emptyList())
    override suspend fun save(kind: FavoriteKind, location: GeoPoint, address: String?) {
        favorites.value = favorites.value.filterNot { it.kind == kind } + FavoriteLocation(kind.ordinal.toLong(), kind, kind.name, location, address)
    }
    override suspend fun remove(kind: FavoriteKind) {
        favorites.value = favorites.value.filterNot { it.kind == kind }
    }
}

internal class FakePharmacy : PharmacyRepository {
    override val coverage = listOf(
        PharmacyCoverage(35, "İzmir", "İzmir Büyükşehir Belediyesi Açık Veri", "https://source.example.test/izmir", "CC BY 4.0"),
        PharmacyCoverage(6, "Ankara", "Ankara Eczacı Odası", "https://source.example.test/ankara", "Ankara Eczacı Odası"),
    )
    var onDuty: DataResult<OnDutyPharmacies> = DataResult.Error(AppError.Unsupported("pharmacy-duty:34"))
    var nearby: DataResult<List<Pharmacy>> = ok(emptyList())
    var nearbyCalls = 0
    override suspend fun onDutyNear(near: GeoPoint, forceRefresh: Boolean) = onDuty
    override suspend fun onDutyInProvince(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean) = onDuty
    override suspend fun nearbyDutyUnknown(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Pharmacy>> {
        nearbyCalls++
        return nearby
    }
}

internal class FakeEarthquakes : EarthquakeRepository {
    var result: DataResult<EarthquakeFeed> = ok(EarthquakeFeed(emptyList(), emptyMap(), emptySet()))
    val requests = mutableListOf<Pair<GeoPoint?, Double>>()
    override suspend fun recent(near: GeoPoint?, window: java.time.Duration, minMagnitude: Double, forceRefresh: Boolean): DataResult<EarthquakeFeed> {
        requests += near to minMagnitude
        return result
    }
}

internal class FakeSpeedLimit : SpeedLimitRepository {
    val readings = MutableSharedFlow<DataResult<SpeedLimitReading>>(replay = 1)
    var collectors = 0
    override suspend fun lookup(query: SpeedLimitQuery, forceRefresh: Boolean): DataResult<SpeedLimitReading> = DataResult.Error(AppError.NoData)
    override fun observe(positions: Flow<SpeedLimitQuery>): Flow<DataResult<SpeedLimitReading>> = readings
    override fun observeCurrentLocation(): Flow<DataResult<SpeedLimitReading>> = readings.onStart { collectors++ }
}

internal fun pharmacy(id: String, status: PharmacyDutyStatus, distance: Double?, phone: String? = "0232 123 45 67") = Pharmacy(
    id = id,
    name = "Eczane $id",
    address = "Adres $id",
    phone = phone,
    location = GeoPoint(38.42, 27.14),
    distanceMeters = distance,
    district = "Konak",
    note = null,
    dutyStatus = status,
    duty = if (status == PharmacyDutyStatus.ON_DUTY) PharmacyDuty(java.time.LocalDate.of(2026, 12, 8), null, "2026-12-08") else null,
    sourceName = if (status == PharmacyDutyStatus.ON_DUTY) "İzmir Büyükşehir Belediyesi Açık Veri" else "OpenStreetMap",
)

internal class TestDeps(context: Context) {
    val fuel = FakeFuel()
    val places = FakePlaces()
    val weather = FakeWeather()
    val trip = FakeTrip()
    val settings = FakeSettings()
    val safety = FakeSafety()
    val location = FakeLocation()
    val traffic = FakeTraffic()
    val favorites = FakeFavorites()
    val pharmacy = FakePharmacy()
    val earthquake = FakeEarthquakes()
    val speedLimit = FakeSpeedLimit()
    val toll = FakeToll()
    val deps = CarScreenDependencies(
        fuel = fuel,
        places = places,
        weather = weather,
        trip = trip,
        settings = settings,
        safety = safety,
        location = location,
        time = TimeSource { NOW.toEpochMilli() },
        connectionMonitor = CarConnectionMonitor(context, safety),
        surfaceContent = Optional.empty(),
        traffic = traffic,
        favorites = favorites,
        pharmacy = pharmacy,
        earthquake = earthquake,
        speedLimit = speedLimit,
        toll = toll,
    )
}

internal fun fuelStation(id: String, brand: String?, distance: Double, vararg prices: FuelPrice) = FuelStation(
    id = id,
    name = "İstasyon $id",
    brand = brand?.lowercase(),
    brandDisplayName = brand,
    location = GeoPoint(39.9, 32.8),
    distanceMeters = distance,
    address = "Atatürk Blv. $id",
    openingHours = "24/7",
    prices = prices.toList(),
)

internal fun price(type: FuelType, value: String, kind: PriceKind) =
    FuelPrice(type, BigDecimal(value), kind, NOW.minusSeconds(3600), "Dağıtıcı sitesi")

internal fun weatherReport() = WeatherReport(
    placeName = "Çankaya",
    location = HERE,
    current = CurrentWeather(
        temperatureC = 1.4, apparentTemperatureC = -2.0, humidityPercent = 90, windSpeedKmh = 18.0, windGustKmh = null,
        precipitationMm = 0.0, visibilityMeters = 800.0, condition = WeatherCondition.FOG, isDay = true,
    ),
    hourly = (0 until 6).map {
        HourlyForecast(NOW.plusSeconds(3600L * it), 1.0 + it, 20 + it, 0.0, 0.0, WeatherCondition.CLOUDY)
    },
    sunrise = null,
    sunset = null,
    risk = RoadRiskEstimate(RoadRiskLevel.MODERATE, RoadRiskLevel.HIGH, RoadRiskLevel.LOW, RoadRiskLevel.NONE, emptyList()),
)

internal fun trip() = TripStats(
    id = 1, startedAt = NOW.minusSeconds(1500), endedAt = null, distanceMeters = 12_400.0,
    movingDuration = Duration.ofMinutes(20), totalDuration = Duration.ofMinutes(25), averageSpeedKmh = 37.2,
    maxSpeedKmh = 92.0, currentAltitudeMeters = null, currentBearingDegrees = null, estimatedFuelCostTry = BigDecimal("85.4"),
)
