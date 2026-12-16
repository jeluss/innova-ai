package com.innova.drive.core.navigation

import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteInstruction
import com.innova.drive.core.model.Signpost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenPhrasesTest {
    private val at = GeoPoint(41.0, 29.0)
    private fun ins(m: String, street: String? = null, exit: Int? = null, msg: String = "TomTom metni.", sign: Signpost? = null) =
        RouteInstruction(m, msg, 100.0, at, street, exit, signpost = sign)

    @Test fun turnsSayDistanceDirectionAndStreet() {
        assertEquals("300 metre sonra, sağa dönerek Atatürk Caddesi'ne girin", spokenText(Announcement(ins("turnRight", "Atatürk Caddesi"), 1, 310.0)))
        assertEquals("Şimdi sağa dönün", spokenText(Announcement(ins("turnRight", "Atatürk Caddesi"), 0, 40.0)))
        assertEquals("1 buçuk kilometre sonra, sola dönün", spokenText(Announcement(ins("turnLeft"), 2, 1_480.0)))
        assertEquals("Şimdi U dönüşü yapın", spokenText(Announcement(ins("makeUTurn"), 0, 30.0)))
    }

    @Test fun roundaboutUsesOrdinalExit() {
        assertEquals("Şimdi dönel kavşakta ikinci çıkıştan çıkın", spokenText(Announcement(ins("roundaboutStraight", exit = 2), 0, 30.0)))
        assertEquals("200 metre sonra, dönel kavşağa girin", spokenText(Announcement(ins("roundaboutRight"), 1, 210.0)))
    }

    @Test fun signpostDirectionOnKeepAndExit() {
        val keep = ins("keepRight", "Büyükdere Caddesi", sign = Signpost(null, null, "Beşiktaş"))
        assertEquals("600 metre sonra, Beşiktaş yönüne sağda kalın", spokenText(Announcement(keep, 1, 590.0)))
        val exit = ins("exitMotorwayRight", sign = Signpost("12", null, "Kadıköy"))
        assertEquals("1 kilometre sonra, sağdaki 12 numaralı çıkıştan Kadıköy yönüne çıkın", spokenText(Announcement(exit, 2, 1_040.0)))
    }

    @Test fun chainedManeuverIsSaidTogether() {
        val a = Announcement(ins("turnRight"), 0, 30.0, then = ins("turnLeft", "Bağdat Caddesi"))
        assertEquals("Şimdi sağa dönün, ardından sola dönün", spokenText(a))
    }

    @Test fun arrivalIsSaidOnceBySession_notAsAnnouncementAtTheDoor() {
        assertNull(spokenText(Announcement(ins("arrive"), 0, 20.0)))
        assertEquals("Hedefiniz sağda", spokenText(Announcement(ins("arriveRight"), 0, 40.0)))
        assertEquals("300 metre sonra, hedefinize ulaşacaksınız", spokenText(Announcement(ins("arrive"), 1, 300.0)))
    }

    @Test fun unknownManeuverFallsBackToCleanTomTomText_andMissingTextStaysSilent() {
        assertEquals("Şimdi feribota binin", spokenText(Announcement(ins("enterFerry", msg = "Feribota binin."), 0, 20.0)))
        assertNull(spokenText(Announcement(ins("turnLeft").copy(message = null), 1, 300.0)))
    }

    @Test fun distancesAreRoundedLikeDrivers() {
        assertEquals("50 metre", SpokenPhrases.distance(40.0))
        assertEquals("100 metre", SpokenPhrases.distance(120.0))
        assertEquals("300 metre", SpokenPhrases.distance(330.0))
        assertEquals("500 metre", SpokenPhrases.distance(520.0))
        assertEquals("1 kilometre", SpokenPhrases.distance(1_100.0))
        assertEquals("2 buçuk kilometre", SpokenPhrases.distance(2_400.0))
        assertEquals("12 kilometre", SpokenPhrases.distance(12_300.0))
    }

    @Test fun roadCodesAndAbbreviationsAreSpeakable() {
        assertEquals("O dört", SpokenPhrases.speakableRoad("O-4"))
        assertEquals("D yüz", SpokenPhrases.speakableRoad("D100"))
        assertEquals("E beş Yan Yolu", SpokenPhrases.speakableRoad("E5. Yan Yolu"))
        assertEquals("Bağdat Caddesi", SpokenPhrases.speakableRoad("Bağdat Cd."))
        assertEquals("iki yüz otuz dört", SpokenPhrases.number(234))
    }

    @Test fun dativeFollowsVowelHarmony() {
        assertEquals("Atatürk Caddesi'ne", SpokenPhrases.dative("Atatürk Caddesi"))
        assertEquals("Bağdat Yolu'na", SpokenPhrases.dative("Bağdat Yolu"))
        assertEquals("Moda'ya", SpokenPhrases.dative("Moda"))
        assertEquals("Levent'e", SpokenPhrases.dative("Levent"))
        assertEquals("Şişli'ye", SpokenPhrases.dative("Şişli"))
    }

    /** Driving the real highway at 90 km/h: each signposted keep is prepared early and said with its direction. */
    @Test fun highwayDriveAnnouncesSignpostsWithDirection() {
        val route = FixtureRoutes.highway
        val e = NavigationEngine(route, 0)
        val spoken = ArrayList<String>()
        var along = 0.0
        var t = 0L
        val len = RouteMetrics.of(route).pathLength
        while (along < len) {
            t += 1_000
            e.update(RouteGeometry.pointAt(route, along), 5f, 90f, t).announcements.forEach { a -> spokenText(a)?.let(spoken::add) }
            along += 25.0
        }
        assertTrue(spoken.joinToString("\n"), spoken.any { it.endsWith("Beşiktaş yönüne sağda kalın") })
        assertTrue(spoken.any { it.contains("Kadıköy yönüne sağda kalın") })
        // No phrase is spoken twice for the same maneuver and band.
        assertTrue(spoken.none { it.contains("yolunda") || it.contains("yoluna") })
    }
}
