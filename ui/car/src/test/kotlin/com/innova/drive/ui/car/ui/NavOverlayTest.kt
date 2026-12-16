package com.innova.drive.ui.car.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card placement of the map-first navigation screen across head-unit sizes (pure). */
class NavOverlayTest {
    private val media = 72.dp

    private data class Canvas(val w: Dp, val h: Dp, val compact: Boolean)

    // Content areas (right of the rail) for 800×314/390/480, 1024×600, 1280×720, 1920×720, 2560×720, split and portrait.
    private val canvases = listOf(
        Canvas(728.dp, 314.dp, true), Canvas(728.dp, 390.dp, false), Canvas(704.dp, 480.dp, false), Canvas(604.dp, 480.dp, false), Canvas(928.dp, 600.dp, false),
        Canvas(1184.dp, 720.dp, false), Canvas(1824.dp, 720.dp, false), Canvas(2464.dp, 720.dp, false),
        Canvas(464.dp, 480.dp, false), Canvas(560.dp, 300.dp, true), Canvas(984.dp, 1920.dp, false), Canvas(360.dp, 640.dp, false),
    )

    @Test fun cardsNeverEnterTheHostTopEndBox() {
        val box = DpSize(228.dp, 76.dp)
        for (c in canvases) {
            val o = navOverlay(c.w, c.h, box, c.compact, media, hasMedia = true)
            val cardRight = o.margin + o.cardWidth
            val boxLeft = c.w - box.width
            val clearBeside = cardRight <= boxLeft
            val clearBelow = o.cardTop >= box.height
            assertTrue("$c card overlaps the top-end box", clearBeside || clearBelow)
            assertTrue("$c card too narrow", o.cardWidth >= MinCardWidth || !o.wide)
            assertTrue("$c card wider than the area", cardRight <= c.w)
        }
    }

    @Test fun wideLayoutsKeepMediaAndEtaOnOneBottomRowWithoutOverlap() {
        for (c in canvases) {
            val o = navOverlay(c.w, c.h, DpSize.Zero, c.compact, media, hasMedia = true)
            if (!o.wide) continue
            assertTrue("$c media card", o.hasMedia)
            if (!o.mediaAboveEta) assertTrue("$c eta + media overlap", o.margin + o.etaWidth + o.margin + o.mediaWidth + o.margin <= c.w + 0.5.dp)
            assertTrue("$c eta too narrow", o.etaWidth >= MinEtaWidth)
        }
    }

    @Test fun narrowAndPortraitStackCards() {
        val split = navOverlay(464.dp, 480.dp, DpSize.Zero, false, media, true)
        assertFalse(split.wide)
        assertEquals(464.dp - split.margin * 2, split.etaWidth)
        assertTrue(split.hasMedia)
        val portrait = navOverlay(984.dp, 1920.dp, DpSize.Zero, false, media, true)
        assertFalse(portrait.wide)
        // Too short for a media card above the ETA strip: playback stays on the wheel keys / Medya.
        assertFalse(navOverlay(560.dp, 300.dp, DpSize.Zero, true, media, true).hasMedia)
    }

    @Test fun noMediaMeansNoCornerCardAndWiderEta() {
        val o = navOverlay(1184.dp, 720.dp, DpSize.Zero, false, media, hasMedia = false)
        assertFalse(o.hasMedia)
        assertEquals(0.dp, o.mediaWidth)
    }

    @Test fun guidanceCameraAreaIsRightOfTheCardOnWideScreens() {
        val o = navOverlay(1184.dp, 720.dp, DpSize.Zero, false, media, true)
        val i = o.guidanceInsets(1184.dp, 720.dp, 200.dp, 88.dp)
        assertTrue(i.left > 0.3f && i.left < 0.45f)
        assertEquals(0f, i.right)
        assertTrue(i.bottom in 0.1f..0.2f)
        val n = navOverlay(464.dp, 480.dp, DpSize.Zero, false, media, true)
        val ni = n.guidanceInsets(464.dp, 480.dp, 140.dp, 88.dp)
        assertEquals(0f, ni.left)
        assertTrue(ni.top <= 0.4f && ni.bottom <= 0.45f)
    }
}
