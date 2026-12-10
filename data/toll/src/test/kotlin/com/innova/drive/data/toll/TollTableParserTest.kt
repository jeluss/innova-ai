package com.innova.drive.data.toll

import com.innova.drive.core.model.TollKind
import com.innova.drive.core.model.TollOperator
import com.innova.drive.data.toll.TollTestSupport.table
import com.innova.drive.data.toll.TollTestSupport.tl
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs against the real bundled asset (built from the KGM PDFs retrieved 2026-12-10). Expected values are cells read
 * from the source documents; the KGM-operated ones were also confirmed with KGM's own fare form
 * (vatandas.kgm.gov.tr/Toll, see docs/API_RESEARCH.md §13).
 */
class TollTableParserTest {

    private fun price(motorway: String, entry: String, exit: String) =
        requireNotNull(table.motorway(motorway)?.fare(entry, exit)) { "$motorway: $entry → $exit missing" }

    @Test fun crossingsHaveOfficialClass1Prices() {
        val c = table.crossings.associateBy { it.id }
        assertEquals(listOf("15temmuz", "fsm", "osmangazi", "yss", "canakkale1915", "avrasya"), table.crossings.map { it.id })
        assertEquals(tl("59.00"), c.getValue("15temmuz").class1PriceTry)
        assertEquals(tl("59.00"), c.getValue("fsm").class1PriceTry)
        assertEquals(tl("1170.00"), c.getValue("osmangazi").class1PriceTry)
        assertEquals(tl("110.00"), c.getValue("yss").class1PriceTry)
        assertEquals(tl("1170.00"), c.getValue("canakkale1915").class1PriceTry)
        assertEquals(LocalDate.of(2026, 1, 1), c.getValue("fsm").effectiveDate)
        assertEquals(LocalDate.of(2026, 7, 1), c.getValue("osmangazi").effectiveDate)
        assertEquals(TollOperator.KGM, c.getValue("fsm").operator)
        assertEquals(TollOperator.BOT, c.getValue("osmangazi").operator)
        assertTrue(c.getValue("osmangazi").sourceUrl.startsWith("https://www.kgm.gov.tr/SiteCollectionDocuments/"))
    }

    @Test fun avrasyaHasDayAndNightBandsAndNoInventedDate() {
        val a = table.crossing("avrasya")!!
        assertEquals(TollKind.TUNNEL, a.kind)
        assertNull(a.effectiveDate)
        assertEquals(tl("330.00"), a.priceAt(LocalTime.of(14, 0)))
        assertEquals(tl("165.00"), a.priceAt(LocalTime.of(2, 30)))
        assertEquals(tl("330.00"), a.priceAt(null))
    }

    @Test fun allSeventeenMotorwaysWithEffectiveDates() {
        assertEquals(17, table.motorways.size)
        val kgm = table.motorways.filter { it.info.operator == TollOperator.KGM }.map { it.info.id }.toSet()
        assertEquals(
            setOf("anadolu", "izmir-cesme", "izmir-aydin", "cukurova-adana-gaziantep", "cukurova-gaziantep-sanliurfa",
                "cukurova-nigde-adana", "avrupa"),
            kgm,
        )
        table.motorways.forEach { m ->
            assertTrue(m.info.id, m.info.effectiveDate.year == 2026)
            assertTrue(m.info.id, m.fareCount > 0)
        }
        assertEquals(LocalDate.of(2026, 10, 19), table.motorway("cesmeli-kizkalesi")!!.info.effectiveDate)
        assertEquals(37, table.motorway("anadolu")!!.info.stations.size)
    }

    @Test fun kgmFaresMatchKgmFareForm() {
        // Each pair below was queried on vatandas.kgm.gov.tr/Toll on 2026-12-10 (class 1).
        assertEquals(tl("53.00"), price("izmir-cesme", "Urla", "Çeşme").class1PriceTry)
        assertEquals(tl("242.00"), price("anadolu", "Abant", "Doğu Hereke").class1PriceTry)
        assertEquals(tl("338.00"), price("anadolu", "Anadolu (Çamlıca)", "Akıncı").class1PriceTry)
        assertEquals(tl("40.00"), price("anadolu", "Samandıra", "Anadolu (Çamlıca)").class1PriceTry)
        assertEquals(tl("168.00"), price("avrupa", "Edirne", "Çatalca").class1PriceTry)
        assertEquals(tl("45.00"), price("cukurova-nigde-adana", "Çamtepe", "Pozantı (Güney)").class1PriceTry)
        assertEquals(tl("184.00"), price("cukurova-nigde-adana", "Niğde Güney", "Mersin Alın").class1PriceTry)
        assertEquals(tl("45.00"), price("cukurova-adana-gaziantep", "Osmaniye Org.San.", "Osmaniye").class1PriceTry)
    }

    @Test fun kgmTablesAreSymmetricAndBotMatricesDirectional() {
        assertEquals(price("avrupa", "Mahmutbey", "Edirne").class1PriceTry, price("avrupa", "Edirne", "Mahmutbey").class1PriceTry)
        // Kuzey Marmara (Kınalı–Odayeri) prints different prices per direction.
        assertEquals(tl("65.00"), price("kmo-avrupa", "Kınalı (G11)", "Silivri (G12)").class1PriceTry)
        assertEquals(tl("105.00"), price("kmo-avrupa", "Silivri (G12)", "Kınalı (G11)").class1PriceTry)
        assertEquals(tl("925.00"), price("ankara-nigde", "Ankara Alın", "Niğde Alın").class1PriceTry)
        assertEquals(tl("1355.00"), price("bursa-izmir", "Bursa Batı", "İzmir").class1PriceTry)
        assertEquals(tl("590.00"), price("aydin-denizli", "Aydın Alın", "Kocabaş").class1PriceTry)
        assertEquals(tl("240.00"), price("menemen-candarli", "Menemen", "Çandarlı").class1PriceTry)
        assertEquals(tl("220.00"), price("cesmeli-kizkalesi", "Çeşmeli", "Kızkalesi").class1PriceTry)
    }

    @Test fun bridgeRulesFollowTheDocumentNotes() {
        val toBursa = price("gebze-bursa", "Osmangazi Köprüsü (İzmir Yönü)", "Bursa Kuzey")
        assertEquals(tl("370.00"), toBursa.class1PriceTry)
        assertEquals(setOf("osmangazi"), toBursa.separateCrossingIds)
        val toIstanbul = price("gebze-bursa", "Bursa Kuzey", "Osmangazi Köprüsü (İstanbul Yönü)")
        assertEquals(tl("1540.00"), toIstanbul.class1PriceTry)
        assertEquals(setOf("osmangazi"), toIstanbul.includedCrossingIds)
        assertTrue(price("gebze-bursa", "Altınova", "Kılıç").let { it.includedCrossingIds.isEmpty() && it.separateCrossingIds.isEmpty() })

        val canakkale = price("malkara-canakkale", "Malkara G-1", "1915 Çanakkale Köprüsü G-5")
        assertEquals(tl("1480.00"), canakkale.class1PriceTry)
        assertEquals(setOf("canakkale1915"), canakkale.includedCrossingIds)
        assertTrue(price("malkara-canakkale", "Malkara G-1", "Kavakköy G-2").includedCrossingIds.isEmpty())

        assertEquals(setOf("yss"), price("yss-kuzey-cevre", "Fenertepe", "Kurnaköy").includedCrossingIds)
        assertTrue(price("yss-kuzey-cevre", "Odayeri", "Uskumruköy").includedCrossingIds.isEmpty())
    }

    @Test fun noUTurnCellsAndNoNegativePrices() {
        table.motorways.forEach { m ->
            m.entries.forEach { e ->
                m.exits(e).forEach { f ->
                    assertFalse("${m.info.id}: $e", f.entry == f.exit)
                    assertTrue(f.class1PriceTry.signum() >= 0)
                    assertEquals(TollKind.MOTORWAY, f.kind)
                }
            }
        }
        // Entry-only stations of the Anadolu Otoyolu have fares only towards İstanbul.
        val gosb = table.motorway("anadolu")!!.exits("Gebze Org. San. Bölgeleri").map { it.exit }
        assertTrue(gosb.contains("Anadolu (Çamlıca)"))
        assertFalse(gosb.contains("Akıncı"))
    }

    @Test fun rejectsUnknownSchema() {
        val bad = TollTestSupport.assetText.replaceFirst("\"schema\":1", "\"schema\":2")
        assertThrows(IllegalArgumentException::class.java) { TollTableParser.parse(bad) }
    }

    @Test fun rejectsUnknownCrossingReference() {
        val bad = TollTestSupport.assetText.replaceFirst("{\"requires\":[\"osmangazi\"]}", "{\"requires\":[\"nope\"]}")
        assertThrows(IllegalArgumentException::class.java) { TollTableParser.parse(bad) }
    }

    @Test fun rejectsTruncatedAsset() {
        val text = TollTestSupport.assetText
        assertThrows(Exception::class.java) { TollTableParser.parse(text.substring(0, text.length / 2)) }
    }
}
