package com.innova.drive.data.fuel

import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelSort
import com.innova.drive.core.model.FuelStation
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.PriceKind
import com.innova.drive.core.network.geocode.ReverseGeocode
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.region.IstanbulSide
import com.innova.drive.data.fuel.text.TurkishText
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelPureTest {
    @Test fun turkishFoldingAndPrices() {
        assertEquals("KADIKOY", TurkishText.fold("Kadıköy"))
        assertEquals("ISTANBUL ANADOLU", TurkishText.fold("İstanbul / Anadolu"))
        assertEquals("sanliurfa", TurkishText.slug("Şanlıurfa"))
        assertEquals(BigDecimal("72.47"), TurkishText.parsePrice("72,47"))
        assertEquals(BigDecimal("85.60"), TurkishText.parsePrice(" 85.6 "))
        assertNull(TurkishText.parsePrice("-"))
        assertNull(TurkishText.parsePrice("4.377273")) // 2016 EPDK row: implausible today
        assertNull(TurkishText.parsePrice("abc"))
    }

    @Test fun brandNormalization() {
        assertEquals("shell", FuelBrands.fromOsmTags(mapOf("brand" to "Shell", "operator" to "Opet")))
        assertEquals("po", FuelBrands.fromOsmTags(mapOf("name" to "Petrol Ofisi Kadıköy")))
        assertEquals("po", FuelBrands.fromOsmTags(mapOf("brand" to "PO")))
        assertEquals("tp", FuelBrands.fromOsmTags(mapOf("brand" to "Türkiye Petrolleri")))
        assertEquals("totalenergies", FuelBrands.fromOsmTags(mapOf("brand" to "TotalEnergies")))
        assertEquals("totalenergies", FuelBrands.fromOsmTags(mapOf("name" to "Total")))
        assertEquals("moil", FuelBrands.fromOsmTags(mapOf("name" to "M Oil")))
        assertEquals("opet", FuelBrands.fromOsmTags(mapOf("name" to "Yıldız Petrol", "operator" to "OPET")))
        assertNull(FuelBrands.fromOsmTags(mapOf("name" to "Yıldız Petrol")))
        assertNull(FuelBrands.fromOsmTags(mapOf("name" to "Gökhan Akaryakıt"))) // "GO" only as a whole word
        assertEquals("tp", FuelBrands.fromEpdkBrand("T"))
        assertEquals("totalenergies", FuelBrands.fromEpdkBrand("TOTALENERGİES"))
        assertNull(FuelBrands.fromEpdkBrand("ALFOİL"))
        assertEquals("po", FuelBrands.fromLpgLicensee("PETROL OFİSİ ANONİM ŞİRKETİ"))
        assertNull(FuelBrands.fromLpgLicensee("SOCAR TURKEY AKARYAKIT DEPOLAMA ANONİM ŞİRKETİ"))
    }

    @Test fun regionFromGeocode() {
        val kadikoy = FuelRegion.from(ReverseGeocode("İstanbul", "Kadıköy", "Fenerbahçe", "tr", 34, null))!!
        assertEquals(IstanbulSide.ANADOLU, kadikoy.istanbulSide)
        assertEquals(341, kadikoy.epdkPlateParam)
        assertEquals("34:KADIKOY", kadikoy.key)
        val cankaya = FuelRegion.from(ReverseGeocode("Ankara", "Çankaya", null, "tr", null, null))!!
        assertEquals(6, cankaya.plateCode)
        assertEquals(6, cankaya.epdkPlateParam)
        assertNull(FuelRegion.from(ReverseGeocode("Bayern", "München", null, "de", null, null)))
        assertNull(FuelRegion.from(ReverseGeocode(null, "Kadıköy", null, "tr", null, null)))
        val unknownSide = FuelRegion.from(ReverseGeocode("İstanbul", null, null, "tr", 34, null))!!
        assertNull(unknownSide.epdkPlateParam)
        assertEquals(3, FuelRegion.from(ReverseGeocode("Afyon", null, null, "tr", null, null))!!.plateCode)
    }

    @Test fun stationMapperRules() {
        val region = FuelRegion("Ankara", "ANKARA", 6, null, null, null)
        assertTrue(FuelStationMapper.outsideRegion(mapOf("addr:province" to "Kırıkkale"), region))
        assertTrue(FuelStationMapper.outsideRegion(mapOf("addr:city" to "Konya"), region))
        assertFalse(FuelStationMapper.outsideRegion(mapOf("addr:city" to "Çankaya"), region)) // district, not a province
        assertFalse(FuelStationMapper.outsideRegion(mapOf("addr:province" to "Ankara"), region))
        assertFalse(FuelStationMapper.sells(mapOf("fuel:lpg" to "no"), FuelType.LPG))
        assertTrue(FuelStationMapper.sells(emptyMap(), FuelType.LPG))
        assertFalse(FuelStationMapper.sells(mapOf("fuel:diesel" to "no"), FuelType.DIESEL))
    }

    private fun station(id: String, dist: Double, brand: String?, price: String?) = FuelStation(
        id = id, name = id, brand = brand, brandDisplayName = null, location = GeoPoint(39.9, 32.8), distanceMeters = dist,
        address = null, openingHours = null,
        prices = price?.let { listOf(FuelPrice(FuelType.GASOLINE, BigDecimal(it), PriceKind.BRAND_DISTRICT, Instant.EPOCH, "x")) }.orEmpty(),
    )

    private val stations = listOf(
        station("a", 300.0, "opet", null),
        station("b", 800.0, "shell", "72.50"),
        station("c", 1500.0, "po", "72.10"),
        station("d", 4000.0, "tp", "71.90"),
        station("e", 100.0, null, null),
    )

    @Test fun sortNearest() {
        assertEquals(listOf("e", "a", "b", "c", "d"), FuelSorter.sort(stations, FuelType.GASOLINE, FuelSort.NEAREST, emptySet()).map { it.id })
    }

    @Test fun sortCheapestPutsUnpricedLast() {
        assertEquals(listOf("d", "c", "b", "e", "a"), FuelSorter.sort(stations, FuelType.GASOLINE, FuelSort.CHEAPEST, emptySet()).map { it.id })
        // No diesel prices at all → plain distance order.
        assertEquals(listOf("e", "a", "b", "c", "d"), FuelSorter.sort(stations, FuelType.DIESEL, FuelSort.CHEAPEST, emptySet()).map { it.id })
    }

    @Test fun sortPreferredBrand() {
        assertEquals(listOf("b", "d", "e", "a", "c"), FuelSorter.sort(stations, FuelType.GASOLINE, FuelSort.PREFERRED_BRAND, setOf("shell", "tp")).map { it.id })
    }

    @Test fun sortBalanced() {
        // b: price 1.0, dist 0 → 0.5; c: price 0.333, dist 0.219 → 0.276; d: price 0, dist 1 → 0.5 (tie → nearer first)
        assertEquals(listOf("c", "b", "d", "e", "a"), FuelSorter.sort(stations, FuelType.GASOLINE, FuelSort.BALANCED, emptySet()).map { it.id })
    }
}
