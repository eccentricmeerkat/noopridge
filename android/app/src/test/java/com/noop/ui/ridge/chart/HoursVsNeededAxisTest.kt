package com.noop.ui.ridge.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RS-7-01: Unit tests for the Hours vs Needed 100% sleep-need reference axis across ranges,
 * all-below-100%, all-above-100%, and exact 100% tick alignment.
 */
class HoursVsNeededAxisTest {

    @Test
    fun allValuesBelow100ExtendAxisPast100SoReferenceLineIsVisible() {
        val axis = exploreLineAxis(listOf(62.0, 74.0, 88.0), referenceValue = 100.0)
        assertTrue("Axis lo (${axis.lo}) should be below min value", axis.lo < 62.0)
        assertTrue("Axis hi (${axis.hi}) must extend past 100.0", axis.hi > 100.0)
        assertTrue("100.0 must be included in ticks", 100.0 in axis.ticks)
        val frac100 = axis.frac(100.0)
        assertTrue("100% fraction ($frac100) must sit inside (0, 1)", frac100 > 0f && frac100 < 1f)
    }

    @Test
    fun allValuesAbove100ExtendAxisBelow100SoReferenceLineIsVisible() {
        val axis = exploreLineAxis(listOf(105.0, 112.0, 120.0), referenceValue = 100.0)
        assertTrue("Axis lo (${axis.lo}) must extend below 100.0", axis.lo < 100.0)
        assertTrue("Axis hi (${axis.hi}) should exceed max value", axis.hi > 120.0)
        assertTrue("100.0 must be included in ticks", 100.0 in axis.ticks)
        val frac100 = axis.frac(100.0)
        assertTrue("100% fraction ($frac100) must sit inside (0, 1)", frac100 > 0f && frac100 < 1f)
    }

    @Test
    fun hundredPercentLineStaysAlignedWith100TickAcrossWeekMonthAndLongerRanges() {
        val ranges = listOf(
            List(7) { 75.0 + it * 4.0 },
            List(30) { 68.0 + (it % 10) * 4.5 },
            List(90) { 80.0 + (it % 8) * 3.0 },
        )
        for (series in ranges) {
            val axis = exploreLineAxis(series, referenceValue = 100.0)
            val tick100 = axis.ticks.first { it == 100.0 }
            val g = PlotGeometry(width = 340f, top = 6f, bottom = 144f, n = series.size, bars = false, axis = axis)
            assertEquals(g.y(tick100), g.y(100.0), 0.0f)
        }
    }

    @Test
    fun flat100PercentSeriesCentersReferenceLine() {
        val axis = exploreLineAxis(listOf(100.0, 100.0), referenceValue = 100.0)
        assertEquals(99.0, axis.lo, 1e-9)
        assertEquals(101.0, axis.hi, 1e-9)
        assertEquals(0.5f, axis.frac(100.0), 1e-6f)
    }
}
