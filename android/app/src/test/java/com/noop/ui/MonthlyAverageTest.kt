package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthlyAverageTest {
    @Test
    fun eachMonthAveragesItsReadingsAndAnEmptyMonthHasNoPoint() {
        val points = monthlyAverages(listOf(10.0, null, 20.0, null, null, 40.0), listOf(1, 1, 1, 2, 2, 3))
        assertEquals(listOf(MonthAverage(1.0, 15.0), MonthAverage(5.0, 40.0)), points)
    }

    @Test
    fun theAverageNeedsThreeMonthsOrMore() {
        assertFalse(monthlyAveragePossible(ExploreRange.Month))
        assertTrue(monthlyAveragePossible(ExploreRange.Quarter))
        assertTrue(monthlyAveragePossible(ExploreRange.All))
    }
}
