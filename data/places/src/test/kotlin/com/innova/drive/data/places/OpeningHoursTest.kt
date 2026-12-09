package com.innova.drive.data.places

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpeningHoursTest {
    // 2026-12-07 is a Monday.
    private fun mon(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 7, h, m)
    private fun sat(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 12, h, m)
    private fun sun(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 13, h, m)

    @Test fun alwaysOpen() {
        assertEquals(true, OpeningHours.isOpenAt("24/7", mon(3)))
    }

    @Test fun simpleEveryDay() {
        assertEquals(true, OpeningHours.isOpenAt("Mo-Su 08:00-22:00", mon(8)))
        assertEquals(false, OpeningHours.isOpenAt("Mo-Su 08:00-22:00", mon(22)))
        assertEquals(false, OpeningHours.isOpenAt("Mo-Su 08:00-22:00", mon(7, 59)))
    }

    @Test fun timeOnlyAppliesToAllDays() {
        assertEquals(true, OpeningHours.isOpenAt("09:00-18:00", sun(10)))
    }

    @Test fun weekdaysAndSaturdayAndSundayOff() {
        val oh = "Mo-Fr 08:30-19:00; Sa 09:00-14:00; Su off"
        assertEquals(true, OpeningHours.isOpenAt(oh, mon(12)))
        assertEquals(true, OpeningHours.isOpenAt(oh, sat(13, 59)))
        assertEquals(false, OpeningHours.isOpenAt(oh, sat(14)))
        assertEquals(false, OpeningHours.isOpenAt(oh, sun(12)))
    }

    @Test fun laterRuleOverrides() {
        val oh = "Mo-Su 08:00-22:00; Su 10:00-16:00"
        assertEquals(false, OpeningHours.isOpenAt(oh, sun(9)))
        assertEquals(true, OpeningHours.isOpenAt(oh, sun(15)))
    }

    @Test fun splitSpansAndSpacesAfterComma() {
        val oh = "Mo-Fr 08:00-12:00, 13:00-17:00"
        assertEquals(false, OpeningHours.isOpenAt(oh, mon(12, 30)))
        assertEquals(true, OpeningHours.isOpenAt(oh, mon(13)))
    }

    @Test fun pastMidnightSpansSpillToNextDay() {
        val oh = "Fr-Sa 18:00-02:00"
        assertEquals(true, OpeningHours.isOpenAt(oh, sat(1, 30))) // Friday's span
        assertEquals(true, OpeningHours.isOpenAt(oh, sun(1, 30))) // Saturday's span
        assertEquals(false, OpeningHours.isOpenAt(oh, mon(1, 30)))
    }

    @Test fun wrappingDayRangeAndList() {
        assertEquals(true, OpeningHours.isOpenAt("Sa-Mo 10:00-12:00", mon(11)))
        assertEquals(true, OpeningHours.isOpenAt("Mo,We 10:00-12:00", mon(11)))
        assertEquals(false, OpeningHours.isOpenAt("Tu,We 10:00-12:00", mon(11)))
    }

    @Test fun midnightToMidnight() {
        assertEquals(true, OpeningHours.isOpenAt("Mo-Su 00:00-24:00", mon(23, 59)))
    }

    @Test fun unsupportedFormsAreUnknown() {
        listOf(
            null, "", "Mo-Fr 08:00-18:00; PH off", "sunrise-sunset", "Jan-Mar Mo-Fr 08:00-18:00",
            "Mo-Fr 08:00-18:00 \"by appointment\"", "Mo-Fr", "off", "Mo-Fr 8-18", "Mo[1] 10:00-12:00",
            "Mo-Fr 08:00-18:00 || Sa 10:00-12:00", "Mo-Fr 08:00+", "Mo-Fr 25:00-26:00", "yes",
        ).forEach { assertNull("should be unknown: $it", OpeningHours.isOpenAt(it, mon(10))) }
    }
}
