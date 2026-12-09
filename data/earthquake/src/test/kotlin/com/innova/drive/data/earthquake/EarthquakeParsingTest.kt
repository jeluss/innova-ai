package com.innova.drive.data.earthquake

import com.innova.drive.core.model.EarthquakeSource
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.network.UnexpectedResponseException
import java.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarthquakeParsingTest {
    private val json = EarthquakeTestSupport.json

    private fun afad(name: String) =
        json.decodeFromString(ListSerializer(AfadEventDto.serializer()), EarthquakeTestSupport.text(name))

    private fun kandilliPage() = String(EarthquakeTestSupport.bytes("kandilli_lst0.html"), charset("windows-1254"))

    @Test fun afadRealFixtureMapsAllRowsAsUtc() {
        val rows = afad("afad_m3_week.json").mapNotNull(AfadClient::map)
        assertEquals(28, rows.size)
        val first = rows.first()
        assertEquals("736719", first.report.sourceEventId)
        assertEquals(Instant.parse("2026-12-09T16:38:05Z"), first.report.time)
        assertEquals(3.2, first.report.magnitude, 0.0)
        assertEquals("ML", first.report.magnitudeType)
        assertEquals(10.51, first.report.depthKm, 1e-9)
        assertEquals("Kahramanmaraş", first.province)
        assertEquals("Göksun", first.district)
        val updated = rows.single { it.report.sourceEventId == "736148" }
        assertEquals(5.5, updated.report.magnitude, 0.0)
        assertEquals("MW", updated.report.magnitudeType)
        assertEquals("güncellendi", updated.report.solutionStatus)
    }

    @Test fun afadRowWithBrokenNumbersIsDroppedNotGuessed() {
        val dto = afad("afad_recent.json").first()
        assertNull(AfadClient.map(dto.copy(magnitude = "")))
        assertNull(AfadClient.map(dto.copy(latitude = "abc")))
        assertNull(AfadClient.map(dto.copy(date = "09.12.2026")))
        assertNull(AfadClient.map(dto.copy(depth = null)))
    }

    @Test fun kandilliRealPageParsesLocalTimeAndMagnitudes() {
        val rows = KandilliClient.parse(kandilliPage())
        assertEquals(25, rows.size)
        val goksun = rows[1]
        assertEquals("YANTEPE-GOKSUN (KAHRAMANMARAS)", goksun.place)
        assertEquals("İlksel", goksun.quality)
        assertNull(goksun.md)
        assertEquals(3.1, goksun.ml!!, 0.0)
        val report = KandilliClient.map(goksun)!!
        // Kandilli prints Türkiye local time (UTC+3).
        assertEquals(Instant.parse("2026-12-09T16:38:04Z"), report.time)
        assertEquals("Mw", report.magnitudeType)
        assertEquals(EarthquakeSource.KANDILLI, report.source)
        val first = KandilliClient.map(rows[0])!!
        assertEquals("ML", first.magnitudeType) // Mw "-.-" → ML
        assertEquals(1.7, first.magnitude, 0.0)
        val revised = rows.first { it.quality.startsWith("REVIZE") }
        assertEquals("REVIZE01 (2026.12.09 14:48:57)", revised.quality)
    }

    @Test(expected = UnexpectedResponseException::class)
    fun kandilliPageWithoutTableIsAnError() {
        KandilliClient.parse("<html><body>Bakım çalışması</body></html>")
    }

    @Test fun mergerJoinsSameEventAcrossAgencies() {
        val afad = afad("afad_recent.json").mapNotNull(AfadClient::map)
        val kandilli = KandilliClient.parse(kandilliPage()).mapNotNull(KandilliClient::map)
        val near = GeoPoint(37.5753, 36.9228) // Kahramanmaraş centre
        val merged = EarthquakeMerger.merge(afad, kandilli, near)
        val goksun = merged.single { it.id == "AFAD:736719" }
        assertEquals(EarthquakeSource.AFAD, goksun.primary)
        assertEquals(setOf(EarthquakeSource.AFAD, EarthquakeSource.KANDILLI), goksun.reports.map { it.source }.toSet())
        assertEquals(3.2, goksun.magnitude, 0.0) // AFAD headline value
        assertTrue(goksun.distanceKm!! in 50.0..60.0)
        // Ovacık 16:50:24Z (AFAD) vs 19:50:23 local (Kandilli) → one event.
        assertEquals(1, merged.count { it.id == "AFAD:736721" && it.reports.size == 2 })
        // Every Kandilli row either merged or stands alone; nothing lost, nothing duplicated.
        val kandilliCount = merged.sumOf { e -> e.reports.count { it.source == EarthquakeSource.KANDILLI } }
        assertEquals(kandilli.size, kandilliCount)
        assertEquals(merged.sortedByDescending { it.time }, merged)
    }

    @Test fun mergerKeepsDistinctNearbyEventsApart() {
        val a = KandilliClient.map(KandilliClient.parse(kandilliPage())[14])!! // 14:48:57 Buharkent M3.1
        val b = KandilliClient.map(KandilliClient.parse(kandilliPage())[15])!! // 14:46:37 Buharkent M1.9
        assertTrue(a.location.distanceTo(b.location) < 5_000)
        assertTrue(!EarthquakeMerger.sameEvent(a, b)) // 140 s apart
    }
}
