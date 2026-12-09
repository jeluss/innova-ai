package com.innova.drive.data.speedlimit

import com.innova.drive.core.model.SpeedLimitKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MaxSpeedParserTest {
    @Test fun numericFormats() {
        assertEquals(50, MaxSpeedParser.parseNumericKmh("50"))
        assertEquals(90, MaxSpeedParser.parseNumericKmh(" 90 km/h"))
        assertEquals(70, MaxSpeedParser.parseNumericKmh("70kmh"))
        assertEquals(48, MaxSpeedParser.parseNumericKmh("30 mph"))
        listOf("none", "signals", "walk", "variable", "50;70", "TR:urban", "", "0", "999", "50 knots").forEach {
            assertNull(it, MaxSpeedParser.parseNumericKmh(it))
        }
    }

    @Test fun turkishZoneCodesUseKtyArticle100CarLimits() {
        assertEquals(mapOf("TR:urban" to 50, "TR:rural" to 90, "TR:trunk" to 110, "TR:motorway" to 120), MaxSpeedParser.TR_LEGAL_DEFAULTS_KMH)
        val urban = MaxSpeedParser.resolve(mapOf("highway" to "residential", "maxspeed" to "TR:urban"), TravelDirection.UNKNOWN)!!
        assertEquals(50, urban.kmh)
        assertEquals(SpeedLimitKind.LEGAL_DEFAULT, urban.kind)
        val typeOnly = MaxSpeedParser.resolve(mapOf("highway" to "primary", "maxspeed:type" to "TR:rural"), TravelDirection.FORWARD)!!
        assertEquals(90, typeOnly.kmh)
        assertEquals(SpeedLimitKind.LEGAL_DEFAULT, typeOnly.kind)
        assertEquals("TR:rural", typeOnly.rawValue)
    }

    @Test fun numericValueWithZoneIsLabelledDefaultOnlyWhenEqual() {
        val same = MaxSpeedParser.resolve(mapOf("maxspeed" to "50", "source:maxspeed" to "TR:urban"), TravelDirection.UNKNOWN)!!
        assertEquals(SpeedLimitKind.OSM_TAGGED_LEGAL_DEFAULT, same.kind)
        val signed = MaxSpeedParser.resolve(mapOf("maxspeed" to "30", "source:maxspeed" to "TR:urban"), TravelDirection.UNKNOWN)!!
        assertEquals(SpeedLimitKind.OSM_TAGGED, signed.kind)
        assertEquals(30, signed.kmh)
        val plain = MaxSpeedParser.resolve(mapOf("maxspeed" to "82"), TravelDirection.UNKNOWN)!!
        assertEquals(SpeedLimitKind.OSM_TAGGED, plain.kind)
    }

    @Test fun noTagsMeansNoLimitNeverHighwayClassGuess() {
        assertNull(MaxSpeedParser.resolve(mapOf("highway" to "motorway"), TravelDirection.FORWARD))
        assertNull(MaxSpeedParser.resolve(mapOf("highway" to "primary", "source:maxspeed" to "sign"), TravelDirection.FORWARD))
        assertNull(MaxSpeedParser.resolve(mapOf("maxspeed" to "none"), TravelDirection.FORWARD))
    }

    @Test fun directionalTags() {
        val tags = mapOf("maxspeed:forward" to "70", "maxspeed:backward" to "50", "maxspeed:conditional" to "30 @ (Mo-Fr 07:00-09:00)")
        assertEquals(70, MaxSpeedParser.resolve(tags, TravelDirection.FORWARD)!!.kmh)
        assertEquals(50, MaxSpeedParser.resolve(tags, TravelDirection.BACKWARD)!!.kmh)
        assertNull(MaxSpeedParser.resolve(tags, TravelDirection.UNKNOWN)) // differ and direction unknown
        assertEquals("30 @ (Mo-Fr 07:00-09:00)", MaxSpeedParser.resolve(tags, TravelDirection.FORWARD)!!.conditional)
        val agree = mapOf("maxspeed" to "50", "maxspeed:forward" to "50")
        assertEquals(50, MaxSpeedParser.resolve(agree, TravelDirection.UNKNOWN)!!.kmh)
    }
}
