package com.innova.drive.data.fuel

import com.innova.drive.core.model.FuelPrice
import com.innova.drive.core.model.FuelType
import com.innova.drive.core.model.PriceKind
import com.innova.drive.data.fuel.FuelTestSupport.ADANA
import com.innova.drive.data.fuel.FuelTestSupport.ANKARA_CANKAYA
import com.innova.drive.data.fuel.FuelTestSupport.BESIKTAS
import com.innova.drive.data.fuel.FuelTestSupport.KADIKOY
import com.innova.drive.data.fuel.FuelTestSupport.ZEYTINBURNU
import com.innova.drive.data.fuel.FuelTestSupport.client
import com.innova.drive.data.fuel.FuelTestSupport.fixture
import com.innova.drive.data.fuel.FuelTestSupport.json
import com.innova.drive.data.fuel.region.FuelRegion
import com.innova.drive.data.fuel.source.AytemizSource
import com.innova.drive.data.fuel.source.EpdkLpgSource
import com.innova.drive.data.fuel.source.EpdkPetrolSource
import com.innova.drive.data.fuel.source.PetrolOfisiSource
import com.innova.drive.data.fuel.source.ShellSource
import com.innova.drive.data.fuel.source.TpSource
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parsers against real, trimmed responses captured 2026-12-08 (docs/API_RESEARCH.md §5). */
class FuelSourceParsingTest {
    private val at = Instant.parse("2026-12-08T09:00:00Z")

    private fun List<FuelPrice>.of(type: FuelType): String? = firstOrNull { it.fuelType == type }?.pricePerLiter?.toPlainString()

    @Test fun petrolOfisiPicksDistrictRow() {
        val prices = PetrolOfisiSource(client()).parse(fixture("po_istanbul.html"), KADIKOY, at)
        assertEquals("72.60", prices.of(FuelType.GASOLINE))
        assertEquals("85.70", prices.of(FuelType.DIESEL))
        assertEquals("45.90", prices.of(FuelType.LPG))
        assertTrue(prices.all { it.kind == PriceKind.BRAND_DISTRICT && it.sourceName == "Petrol Ofisi" && it.updatedAt == at })
    }

    @Test fun petrolOfisiFallsBackToIstanbulSide() {
        val prices = PetrolOfisiSource(client()).parse(fixture("po_istanbul.html"), BESIKTAS, at)
        assertEquals("72.80", prices.of(FuelType.GASOLINE))
        assertEquals("46.50", prices.of(FuelType.LPG))
    }

    @Test fun petrolOfisiOtherProvinceGivesNothing() {
        assertTrue(PetrolOfisiSource(client()).parse(fixture("po_istanbul.html"), ANKARA_CANKAYA, at).isEmpty())
    }

    @Test fun tpDistrictAndAmbiguousDistrict() {
        val tp = TpSource(client())
        val kadikoy = tp.parse(fixture("tp_istanbul.html"), KADIKOY, at)
        assertEquals("72.47", kadikoy.of(FuelType.GASOLINE))
        assertEquals("85.54", kadikoy.of(FuelType.DIESEL))
        assertNull(kadikoy.of(FuelType.LPG)) // "-" on the page → no price, never guessed
        // ZEYTINBURNU is listed twice with different prices → the Avrupa side row is used instead.
        val z = tp.parse(fixture("tp_istanbul.html"), ZEYTINBURNU, at)
        assertEquals("72.57", z.of(FuelType.GASOLINE))
        assertEquals("85.64", z.of(FuelType.DIESEL))
    }

    @Test fun aytemizProvinceRows() {
        val a = AytemizSource(client())
        val adana = a.parse(fixture("aytemiz_benzin.html"), ADANA, at)
        assertEquals("74.48", adana.of(FuelType.GASOLINE))
        assertEquals("87.69", adana.of(FuelType.DIESEL))
        assertNull(adana.of(FuelType.LPG))
        val kadikoy = a.parse(fixture("aytemiz_benzin.html"), KADIKOY, at)
        assertEquals("72.48", kadikoy.of(FuelType.GASOLINE))
        assertEquals("85.59", kadikoy.of(FuelType.DIESEL))
        val ankara = a.parse(fixture("aytemiz_benzin.html"), ANKARA_CANKAYA, at)
        assertEquals("73.68", ankara.of(FuelType.GASOLINE))
        val unknownSide = FuelRegion("İstanbul", "ISTANBUL", 34, null, null, null)
        assertTrue(a.parse(fixture("aytemiz_benzin.html"), unknownSide, at).isEmpty())
    }

    @Test fun shellPricesForCounty() {
        val r = json.decodeFromString(ShellSource.PricesResponse.serializer(), fixture("shell_prices_034022.json"))
        val prices = ShellSource(client(), json).parse(r, "034022", at)
        assertEquals("72.50", prices.of(FuelType.GASOLINE))
        assertEquals("85.60", prices.of(FuelType.DIESEL))
        assertEquals("46.14", prices.of(FuelType.LPG))
        assertEquals(3, prices.size) // kerosene, heating oil, fuel oil ignored
        assertTrue(ShellSource(client(), json).parse(r, "999999", at).isEmpty())
    }

    @Test fun shellEffectiveDateAndProductClassification() {
        assertEquals(Instant.parse("2026-12-07T21:00:00Z"), ShellSource.parseEffectiveDate("08.12.2026"))
        assertNull(ShellSource.parseEffectiveDate("yarın"))
        assertEquals(FuelType.GASOLINE, ShellSource.classifyProduct("KURSUZ 97 V-Power"))
        assertEquals(FuelType.DIESEL, ShellSource.classifyProduct("VP DIESEL"))
        assertEquals(FuelType.LPG, ShellSource.classifyProduct("Otogaz Shell Autogas LPG"))
        assertNull(ShellSource.classifyProduct("KEROSEN Gaz Yagi"))
        assertNull(ShellSource.classifyProduct("FO6 Fuel Oil"))
    }

    @Test fun epdkPetrolPerBrandDropsStaleRows() {
        val byBrand = EpdkPetrolSource(client()).parse(fixture("epdk_petrol_342.xml"))
        assertEquals(setOf("aytemiz", "opet", "po", "shell", "tp", "totalenergies"), byBrand.keys)
        assertEquals("72.74", byBrand.getValue("opet").of(FuelType.GASOLINE))
        assertEquals("85.85", byBrand.getValue("opet").of(FuelType.DIESEL))
        assertEquals("72.57", byBrand.getValue("tp").of(FuelType.GASOLINE))
        assertEquals("72.70", byBrand.getValue("totalenergies").of(FuelType.GASOLINE))
        val p = byBrand.getValue("po").first()
        assertEquals(PriceKind.REGIONAL_AVERAGE, p.kind)
        assertEquals("EPDK", p.sourceName)
        assertEquals(Instant.parse("2026-12-06T21:00:00Z"), p.updatedAt)
    }

    @Test fun epdkLpgMapsOnlyBrandLicensees() {
        // The Ankara fixture lists no PO/Aytemiz/Shell licensee → nothing attributable to a station brand.
        assertTrue(EpdkLpgSource(client()).parse(fixture("epdk_lpg_06.xml"), at).isEmpty())
        val synthetic = "<S:Envelope><S:Body><ns2:genelSorguResponse><return>&lt;Results>&lt;Table>" +
            "&lt;Row>&lt;c1>Otogaz&lt;/c1>&lt;c2>PETROL OFİSİ ANONİM ŞİRKETİ&lt;/c2>&lt;c3>45.9&lt;/c3>&lt;/Row>" +
            "&lt;Row>&lt;c1>Dökme&lt;/c1>&lt;c2>AYTEMİZ AKARYAKIT DAĞITIM A.Ş.&lt;/c2>&lt;c3>30&lt;/c3>&lt;/Row>" +
            "&lt;/Table>&lt;/Results></return></ns2:genelSorguResponse></S:Body></S:Envelope>"
        val m = EpdkLpgSource(client()).parse(synthetic, at)
        assertEquals(setOf("po"), m.keys)
        assertEquals(BigDecimal("45.90"), m.getValue("po").single().pricePerLiter)
        assertEquals(FuelType.LPG, m.getValue("po").single().fuelType)
    }

    @Test(expected = Exception::class)
    fun epdkRejectsNonSoapBody() {
        EpdkPetrolSource(client()).parse("<html>maintenance</html>")
    }
}
