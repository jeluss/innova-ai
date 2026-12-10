package com.innova.drive.data.toll

import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollRouteItem.Crossing
import com.innova.drive.core.model.TollRouteItem.Motorway
import com.innova.drive.data.toll.TollTestSupport.table
import com.innova.drive.data.toll.TollTestSupport.tl
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TollCalculatorTest {

    private fun estimate(vararg items: TollRouteItem, at: LocalTime? = null) = TollCalculator.estimate(items.toList(), { item ->
        when (item) {
            is Crossing -> table.crossing(item.crossingId)
            is Motorway -> table.motorway(item.motorwayId)?.fare(item.entry, item.exit)
        }
    }, at)

    private val osmangazi = Crossing("osmangazi")
    private val gebzeToBursa = Motorway("gebze-bursa", "Osmangazi Köprüsü (İzmir Yönü)", "Bursa Kuzey")
    private val bursaToGebze = Motorway("gebze-bursa", "Bursa Kuzey", "Osmangazi Köprüsü (İstanbul Yönü)")

    @Test fun osmangaziPlusMotorwayTowardsIzmir() {
        val e = estimate(osmangazi, gebzeToBursa)
        assertEquals(tl("1540.00"), e.totalTry) // 1.170 bridge gate + 370 at the Bursa Kuzey exit
        assertEquals(2, e.lines.size)
        assertFalse(e.lines.any { it.addedForRoute })
        assertEquals(LocalDate.of(2026, 7, 1), e.tariffDate)
    }

    @Test fun bridgeRequiredByTheFareIsAddedWhenNotListed() {
        val e = estimate(gebzeToBursa)
        assertEquals(tl("1540.00"), e.totalTry)
        assertEquals(listOf("osmangazi", "mw:gebze-bursa:Osmangazi Köprüsü (İzmir Yönü)>Bursa Kuzey"), e.lines.map { it.tariff.id })
        assertTrue(e.lines.first().addedForRoute)
    }

    @Test fun bridgeIncludedInTheFareIsNotChargedTwice() {
        val e = estimate(bursaToGebze, osmangazi)
        assertEquals(tl("1540.00"), e.totalTry)
        assertEquals(1, e.lines.size)
    }

    @Test fun roundTripChargesTheBridgeOncePerDirection() {
        val e = estimate(osmangazi, gebzeToBursa, bursaToGebze, osmangazi)
        assertEquals(tl("3080.00"), e.totalTry) // (1.170 + 370) + 1.540
        assertEquals(3, e.lines.size)
    }

    @Test fun combinesMotorwaysAndBridges() {
        val e = estimate(
            Crossing("fsm"),
            osmangazi,
            gebzeToBursa,
            Motorway("bursa-izmir", "Bursa Batı", "İzmir"),
        )
        assertEquals(tl("2954.00"), e.totalTry) // 59 + 1.170 + 370 + 1.355
    }

    @Test fun canakkaleBridgeInsideTheMotorwayFare() {
        val e = estimate(Crossing("canakkale1915"), Motorway("malkara-canakkale", "Malkara G-1", "1915 Çanakkale Köprüsü G-5"))
        assertEquals(tl("1480.00"), e.totalTry)
    }

    @Test fun avrasyaUsesTheTimeBand() {
        assertEquals(tl("165.00"), estimate(Crossing("avrasya"), at = LocalTime.of(3, 0)).totalTry)
        assertEquals(tl("330.00"), estimate(Crossing("avrasya"), at = LocalTime.of(8, 0)).totalTry)
        assertEquals(tl("330.00"), estimate(Crossing("avrasya")).totalTry)
    }

    @Test fun unknownItemsAreReportedNotPriced() {
        val missing = Motorway("anadolu", "Gebze Org. San. Bölgeleri", "Akıncı") // not a published pair
        val e = estimate(Crossing("fsm"), missing, Crossing("nope"))
        assertEquals(tl("59.00"), e.totalTry)
        assertEquals(listOf(missing, Crossing("nope")), e.unresolved)
    }

    @Test fun emptyRouteIsZero() {
        val e = estimate()
        assertEquals(tl("0.00"), e.totalTry)
        assertTrue(e.lines.isEmpty())
        assertEquals(null, e.tariffDate)
    }
}
