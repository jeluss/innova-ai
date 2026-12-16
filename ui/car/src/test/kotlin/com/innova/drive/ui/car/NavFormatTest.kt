package com.innova.drive.ui.car

import com.innova.drive.ui.car.ui.navDistanceParts
import com.innova.drive.ui.car.ui.navRemainingMinutes
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** Guidance readouts: Turkish decimal comma, no "1000 m", minutes that agree with the clocks on screen. */
class NavFormatTest {
    @Test fun distances() {
        assertEquals("0" to false, navDistanceParts(-3.0))
        assertEquals("40" to false, navDistanceParts(44.0))
        assertEquals("290" to false, navDistanceParts(294.0))
        assertEquals("850" to false, navDistanceParts(861.0))
        assertEquals("1,0" to true, navDistanceParts(990.0))
        assertEquals("12,4" to true, navDistanceParts(12_430.0))
        assertEquals("99,9" to true, navDistanceParts(99_900.0))
        assertEquals("125" to true, navDistanceParts(125_400.0))
    }

    @Test fun remainingMinutesMatchTheClocks() {
        val z = ZoneId.of("Europe/Istanbul")
        fun t(s: String) = Instant.parse("2026-01-20T$s")
        // 14:14:50 → 14:26:10: the clocks read 14:14 and 14:26 → 12 dk.
        assertEquals(12, navRemainingMinutes(t("11:26:10Z"), t("11:14:50Z"), z))
        // 14:14:10 → 14:25:30: 14:14 and 14:25 → 11 dk.
        assertEquals(11, navRemainingMinutes(t("11:25:30Z"), t("11:14:10Z"), z))
        // Same minute, still driving: 1 dk; arrived: 0.
        assertEquals(1, navRemainingMinutes(t("11:14:40Z"), t("11:14:10Z"), z))
        assertEquals(0, navRemainingMinutes(t("11:14:10Z"), t("11:14:10Z"), z))
        assertEquals(65, navRemainingMinutes(t("12:19:00Z"), t("11:14:00Z"), z))
    }
}
