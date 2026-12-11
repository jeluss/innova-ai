package com.innova.drive.ui.phone.fakes

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.Earthquake
import com.innova.drive.core.model.EarthquakeFeed
import com.innova.drive.core.model.EarthquakeReport
import com.innova.drive.core.model.EarthquakeRepository
import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.ExternalMediaController
import com.innova.drive.core.model.ExternalPlayback
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MediaSessionAccess
import com.innova.drive.core.model.OnDutyPharmacies
import com.innova.drive.core.model.Pharmacy
import com.innova.drive.core.model.PharmacyCoverage
import com.innova.drive.core.model.PharmacyDuty
import com.innova.drive.core.model.PharmacyDutyStatus
import com.innova.drive.core.model.PharmacyRepository
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

// TEST-ONLY fakes and sample data for the pharmacy, earthquake and compatibility screens. Names are prefixed
// "Örnek"/"Test" so they can never be mistaken for real pharmacies or events.

object V3TestData {
    val coverageA = PharmacyCoverage(35, "Örnek İl A", "Test kaynağı A", "https://test.invalid/a", "Test lisansı A")
    val coverageB = PharmacyCoverage(6, "Örnek İl B", "Test kaynağı B", "https://test.invalid/b", "Test lisansı B")

    val dutyPharmacy = Pharmacy(
        id = "test:1", name = "Örnek Eczanesi", address = "Test Mah. Örnek Sk. No:1", phone = "0232 000 00 00",
        location = GeoPoint(38.42, 27.14), distanceMeters = 850.0, district = "Örnek İlçe", note = "Test hastanesi karşısı",
        dutyStatus = PharmacyDutyStatus.ON_DUTY,
        duty = PharmacyDuty(LocalDate.of(2026, 1, 20), LocalDateTime.of(2026, 1, 20, 8, 0), "2026-01-20T08:00:00"),
        sourceName = "Test kaynağı A",
    )
    val osmPharmacy = Pharmacy(
        id = "osm:node/1", name = "Test Eczanesi (OSM)", address = null, phone = null,
        location = GeoPoint(41.01, 29.01), distanceMeters = 420.0, district = null, note = null,
        dutyStatus = PharmacyDutyStatus.UNKNOWN, duty = null, sourceName = "OpenStreetMap",
    )
    val onDuty = OnDutyPharmacies(coverageA, LocalDate.of(2026, 1, 20), listOf(dutyPharmacy))

    private fun report(source: EarthquakeSource, mag: Double, status: String?) = EarthquakeReport(
        source, "test-$source-$mag", TestData.now.minusSeconds(720), GeoPoint(38.0, 28.0), 7.2, mag, "ML", "Örnek Yer (Test)", status,
    )

    val quakeBig = Earthquake(
        id = "AFAD:test1", time = TestData.now.minusSeconds(720), location = GeoPoint(38.0, 28.0), depthKm = 7.2,
        magnitude = 4.6, magnitudeType = "ML", place = "Örnek Yer (Test)", province = "Örnek", district = null,
        distanceKm = 132.0, primary = EarthquakeSource.AFAD,
        reports = listOf(report(EarthquakeSource.AFAD, 4.6, null), report(EarthquakeSource.KANDILLI, 4.4, "REVIZE01")),
    )
    val quakeSmallProvisional = Earthquake(
        id = "KANDILLI:test2", time = TestData.now.minusSeconds(7_200), location = GeoPoint(39.0, 29.0), depthKm = 5.0,
        magnitude = 2.1, magnitudeType = "ML", place = "Test Köyü (Örnek)", province = null, district = null,
        distanceKm = null, primary = EarthquakeSource.KANDILLI,
        reports = listOf(report(EarthquakeSource.KANDILLI, 2.1, "İlksel")),
    )
    val feed = EarthquakeFeed(listOf(quakeBig, quakeSmallProvisional), emptyMap(), emptySet())
}

class FakePharmacyRepository(
    override val coverage: List<PharmacyCoverage> = listOf(V3TestData.coverageB, V3TestData.coverageA),
    var nearResult: DataResult<OnDutyPharmacies> = DataResult.Success(V3TestData.onDuty, TestData.provenance),
    var provinceResult: DataResult<OnDutyPharmacies> = DataResult.Success(V3TestData.onDuty, TestData.provenance),
    var osmResult: DataResult<List<Pharmacy>> = DataResult.Success(listOf(V3TestData.osmPharmacy), TestData.provenance),
) : PharmacyRepository {
    val calls = mutableListOf<String>()
    override suspend fun onDutyNear(near: GeoPoint, forceRefresh: Boolean): DataResult<OnDutyPharmacies> {
        calls += "near"
        return nearResult
    }
    override suspend fun onDutyInProvince(plateCode: Int, near: GeoPoint?, forceRefresh: Boolean): DataResult<OnDutyPharmacies> {
        calls += "province:$plateCode"
        return provinceResult
    }
    override suspend fun nearbyDutyUnknown(near: GeoPoint, radiusMeters: Int, forceRefresh: Boolean): DataResult<List<Pharmacy>> {
        calls += "osm"
        return osmResult
    }
}

class FakeEarthquakeRepository(var result: DataResult<EarthquakeFeed> = DataResult.Success(V3TestData.feed, TestData.provenance)) : EarthquakeRepository {
    val nearPoints = mutableListOf<GeoPoint?>()
    override suspend fun recent(near: GeoPoint?, window: Duration, minMagnitude: Double, forceRefresh: Boolean): DataResult<EarthquakeFeed> {
        nearPoints += near
        return result
    }
}

class FakeExternalMediaController(
    access: MediaSessionAccess = MediaSessionAccess.NOT_GRANTED,
    playback: ExternalPlayback? = null,
) : ExternalMediaController {
    val accessFlow = MutableStateFlow(access)
    val playbackFlow = MutableStateFlow(playback)
    var refreshCalls = 0
    val commands = mutableListOf<String>()
    override val access: Flow<MediaSessionAccess> = accessFlow
    override val nowPlaying: Flow<ExternalPlayback?> = playbackFlow
    override val listenerComponent: String? = "com.innova.drive/test.Listener"
    override fun refreshAccess() { refreshCalls++ }
    override suspend fun artwork(): ByteArray? = null
    override suspend fun playPause() { commands += "playPause" }
    override suspend fun skipNext() { commands += "next" }
    override suspend fun skipPrevious() { commands += "previous" }
}

/** Errors used by the error-state tests. */
val unsupportedProvince: AppError = AppError.Unsupported("pharmacy-duty:34")
