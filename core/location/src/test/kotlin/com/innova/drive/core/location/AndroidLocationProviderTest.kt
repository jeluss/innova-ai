package com.innova.drive.core.location

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AndroidLocationProviderTest {
    private lateinit var app: Application
    private lateinit var lm: LocationManager

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    private fun grant() = shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun location(lat: Double, lon: Double, ageMs: Long = 0, provider: String = LocationManager.GPS_PROVIDER) = Location(provider).apply {
        latitude = lat
        longitude = lon
        accuracy = 8f
        speed = 12.5f
        bearing = 90f
        altitude = 850.0
        time = System.currentTimeMillis() - ageMs
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - ageMs * 1_000_000
    }

    @Test fun withoutPermissionCurrentLocationIsPermissionDenied() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val provider = AndroidLocationProvider(app)
        val result = provider.currentLocation()
        assertTrue(result is DataResult.Error && result.error is AppError.PermissionDenied)
        assertEquals(LocationPermission.DENIED, provider.permission.value)
    }

    @Test fun withoutPermissionUpdatesEmitErrorAndComplete() = runTest {
        val provider = AndroidLocationProvider(app)
        val items = provider.locationUpdates().toList()
        assertEquals(1, items.size)
        assertTrue((items[0] as DataResult.Error).error is AppError.PermissionDenied)
    }

    @Test fun permissionRefreshReflectsGrant() {
        val provider = AndroidLocationProvider(app)
        assertEquals(LocationPermission.DENIED, provider.permission.value)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        provider.refreshPermission()
        assertEquals(LocationPermission.APPROXIMATE, provider.permission.value)
        grant()
        provider.refreshPermission()
        assertEquals(LocationPermission.PRECISE, provider.permission.value)
    }

    @Test fun locationServicesOffIsUnavailable() = runTest {
        grant()
        shadowOf(lm).setLocationEnabled(false)
        val result = AndroidLocationProvider(app).currentLocation()
        assertTrue(result is DataResult.Error && result.error == AppError.LocationUnavailable)
    }

    @Test fun freshLastKnownFixIsReturned() = runTest {
        grant()
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, location(41.0, 29.0, ageMs = 1_000))
        val result = AndroidLocationProvider(app).currentLocation(maxAgeMs = 60_000)
        assertTrue(result is DataResult.Success)
        val fix = (result as DataResult.Success).data
        assertEquals(41.0, fix.point.latitude, 1e-9)
        assertEquals(45f, fix.speedKmh!!, 0.01f)
    }

    @Test fun updatesFromPlatformProviderStopWhenCollectorCancels() = runTest {
        grant()
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val provider = AndroidLocationProvider(app)
        val received = mutableListOf<DataResult<LocationFix>>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            provider.locationUpdates(intervalMs = 1_000, highAccuracy = true).collect { received += it }
        }
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(lm).simulateLocation(location(40.99, 29.03))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, received.size)
        assertEquals(40.99, (received[0] as DataResult.Success).data.point.latitude, 1e-9)
        job.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(lm).simulateLocation(location(41.5, 29.5))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, received.size)
    }

    @Test fun toFixMapsOptionalFields() {
        val bare = Location("network").apply { latitude = 39.9; longitude = 32.8; time = 5 }
        val fix = AndroidLocationProvider.toFix(bare)
        assertNull(fix.accuracyMeters)
        assertNull(fix.speedMetersPerSecond)
        assertNull(fix.bearingDegrees)
        assertNull(fix.altitudeMeters)
        assertEquals("network", fix.provider)
    }

    private fun enableGps() {
        grant()
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    @Test fun quickLocationUsesRecentParkedFixWithoutWaiting() = runTest {
        enableGps()
        val parked = location(41.0, 29.0, ageMs = 3 * 60_000L).apply { speed = 0f }
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, parked)
        val result = AndroidLocationProvider(app).quickLocation(timeoutMs = 50)
        assertTrue(result is DataResult.Success)
        assertEquals(41.0, (result as DataResult.Success).data.point.latitude, 1e-9)
    }

    @Test fun quickLocationDoesNotTrustAnOldFixTakenWhileDriving() = runTest {
        enableGps()
        val driving = location(41.0, 29.0, ageMs = 2 * 60_000L) // speed 12.5 m/s ≈ 45 km/h
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, driving)
        val result = AndroidLocationProvider(app).quickLocation(timeoutMs = 50)
        // No fresh fix arrives in the test → the old fix only comes back as stale cache, never as current position.
        assertTrue(result is DataResult.Error)
        assertEquals(41.0, (result as DataResult.Error).cached!!.point.latitude, 1e-9)
    }

    @Test fun quickLocationRejectsInaccurateFix() = runTest {
        enableGps()
        val coarse = location(41.0, 29.0, ageMs = 10_000).apply { accuracy = 2_000f; speed = 0f }
        shadowOf(lm).setLastKnownLocation(LocationManager.GPS_PROVIDER, coarse)
        val result = AndroidLocationProvider(app).quickLocation(timeoutMs = 50)
        assertTrue(result is DataResult.Error)
    }

    @Test fun quickLocationWithoutPermissionIsDenied() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val result = AndroidLocationProvider(app).quickLocation()
        assertTrue(result is DataResult.Error && result.error is AppError.PermissionDenied)
    }
}
