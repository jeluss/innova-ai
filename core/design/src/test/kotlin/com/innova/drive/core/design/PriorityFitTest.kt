package com.innova.drive.core.design

import androidx.compose.ui.unit.dp
import com.innova.drive.core.design.components.priorityFit
import com.innova.drive.core.design.theme.CarSizes
import com.innova.drive.core.design.theme.CompactCarSizes
import com.innova.drive.core.design.theme.PhoneSizes
import com.innova.drive.core.design.theme.compactCarTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PriorityFitTest {

    @Test
    fun keepsEverythingWhenItFits() {
        assertEquals(setOf(0, 1, 2), priorityFit(listOf(50, 30, 20), listOf(0, 1, 2), maxHeight = 120, gap = 8))
    }

    @Test
    fun dropsLeastImportantFirst() {
        // 50 + 8 + 30 = 88 fits; the third line (priority 2) would need 116.
        assertEquals(setOf(0, 1), priorityFit(listOf(50, 30, 20), listOf(0, 1, 2), maxHeight = 100, gap = 8))
    }

    @Test
    fun priorityNotOrderDecides() {
        // Index 0 is the least important: it goes first even though it comes first on screen.
        assertEquals(setOf(1, 2), priorityFit(listOf(20, 50, 30), listOf(5, 0, 1), maxHeight = 90, gap = 8))
    }

    @Test
    fun strict_noLessImportantLineAfterOneThatDidNotFit() {
        // Priority 1 (40) does not fit after 50; the smaller priority 2 (10) would, but is not shown alone.
        assertEquals(setOf(0), priorityFit(listOf(50, 40, 10), listOf(0, 1, 2), maxHeight = 70, gap = 0))
    }

    @Test
    fun nothingWhenEvenTheFirstDoesNotFit() {
        assertTrue(priorityFit(listOf(50), listOf(0), maxHeight = 40, gap = 0).isEmpty())
    }

    @Test
    fun compactCarTier_keepsCarRules() {
        assertTrue(CompactCarSizes.car && CompactCarSizes.compact)
        assertEquals(56.dp, CompactCarSizes.minTouch)
        assertTrue(CompactCarSizes.launcherTile >= CompactCarSizes.minTouch)
        assertTrue(CarSizes.car && !CarSizes.compact)
        assertFalse(PhoneSizes.car)
        val t = compactCarTypography()
        // Nothing below 16 sp on the car, primary text at least 20 sp.
        listOf(t.caption, t.bodySmall, t.body, t.label, t.overline).forEach { assertTrue(it.fontSize.value >= 16f) }
        listOf(t.titleSmall, t.title, t.headline).forEach { assertTrue(it.fontSize.value >= 20f) }
    }
}
