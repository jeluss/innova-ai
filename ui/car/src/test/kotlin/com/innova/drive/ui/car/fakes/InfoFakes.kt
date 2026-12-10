package com.innova.drive.ui.car.fakes

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MatchedRoad
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyDuty
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.PharmacyRepository
import com.innova.drive.core.model.SpeedCamera
import com.innova.drive.core.model.SpeedCameraKind
import com.innova.drive.core.model.SpeedLimit
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitRepository
import com.innova.drive.core.model.SpeedLimitStatus
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

// TEST-ONLY sample data for the pharmacy / earthquake / speed-limit screens ("Örnek"/"Test" names).

object InfoTestData {
    val coverage = PharmacyCoverage(35, "Örnek İl", "Test Açık Veri", "https://test.invalid/eczane", "Test Açık Veri, CC BY 4.0")

    val onDuty = listOf(
        Pharmacy(
            "test:1", "Örnek Eczanesi", "Test Cad. 1", "0232 000 00 00", GeoPoint(41.001, 29.001), 650.0, "Örnek İlçe",
            "Test Hastanesi karşısı", PharmacyDutyStatus.ON_DUTY, PharmacyDuty(LocalDate.of(2026, 1, 20), null, null), "Test Açık Veri",
        ),
        Pharmacy(
            "test:2", "Deneme Eczanesi", null, null, null, null, "Deneme İlçe", null, PharmacyDutyStatus.ON_DUTY,
            PharmacyDuty(LocalDate.of(2026, 1, 20), null, null), "Test Açık Veri",
        ),
    )

    val osm = listOf(
        Pharmacy("osm:node/1", "Örnek OSM Eczanesi", null, null, GeoPoint(41.002, 29.0), 900.0, null, null, PharmacyDutyStatus.UNKNOWN, null, "OpenStreetMap"),
    )

    private fun report(source: EarthquakeSource, mag: Double, status: String?, minutesAgo: Long) = EarthquakeReport(
        source, "$source-$mag", TestData.now.minus(Duration.ofMinutes(minutesAgo)), GeoPoint(38.0, 27.0), 7.0, mag, "ML", "Örnek Yer (Test)", status,
    )

    val quakes = listOf(
        Earthquake(
            "AFAD:1", TestData.now.minus(Duration.ofMinutes(12)), GeoPoint(38.0, 27.0), 7.0, 4.7, "ML", "Örnek Yer (Test)", "Test", null, 86.0,
            EarthquakeSource.AFAD,
            listOf(report(EarthquakeSource.AFAD, 4.7, null, 12), report(EarthquakeSource.KANDILLI, 4.9, "İlksel", 12)),
        ),
        Earthquake(
            "KANDILLI:2", TestData.now.minus(Duration.ofMinutes(140)), GeoPoint(40.0, 30.0), 10.0, 2.4, "ML", "Deneme Köyü (Test)", "Test", null, 420.0,
            EarthquakeSource.KANDILLI, listOf(report(EarthquakeSource.KANDILLI, 2.4, "REVIZE01", 140)),
        ),
    )

    val feed = EarthquakeFeed(quakes, failedSources = emptyMap(), cachedSources = emptySet())

    val camera = SpeedCamera("cam1", SpeedCameraKind.SPEED_CAMERA, GeoPoint(41.0, 29.0), 300.0, 50, null, true)

    fun reading(kmh: Int = 50, kind: SpeedLimitKind = SpeedLimitKind.OSM_TAGGED, status: SpeedLimitStatus = SpeedLimitStatus.OK) = SpeedLimitReading(
        status = status,
        limit = if (status == SpeedLimitStatus.OK) SpeedLimit(kmh, kind, kmh.toString(), null) else null,
        road = MatchedRoad(1, "Örnek Cad.", null, "primary", 5.0, false),
        cameras = listOf(camera),
        at = TestData.now,
    )
}

class FakePharmacyRepository(
    var dutyResult: DataResult<OnDutyPharmacies> = DataResult.Success(OnDutyPharmacies(InfoTestData.coverage, LocalDate.of(2026, 1, 20), InfoTestData.onDuty), TestData.provenance),
    var osmResult: DataResult<List<Pharmacy>> = DataResult.Success(InfoTestData.osm, TestData.provenance),
) : PharmacyRepository {
    var osmCalls = 0
    override val coverage: List<PharmacyCoverage> = listOf(InfoTestData.coverage)
    override suspend fun onDutyNear(near: GeoPoint, forceRefresh: Boolean) = dutyResult
    override suspend fun onDutyInProvince(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean) = dutyResult
    override suspend fun nearbyDutyUnknown(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Pharmacy>> {
        osmCalls++
        return osmResult
    }
}

class FakeEarthquakeRepository(var result: DataResult<EarthquakeFeed> = DataResult.Success(InfoTestData.feed, TestData.provenance)) : EarthquakeRepository {
    val nearArgs = mutableListOf<GeoPoint?>()
    override suspend fun recent(near: GeoPoint?, window: Duration, minMagnitude: Double, forceRefresh: Boolean): DataResult<EarthquakeFeed> {
        nearArgs += near
        return result
    }
}

class FakeSpeedLimitRepository(initial: DataResult<SpeedLimitReading>? = null) : SpeedLimitRepository {
    val readings = MutableStateFlow(initial)
    var observers = 0
    override suspend fun lookup(query: SpeedLimitQuery, forceRefresh: Boolean): DataResult<SpeedLimitReading> =
        readings.value ?: DataResult.Error(AppError.NoData)
    override fun observe(positions: Flow<SpeedLimitQuery>): Flow<DataResult<SpeedLimitReading>> = readings.filterNotNull()
    override fun observeCurrentLocation(): Flow<DataResult<SpeedLimitReading>> {
        observers++
        return readings.filterNotNull()
    }
}
