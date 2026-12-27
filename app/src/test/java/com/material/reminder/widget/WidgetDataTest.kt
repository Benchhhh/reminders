package com.material.reminder.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure sizing policy of the widget: tier detection + per-tier row budgets. */
class WidgetDataTest {

    @Test
    fun `2x2 footprint lands on SMALL`() {
        assertEquals(WidgetTier.SMALL, WidgetData.tier(110, 110))
        assertEquals(WidgetTier.SMALL, WidgetData.tier(210, 250)) // Pixel-scale 2x2
    }

    @Test
    fun `4x2 footprint lands on WIDE`() {
        assertEquals(WidgetTier.WIDE, WidgetData.tier(350, 110))
    }

    @Test
    fun `4x4 footprint lands on BIG`() {
        assertEquals(WidgetTier.BIG, WidgetData.tier(350, 350))
        assertEquals(WidgetTier.BIG, WidgetData.tier(340, 380)) // AOSP-scale 4x4
    }

    @Test
    fun `unknown or degenerate options fall back to SMALL`() {
        assertEquals(WidgetTier.SMALL, WidgetData.tier(0, 0))
        assertEquals(WidgetTier.SMALL, WidgetData.tier(-1, 250))
        assertEquals(WidgetTier.SMALL, WidgetData.tier(96, 96)) // smaller than a 2x2
    }

    @Test
    fun `DpSize variant agrees with the dp variant`() {
        assertEquals(WidgetTier.WIDE, WidgetData.tierOf(DpSize(350.dp, 110.dp)))
        assertEquals(WidgetTier.BIG, WidgetData.tierOf(DpSize(310.dp, 310.dp)))
    }

    @Test
    fun `row budgets match the spec`() {
        assertEquals(2 to 2, WidgetData.limits(WidgetTier.SMALL, WidgetDensity.COMFORT))
        assertEquals(3 to 1, WidgetData.limits(WidgetTier.SMALL, WidgetDensity.COMPACT))
        assertEquals(4 to 2, WidgetData.limits(WidgetTier.WIDE, WidgetDensity.COMFORT))
        assertEquals(6 to 1, WidgetData.limits(WidgetTier.WIDE, WidgetDensity.COMPACT))
        assertEquals(8 to 2, WidgetData.limits(WidgetTier.BIG, WidgetDensity.COMFORT))
        assertEquals(12 to 1, WidgetData.limits(WidgetTier.BIG, WidgetDensity.COMPACT))
    }

    @Test
    fun `preview sample respects the tier budget`() {
        val big = WidgetData.previewSample(WidgetTier.BIG, WidgetDensity.COMFORT)
        assertEquals(8, big.rows.size)
        val small = WidgetData.previewSample(WidgetTier.SMALL, WidgetDensity.COMPACT)
        assertEquals(3, small.rows.size)
    }
}
