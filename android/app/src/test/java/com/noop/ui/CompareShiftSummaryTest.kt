package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareShiftSummaryTest {

    private val hrv = CompareMetric("hrv", "HRV", "Charge", "ms", "my-whoop", 0)
    private val sleep = CompareMetric("sleep_total_min", "Asleep Time", "Rest", "min", "my-whoop", 0)

    @Test
    fun rolling7DayAverage_usesCalendarWindowAcrossGaps() {
        val rows = listOf(
            "2026-09-01" to 40.0,
            "2026-09-02" to 50.0,
            "2026-09-10" to 70.0, // >6 days after Sep 2, so window contains only Sep 10
        )
        val rolled = rolling7DayAverage(rows)
        assertEquals(3, rolled.size)
        assertEquals(40.0, rolled[0].second, 1e-6)
        assertEquals(45.0, rolled[1].second, 1e-6)
        assertEquals(70.0, rolled[2].second, 1e-6)
    }

    @Test
    fun alignByDayWithShift_pairsSameNextAndTwoDaysLater() {
        val a = listOf("2026-09-01" to 1.0, "2026-09-02" to 2.0, "2026-09-03" to 3.0)
        val b = listOf("2026-09-01" to 10.0, "2026-09-02" to 20.0, "2026-09-03" to 30.0, "2026-09-04" to 40.0)

        assertEquals(listOf(1.0 to 10.0, 2.0 to 20.0, 3.0 to 30.0), alignByDayWithShift(a, b, 0))
        assertEquals(listOf(1.0 to 20.0, 2.0 to 30.0, 3.0 to 40.0), alignByDayWithShift(a, b, 1))
        assertEquals(listOf(1.0 to 30.0, 2.0 to 40.0), alignByDayWithShift(a, b, 2))
    }

    @Test
    fun computeCompareShiftSummary_detectsClearPositiveLinkWithNextDayShift() {
        val rowsA = listOf(
            "2026-09-01" to 40.0,
            "2026-09-02" to 45.0,
            "2026-09-03" to 50.0,
            "2026-09-04" to 55.0,
            "2026-09-05" to 60.0,
        )
        val rowsB = listOf(
            "2026-09-02" to 360.0,
            "2026-09-03" to 390.0,
            "2026-09-04" to 420.0,
            "2026-09-05" to 450.0,
            "2026-09-06" to 480.0,
        )
        val summary = computeCompareShiftSummary(hrv, sleep, rowsA, rowsB, shiftDays = 1)
        assertEquals(5, summary.pairedDays)
        assertTrue(summary.hasFit)
        assertEquals("A clear link", summary.fitTitle)
        assertEquals("+1.00", summary.rDisplay)
        assertTrue(summary.headline.contains("the next day"))
        assertTrue(summary.headline.contains("higher"))
    }

    @Test
    fun computeCompareShiftSummary_handlesInsufficientOverlapGracefully() {
        val rowsA = listOf("2026-09-01" to 40.0, "2026-09-02" to 50.0)
        val rowsB = listOf("2026-09-01" to 400.0, "2026-09-02" to 420.0)
        val summary = computeCompareShiftSummary(hrv, sleep, rowsA, rowsB, shiftDays = 0)
        assertEquals(2, summary.pairedDays)
        assertNull(summary.r)
        assertFalse(summary.hasFit)
        assertEquals("No fit drawn", summary.fitTitle)
        assertEquals("—", summary.rDisplay)
    }

    @Test
    fun ridgeSecondSignalColor_neverCollidesWithFirstSignalColor() {
        val a = CompareMetric("sleep_total_min", "Asleep Time", "Rest", "min", "my-whoop", 0)
        val b = CompareMetric("sleep_efficiency", "Sleep Efficiency", "Rest", "%", "my-whoop", 0)
        val colA = ridgeSignalColor(a)
        val colB = ridgeSecondSignalColor(b, colA)
        assertNotEquals(colA, colB)
    }

    @Test
    fun lowerFirstUnlessAcronym_preservesAcronymsAndLowercasesWords() {
        assertEquals("HRV", lowerFirstUnlessAcronym("HRV"))
        assertEquals("BMI", lowerFirstUnlessAcronym("BMI"))
        assertEquals("asleep Time", lowerFirstUnlessAcronym("Asleep Time"))
        assertEquals("charge", lowerFirstUnlessAcronym("Charge"))
    }

    @Test
    fun paddedDomain_padsNonFlatByEightPercentAndFlatByOne() {
        val (lo, hi) = paddedDomain(listOf(10.0, 20.0))
        assertEquals(9.2, lo, 1e-6)
        assertEquals(20.8, hi, 1e-6)

        val (fLo, fHi) = paddedDomain(listOf(50.0, 50.0))
        assertEquals(49.0, fLo, 1e-6)
        assertEquals(51.0, fHi, 1e-6)
    }
}
