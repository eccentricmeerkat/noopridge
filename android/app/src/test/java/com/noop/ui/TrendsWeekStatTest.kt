package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendsWeekStatTest {

    @Test
    fun comparesTheLastSevenDaysWithTheSevenBefore() {
        val s = weekStat(List(7) { 50.0 } + List(6) { 40.0 } + 33.0)
        assertEquals(33.0, s.today!!, 0.0)
        assertEquals(39.0, s.week!!, 0.0)
        assertEquals(50.0, s.last!!, 0.0)
        assertEquals(-22, s.percent)
    }

    @Test
    fun missingDaysAreLeftOutAndAnEmptyWeekHasNoChange() {
        val s = weekStat(List(7) { null } + listOf<Double?>(null, 10.0, null, 20.0, null, null, null))
        assertEquals(15.0, s.week!!, 0.0)
        assertNull(s.last)
        assertNull(s.percent)
        assertNull(s.today)
    }
}
