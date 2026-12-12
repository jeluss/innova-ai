package com.innova.drive.car

import com.innova.drive.car.surface.AreaPx
import com.innova.drive.car.surface.SurfaceDensity
import com.innova.drive.car.surface.SurfaceGeometry
import com.innova.drive.car.surface.SurfaceLayoutPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Density and inset rules with CN7-like numbers: 800×480 px surface, AA "Menü" action strip band 76 px on top,
 * Coolwalk dock 70–90 px at the bottom, host dpi 240 / 213 / 160. Not measured on the car — the real values will
 * come from the diagnostics prefs.
 */
class SurfaceGeometryTest {

    private val band = 76

    private fun stable(dock: Int) = AreaPx(0, band, 800, 480 - dock)

    private fun dp(px: Int, dpi: Int) = px * 160f / dpi

    private fun chosen(hostDpi: Int, dock: Int, reserve: Boolean): Pair<Int, SurfaceLayoutPx> {
        val layout = SurfaceGeometry.layout(800, 480, stable(dock), stable(dock), reserveTopEnd = reserve)
        return SurfaceDensity.choose(hostDpi, layout.content.width, layout.content.height) to layout
    }

    @Test
    fun floorIsTwoThirdsOfHostButAtLeast120AndNeverAboveHost() {
        assertEquals(160, SurfaceDensity.floorDpi(240))
        assertEquals(142, SurfaceDensity.floorDpi(213))
        assertEquals(120, SurfaceDensity.floorDpi(160))
        assertEquals(100, SurfaceDensity.floorDpi(100)) // a host below 120 is never enlarged
        assertEquals(120, SurfaceDensity.floorDpi(0)) // unknown host dpi → treated as 160
    }

    @Test
    fun cn7WithoutReserveDock90() {
        // Usable 800×314 px. Today (host dpi as-is at 240): 533×209 dp.
        assertEquals(209f, dp(314, 240), 0.5f)
        val (d240, l) = chosen(240, 90, reserve = false)
        assertEquals(AreaPx(0, 76, 800, 390), l.content)
        assertEquals(160, d240) // floor: 800×314 dp
        assertEquals(142, chosen(213, 90, false).first) // floor: 901×354 dp
        assertEquals(354f, dp(314, 142), 0.5f)
        assertEquals(125, chosen(160, 90, false).first) // 400 dp target reached: 1024×402 dp
        assertEquals(402f, dp(314, 125), 0.5f)
    }

    @Test
    fun cn7WithoutReserveDock70() {
        // Usable 800×334 px.
        assertEquals(160, chosen(240, 70, false).first) // 800×334 dp
        assertEquals(142, chosen(213, 70, false).first) // 901×376 dp
        assertEquals(133, chosen(160, 70, false).first) // 962×402 dp
    }

    @Test
    fun cn7WithTopEndReserveDock90() {
        val (d240, l) = chosen(240, 90, reserve = true)
        assertEquals(AreaPx(0, 0, 800, 390), l.content)
        assertEquals(228, l.reservedWidth) // 3 × band, < half the width
        assertEquals(76, l.reservedHeight)
        assertEquals(160, d240) // 800×390 dp
        assertEquals(156, chosen(213, 90, true).first) // 820×400 dp
        assertEquals(156, chosen(160, 90, true).first) // 820×400 dp
    }

    @Test
    fun cn7WithTopEndReserveDock70() {
        assertEquals(164, chosen(240, 70, true).first) // 780×400 dp
        assertEquals(164, chosen(213, 70, true).first)
        assertEquals(160, chosen(160, 70, true).first) // never above the host: 800×410 dp
    }

    @Test
    fun largeSurfacesKeepTheHostDensity() {
        assertEquals(240, SurfaceDensity.choose(240, 1280, 720))
        assertEquals(160, SurfaceDensity.choose(160, 1920, 720))
        // Narrow width limits too: 640 dp wide wanted (600 px → 150 dpi), above the 120 floor of a 160 dpi host.
        assertEquals(150, SurfaceDensity.choose(160, 600, 800))
        // ...but a 240 dpi host is not shrunk below its 160 floor.
        assertEquals(160, SurfaceDensity.choose(240, 600, 800))
    }

    @Test
    fun unknownAreaKeepsHostDensity() {
        assertEquals(240, SurfaceDensity.choose(240, 0, 0))
        assertEquals(160, SurfaceDensity.choose(0, 0, 0))
    }

    @Test
    fun smallChangesDoNotRecreate() {
        assertTrue(SurfaceDensity.isMeaningfulChange(0, 160))
        assertTrue(SurfaceDensity.isMeaningfulChange(192, 160))
        assertFalse(SurfaceDensity.isMeaningfulChange(160, 156))
    }

    @Test
    fun stableAreaPreferredAndUnknownFallsBack() {
        val s = AreaPx(0, 76, 800, 390)
        // Strip hidden: visible grows, layout does not move.
        assertEquals(s, SurfaceGeometry.layout(800, 480, s, AreaPx(0, 0, 800, 390), false).content)
        assertEquals(s, SurfaceGeometry.layout(800, 480, null, s, false).content)
        assertEquals(AreaPx(0, 0, 800, 480), SurfaceGeometry.layout(800, 480, null, null, false).content)
        assertEquals(AreaPx(0, 0, 800, 480), SurfaceGeometry.layout(800, 480, AreaPx(0, 0, 0, 0), null, false).content)
    }

    @Test
    fun visibleAreaPullsInThinBarsOnly() {
        val s = AreaPx(0, 0, 800, 390)
        // Host reports the action strip only in the visible area: top/right follow it.
        assertEquals(
            AreaPx(0, 76, 740, 390),
            SurfaceGeometry.layout(800, 480, s, AreaPx(0, 76, 740, 390), false).content,
        )
        // A large transient overlay (half the screen) is not followed.
        assertEquals(s, SurfaceGeometry.layout(800, 480, s, AreaPx(0, 0, 400, 390), false).content)
    }

    @Test
    fun noReclaimForThickBandsOrWithoutBand() {
        val thick = AreaPx(0, 200, 800, 480)
        val l = SurfaceGeometry.layout(800, 480, thick, null, reserveTopEnd = true)
        assertEquals(thick, l.content)
        assertEquals(0, l.reservedWidth)
        val none = SurfaceGeometry.layout(800, 480, AreaPx(0, 0, 800, 400), null, reserveTopEnd = true)
        assertEquals(0, none.reservedHeight)
    }

    @Test
    fun areaEncodingForDiagnostics() {
        assertEquals("0,76,800,390", AreaPx(0, 76, 800, 390).encode())
    }
}
