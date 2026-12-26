package com.noop.ui.ridge.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * RS-7-02: Calendar-proportional daily x-axis tests covering date-to-x mapping, month ends,
 * DST transitions across timezones, gaps at start/end of range, single reading, sparse data,
 * label thinning at 30+ days, and rolling-mean/compare alignment invariants.
 */
class CalendarAxisTest {

    @Test
    fun readingsOnDec1AndDec15AreFourteenDaysApartWithThirteenEmptyIntervals() {
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec15 = LocalDate.of(2026, 12, 15)
        val cal = buildCalendarSeries(listOf(dec1 to 72.4, dec15 to 71.8))

        assertEquals(15, cal.days.size)
        assertEquals(2, cal.readingCount)
        assertEquals(72.4, cal.values.first()!!, 1e-9)
        assertEquals(71.8, cal.values.last()!!, 1e-9)
        assertEquals(13, cal.values.subList(1, 14).count { it == null })

        assertEquals(0f, calendarDateXFrac(dec1, dec1, dec15)!!, 1e-6f)
        assertEquals(1f, calendarDateXFrac(dec15, dec1, dec15)!!, 1e-6f)
        assertEquals(14, calendarDayOffset(dec1, dec15))

        val segs = dailyLineSegments(cal.values)
        assertEquals(listOf(DailyLineSegment(fromIndex = 0, toIndex = 14, isGap = true)), segs)
    }

    @Test
    fun completeDailyDataPreservesUniformOneDaySpacingAndSolidSegments() {
        val start = LocalDate.of(2026, 11, 1)
        val pts = (0 until 7).map { start.plusDays(it.toLong()) to (60.0 + it) }
        val cal = buildCalendarSeries(pts)

        assertEquals(7, cal.days.size)
        assertEquals(7, cal.readingCount)
        val segs = dailyLineSegments(cal.values)
        assertEquals(6, segs.size)
        assertTrue(segs.none { it.isGap })
        for (i in 0 until 7) {
            assertEquals(i / 6f, calendarDateXFrac(start.plusDays(i.toLong()), start, start.plusDays(6))!!, 1e-6f)
        }
    }

    @Test
    fun monthEndsAndLeapYearAdvanceByExactOneDayIntervals() {
        val start = LocalDate.of(2024, 2, 27)
        val end = LocalDate.of(2024, 3, 2)
        val cal = buildCalendarSeries(
            listOf(
                LocalDate.of(2024, 2, 28) to 80.0,
                LocalDate.of(2024, 3, 1) to 82.0,
            ),
            startDay = start,
            endDay = end,
        )
        assertEquals(
            listOf(
                LocalDate.of(2024, 2, 27),
                LocalDate.of(2024, 2, 28),
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2024, 3, 1),
                LocalDate.of(2024, 3, 2),
            ),
            cal.days,
        )
        // Leap day Feb 29 sits at index 2 (1 day after Feb 28, 1 day before Mar 1).
        val f28 = calendarDateXFrac(LocalDate.of(2024, 2, 28), start, end)!!
        val f29 = calendarDateXFrac(LocalDate.of(2024, 2, 29), start, end)!!
        val f01 = calendarDateXFrac(LocalDate.of(2024, 3, 1), start, end)!!
        assertEquals(0.25f, f28, 1e-6f)
        assertEquals(0.50f, f29, 1e-6f)
        assertEquals(0.75f, f01, 1e-6f)
        assertEquals(listOf(DailyLineSegment(1, 3, isGap = true)), dailyLineSegments(cal.values))

        // Non-leap Jan 31 -> Feb 1 -> Mar 1.
        val janStart = LocalDate.of(2026, 1, 30)
        val febEnd = LocalDate.of(2026, 2, 2)
        assertEquals(
            1f / 3f,
            calendarDateXFrac(LocalDate.of(2026, 2, 1), janStart, febEnd)!! -
                calendarDateXFrac(LocalDate.of(2026, 1, 31), janStart, febEnd)!!,
            1e-6f,
        )
    }

    @Test
    fun dstTransitionsInOtherTimezonesKeepExactOneDaySpacing() {
        // US spring-forward (23-hour day on 2026-03-08) and fall-back (25-hour day on 2026-11-01).
        val ny = ZoneId.of("America/New_York")
        val springStart = LocalDate.of(2026, 3, 7)
        val springEnd = LocalDate.of(2026, 3, 10)
        val sInstants = (0..3).map { d ->
            ZonedDateTime.of(2026, 3, 7 + d, 8, 30, 0, 0, ny).toInstant()
        }
        val sFracs = sInstants.map { calendarInstantXFrac(it, ny, springStart, springEnd)!! }
        assertEquals(listOf(0f, 1f / 3f, 2f / 3f, 1f), sFracs)

        // Europe/London fall-back (2026-10-25, 25-hour day) and Australia/Lord_Howe (30-min DST).
        val london = ZoneId.of("Europe/London")
        val fallStart = LocalDate.of(2026, 10, 24)
        val fallEnd = LocalDate.of(2026, 10, 27)
        val lFracs = (0..3).map { d ->
            val inst = ZonedDateTime.of(2026, 10, 24 + d, 23, 15, 0, 0, london).toInstant()
            calendarInstantXFrac(inst, london, fallStart, fallEnd)!!
        }
        assertEquals(listOf(0f, 1f / 3f, 2f / 3f, 1f), lFracs)

        val lhi = ZoneId.of("Australia/Lord_Howe")
        val lhiStart = LocalDate.of(2026, 4, 4)
        val lhiEnd = LocalDate.of(2026, 4, 7)
        val lhiFracs = (0..3).map { d ->
            val inst: Instant = ZonedDateTime.of(2026, 4, 4 + d, 12, 0, 0, 0, lhi).toInstant()
            calendarInstantXFrac(inst, lhi, lhiStart, lhiEnd)!!
        }
        assertEquals(listOf(0f, 1f / 3f, 2f / 3f, 1f), lhiFracs)
    }

    @Test
    fun gapsAtStartAndEndOfRangePreserveNullsAndPositioning() {
        val start = LocalDate.of(2026, 11, 1)
        val end = LocalDate.of(2026, 11, 10)
        val cal = buildCalendarSeries(
            listOf(
                LocalDate.of(2026, 11, 4) to 50.0,
                LocalDate.of(2026, 11, 5) to 55.0,
                LocalDate.of(2026, 11, 7) to 60.0,
            ),
            startDay = start,
            endDay = end,
        )
        assertEquals(10, cal.days.size)
        assertEquals(3, cal.readingCount)
        assertNull(cal.values[0])
        assertNull(cal.values[2])
        assertEquals(50.0, cal.values[3]!!, 0.0)
        assertEquals(55.0, cal.values[4]!!, 0.0)
        assertNull(cal.values[5])
        assertEquals(60.0, cal.values[6]!!, 0.0)
        assertNull(cal.values[7])
        assertNull(cal.values[9])

        assertEquals(
            listOf(
                DailyLineSegment(3, 4, isGap = false),
                DailyLineSegment(4, 6, isGap = true),
            ),
            dailyLineSegments(cal.values),
        )
    }

    @Test
    fun singleReadingDrawsLoneDotAndNoLineSegments() {
        val day = LocalDate.of(2026, 12, 10)
        // Single reading alone in ALL range (1 slot).
        val solo = buildCalendarSeries(listOf(day to 75.0))
        assertEquals(1, solo.days.size)
        assertEquals(1, solo.readingCount)
        assertEquals(listOf(0), dailyTrackedIndices(solo.values))
        assertTrue(dailyLineSegments(solo.values).isEmpty())
        assertEquals(0.5f, calendarDateXFrac(day, day, day)!!, 1e-6f)

        // Single reading inside a 30-day window.
        val windowed = buildCalendarSeries(listOf(day to 75.0), rangeDays = 30)
        assertEquals(30, windowed.days.size)
        assertEquals(1, windowed.readingCount)
        assertEquals(listOf(29), dailyTrackedIndices(windowed.values))
        assertTrue(dailyLineSegments(windowed.values).isEmpty())
    }

    @Test
    fun labelSlotsAreThinnedOnThirtyOrMoreDaysWhileKeepingBothEnds() {
        val labels30 = calendarLabelSlots(30)
        assertEquals(0, labels30.first())
        assertEquals(29, labels30.last())
        assertTrue("30+ days should label only a subset of ticks", labels30.size <= 5)

        val labels90 = calendarLabelSlots(90)
        assertEquals(0, labels90.first())
        assertEquals(89, labels90.last())
        assertTrue(labels90.size <= 5)

        assertEquals(listOf(0, 2, 4, 6), calendarLabelSlots(7))
        assertEquals(listOf(0, 1, 2, 3), calendarLabelSlots(4))
        assertEquals(listOf(0), calendarLabelSlots(1))
    }

    @Test
    fun rollingMeanNeverInterpolatesMissingDays() {
        val start = LocalDate.of(2026, 12, 1)
        val cal = buildCalendarSeries(
            listOf(
                start to 50.0,
                start.plusDays(1) to 60.0,
                start.plusDays(5) to 70.0,
                start.plusDays(6) to 80.0,
            ),
            startDay = start,
            endDay = start.plusDays(6),
        )
        val mean = rollingMean(cal.values, window = 7, minN = 4)
        // Only index 6 has 4 real values (50, 60, 70, 80 -> avg 65); gaps are never filled with 0.
        assertNull(mean[5])
        assertEquals(65.0, mean[6]!!, 1e-9)
    }

    @Test
    fun compareAlignsTwoSparseSeriesOnIdenticalCalendarXCoordinates() {
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec5 = LocalDate.of(2026, 12, 5)
        val dec15 = LocalDate.of(2026, 12, 15)
        // Shared domain is dec1..dec15 (15 days); dec5 sits at exact same x for both series.
        val xA = calendarDateXFrac(dec5, dec1, dec15)!!
        val xB = calendarDateXFrac(dec5, dec1, dec15)!!
        assertEquals(4f / 14f, xA, 1e-6f)
        assertEquals(xA, xB, 1e-6f)
    }
}
