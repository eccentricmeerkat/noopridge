package com.noop.ui

import com.noop.analytics.DaytimeStress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Unit tests for Ridge-S5 `R2-S5-10`: Stress 7-day stacked bar chart (`Settled`/`Raised`/`High`).
 */
class StressLast7DaysTest {

    private fun resultWithLevels(vararg levels: Double): DaytimeStress.Result {
        val hours = levels.mapIndexed { idx, lvl ->
            DaytimeStress.HourPoint(
                hour = 8 + idx,
                startTs = 1_764_000_000L + idx * 3600L,
                level = lvl,
                meanHr = 65.0,
                rmssd = 40.0,
                maskedForActivity = false,
            )
        }
        return DaytimeStress.Result(
            hours = hours,
            sustainedHigh = false,
            sustainedRun = 0,
            dayMean = if (levels.isEmpty()) null else levels.average(),
            peak = hours.maxByOrNull { it.level ?: 0.0 },
        )
    }

    @Test
    fun formatsMinutesAndHoursCleanly() {
        assertEquals("0m", formatStressZoneMinutes(0))
        assertEquals("30m", formatStressZoneMinutes(30))
        assertEquals("1h 00m", formatStressZoneMinutes(60))
        assertEquals("5h 02m", formatStressZoneMinutes(302))
    }

    @Test
    fun buildsSevenDaysAndBucketsZonesCorrectly() {
        val today = LocalDate.of(2026, 11, 25)
        val map = mapOf(
            // 2 days ago: 4 settled, 2 raised, 1 high -> 240 / 120 / 60 min
            today.minusDays(2) to resultWithLevels(0.4, 0.7, 0.8, 0.9, 1.2, 1.8, 2.3),
            // Yesterday: 3 settled, 1 raised, 2 high -> 180 / 60 / 120 min
            today.minusDays(1) to resultWithLevels(0.5, 0.6, 0.9, 1.5, 2.1, 2.6),
            // Today: 2 settled, 1 raised, 0 high -> 120 / 60 / 0 min
            today to resultWithLevels(0.6, 0.8, 1.4),
        )

        val week = buildLast7DaysStressZones(map, today = today)
        assertEquals(7, week.days.size)
        assertTrue(week.hasAnyScoredDay)

        // Day 0..3 have no data
        assertFalse(week.days[0].hasData)
        // Day 4 (2 days ago)
        assertEquals(240, week.days[4].settledMin)
        assertEquals(120, week.days[4].raisedMin)
        assertEquals(60, week.days[4].highMin)
        // Day 5 (yesterday)
        assertEquals(180, week.days[5].settledMin)
        assertEquals(60, week.days[5].raisedMin)
        assertEquals(120, week.days[5].highMin)
        // Day 6 (today)
        assertTrue(week.days[6].isToday)
        assertEquals("Today", week.days[6].shortLabel)
        assertEquals(120, week.days[6].settledMin)
        assertEquals(60, week.days[6].raisedMin)
        assertEquals(0, week.days[6].highMin)

        // Average high across the 2 completed scored days = (60 + 120) / 2 = 90 min
        assertEquals(90, week.avgHighMinPerDay)
    }

    @Test
    fun comparisonNoteReflectsHigherLowerAndTodayStates() {
        val today = LocalDate.of(2026, 11, 25)
        val highDay = StressDayZoneBar(
            date = today.minusDays(1),
            shortLabel = "Tue",
            fullDateLabel = "Tuesday, 24 November",
            settledMin = 300,
            raisedMin = 120,
            highMin = 120,
            isToday = false,
        )
        assertTrue(stressDayComparisonNote(highDay, avgHighMin = 60).contains("More high stress"))

        val lowDay = highDay.copy(highMin = 20)
        assertTrue(stressDayComparisonNote(lowDay, avgHighMin = 60).contains("Less high stress"))

        val todayBar = highDay.copy(date = today, isToday = true, highMin = 30)
        assertTrue(stressDayComparisonNote(todayBar, avgHighMin = 60).contains("Today is still filling in"))
    }
}
