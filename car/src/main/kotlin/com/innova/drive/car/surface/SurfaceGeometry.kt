package com.innova.drive.car.surface

import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Rectangle in surface pixels (plain value, so the geometry rules are testable without the host). */
internal data class AreaPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    fun clampTo(bounds: AreaPx) = AreaPx(
        left.coerceIn(bounds.left, bounds.right),
        top.coerceIn(bounds.top, bounds.bottom),
        right.coerceIn(bounds.left, bounds.right),
        bottom.coerceIn(bounds.top, bounds.bottom),
    )

    fun toRect() = Rect(left, top, right, bottom)

    /** "l,t,r,b" — the format of the diagnostics prefs ([SurfaceMetricsStore]). */
    fun encode(): String = "$left,$top,$right,$bottom"

    companion object {
        fun of(rect: Rect?): AreaPx? = rect?.let { AreaPx(it.left, it.top, it.right, it.bottom) }
    }
}

/**
 * Where the car UI lays out on the surface.
 *
 * @property content area the car UI fills (insets = surface − content).
 * @property reservedWidth / [reservedHeight] box at the top-end corner of [content] covered by AA's action strip
 *   ("Menü"); 0×0 when [content] already excludes it.
 */
internal data class SurfaceLayoutPx(val content: AreaPx, val reservedWidth: Int = 0, val reservedHeight: Int = 0)

/**
 * Inset rules for the NavigationTemplate surface.
 *
 * What the host reports (SurfaceCallback docs): the *visible* area is what is unoccluded right now (it grows when AA
 * auto-hides the action strip); the *stable* area treats such dynamic chrome "as if always present". Both are single
 * rectangles, so the top-right action strip pill turns into a full-width top band in the stable area — on the CN7
 * (Coolwalk, 800×480) that band is the strip of empty space under "Menü" seen in the photos, ~15 % of the height.
 *
 * Chosen rules:
 * 1. Base = stable area (layout must not jump when the strip auto-hides); visible area only while stable is unknown.
 * 2. If the visible area is *smaller* than the stable area on an edge (host chrome the stable area does not account
 *    for), that edge follows the visible area — but only for thin bars (≤ [MAX_EDGE_SHRINK] of the dimension); a large
 *    transient overlay (alert card) is left to cover the content as the host intends instead of re-laying out.
 * 3. Only when the content says it keeps a top-end box free ([CarSurfaceContent.handlesTopEndReserved]): a thin top
 *    band (≤ [MAX_TOP_BAND] of the height) is given back to the content, and the top-end box (band height × up to
 *    [RESERVE_WIDTH_PER_HEIGHT] × band height, at most half the width) is reported as reserved for the action strip.
 *    Coolwalk has no top status bar (clock and signal sit in the bottom dock), so the band only holds the strip.
 */
internal object SurfaceGeometry {
    const val MAX_EDGE_SHRINK = 0.25f
    const val MAX_TOP_BAND = 0.25f

    /** The "☰ Menü" pill measured ≈ 2.3 × its band height on the CN7 photos; 3 leaves margin for larger fonts. */
    const val RESERVE_WIDTH_PER_HEIGHT = 3

    fun layout(width: Int, height: Int, stable: AreaPx?, visible: AreaPx?, reserveTopEnd: Boolean): SurfaceLayoutPx {
        if (width <= 0 || height <= 0) return SurfaceLayoutPx(AreaPx(0, 0, 0, 0))
        val full = AreaPx(0, 0, width, height)
        val s = stable?.clampTo(full)?.takeUnless { it.isEmpty }
        val v = visible?.clampTo(full)?.takeUnless { it.isEmpty }
        val content = when {
            s != null && v != null -> tighten(s, v, width, height)
            else -> s ?: v ?: full
        }
        val band = content.top
        if (!reserveTopEnd || band <= 0 || band > height * MAX_TOP_BAND) return SurfaceLayoutPx(content)
        val reservedWidth = min(content.width / 2, band * RESERVE_WIDTH_PER_HEIGHT)
        return SurfaceLayoutPx(content.copy(top = 0), reservedWidth, band)
    }

    /** Stable area, pulled in on edges where the visible area is smaller by a thin bar. */
    private fun tighten(s: AreaPx, v: AreaPx, width: Int, height: Int): AreaPx {
        val maxX = (width * MAX_EDGE_SHRINK).toInt()
        val maxY = (height * MAX_EDGE_SHRINK).toInt()
        val left = if (v.left > s.left && v.left - s.left <= maxX) v.left else s.left
        val top = if (v.top > s.top && v.top - s.top <= maxY) v.top else s.top
        val right = if (v.right < s.right && s.right - v.right <= maxX) v.right else s.right
        val bottom = if (v.bottom < s.bottom && s.bottom - v.bottom <= maxY) v.bottom else s.bottom
        val tightened = AreaPx(left, top, right, bottom)
        return if (tightened.isEmpty) s else tightened
    }
}

/**
 * Density of the virtual display. `SurfaceContainer.dpi` is the scale AA uses for its own UI; on the CN7 (8",
 * 800×480) it left our UI only ~530×200 dp next to AA's dock and action strip, while `:ui:car` is designed for
 * ≥ 640×360 dp. We therefore pick:
 *
 * `dpi = clamp(min(hostDpi, usableH·160/400, usableW·160/640), floorDpi, hostDpi)`
 *
 * - Never larger than the host's own scale (we only ever shrink).
 * - Readability floor `floorDpi = max(120, ⌈hostDpi · 2/3⌉)` (capped at hostDpi):
 *   - 120 dpi (0.75 × mdpi) absolute: 56 dp touch targets stay ≥ 42 px, 16 sp body text ≥ 12 px;
 *   - 2/3 of the host scale: our text and targets are never drawn smaller than 2/3 of what AA itself uses on that
 *     screen. For the CN7's likely 240 dpi this is 160 dpi, exactly the mdpi baseline `:ui:car` was designed at for
 *     800×480 — so the readability floor and the design intent coincide.
 */
internal object SurfaceDensity {
    const val REFERENCE_DPI = 160
    const val TARGET_HEIGHT_DP = 400
    const val TARGET_WIDTH_DP = 640
    const val MIN_DPI = 120
    private const val MIN_HOST_FRACTION = 2.0 / 3.0

    /** Re-create the display only for a real change; tiny differences are not worth losing the UI state. */
    const val MIN_CHANGE_DPI = 8

    fun floorDpi(hostDpi: Int): Int {
        val host = hostOrDefault(hostDpi)
        return min(host, max(MIN_DPI, ceil(host * MIN_HOST_FRACTION - 1e-9).toInt()))
    }

    fun choose(hostDpi: Int, usableWidthPx: Int, usableHeightPx: Int): Int {
        val host = hostOrDefault(hostDpi)
        if (usableWidthPx <= 0 || usableHeightPx <= 0) return host
        val fitHeight = usableHeightPx * REFERENCE_DPI / TARGET_HEIGHT_DP
        val fitWidth = usableWidthPx * REFERENCE_DPI / TARGET_WIDTH_DP
        return minOf(host, fitHeight, fitWidth).coerceIn(floorDpi(host), host)
    }

    fun isMeaningfulChange(currentDpi: Int, targetDpi: Int): Boolean =
        currentDpi <= 0 || abs(targetDpi - currentDpi) >= MIN_CHANGE_DPI

    fun hostOrDefault(hostDpi: Int): Int = if (hostDpi > 0) hostDpi else REFERENCE_DPI

    /** px → dp at [dpi]. */
    fun toDp(px: Int, dpi: Int): Float = px * REFERENCE_DPI.toFloat() / hostOrDefault(dpi)
}
