package com.noop.analytics

import com.noop.data.DismissedWorkout
import com.noop.data.LiftMuscle
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.WorkoutRow
import com.noop.ui.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * RS-12c & RS-14 #6 unit tests:
 *  - Hand-checked 7 / 30 / 60-day range totals with Hero/Cardio/Strength agreement
 *  - Cross-source de-duplication across strap, Health Connect and activity file + dismissed filter
 *  - Sessions without HR counted in time and excluded from HR zones
 *  - Empty range state ("Nothing recorded in this range yet." backed by isEmpty)
 *  - Calories burned calendar heat levels and two-sport day naming
 *  - RS-14 #6 Strength volume tooltip format ("DDD ## MMM - x kg lifted")
 */
class WorkoutsRangeSummaryTest {

    private val zone = ZoneOffset.UTC
    private val anchor = LocalDate.of(2026, 12, 20) // Sunday

    private fun ts(daysAgo: Int, hour: Int = 9): Long =
        anchor.minusDays(daysAgo.toLong()).atTime(hour, 0).atZone(zone).toEpochSecond()

    private fun workout(
        daysAgo: Int,
        sport: String,
        mins: Int,
        kcal: Double? = null,
        strain: Double? = null,
        avgHr: Int? = null,
        maxHr: Int? = null,
        distM: Double? = null,
        zonesJson: String? = null,
        source: String = "my-whoop",
        deviceId: String = "my-whoop",
        hour: Int = 9,
    ): WorkoutRow {
        val start = ts(daysAgo, hour)
        val durS = mins * 60.0
        return WorkoutRow(
            deviceId = deviceId,
            startTs = start,
            endTs = start + mins * 60L,
            sport = sport,
            source = source,
            durationS = durS,
            avgHr = avgHr,
            maxHr = maxHr,
            strain = strain,
            energyKcal = kcal,
            distanceM = distM,
            zonesJSON = zonesJson,
        )
    }

    @Test
    fun handCheckedTotalsFor7_30_60DaysAndAllSessionsStaysComplete() {
        // 4 sessions at daysAgo = 1, 5, 18, 45, and 1 older session at daysAgo = 75
        val w1 = workout(
            daysAgo = 1, sport = "Running", mins = 60, kcal = 600.0, strain = 60.0,
            avgHr = 150, maxHr = 175, distM = 10_000.0, zonesJson = "[10, 20, 30, 30, 10]", // Z4+5 = 40% of 60m = 24m
        )
        val w2 = workout(
            daysAgo = 5, sport = "Strength", mins = 45, kcal = 300.0, strain = 40.0,
            avgHr = 118, maxHr = 148, zonesJson = "[30, 40, 20, 10, 0]", // strength: excluded from Cardio Z4-5
        )
        val w3 = workout(
            daysAgo = 18, sport = "Padel", mins = 90, kcal = 1000.0, strain = 70.0,
            avgHr = 135, maxHr = 166, zonesJson = "[10, 30, 40, 15, 5]", // Z4+5 = 20% of 90m = 18m
        )
        val w4 = workout(
            daysAgo = 45, sport = "Cycling", mins = 120, kcal = 900.0, strain = 70.0,
            avgHr = 132, maxHr = 160, distM = 40_000.0, zonesJson = "[20, 40, 30, 10, 0]", // Z4+5 = 10% of 120m = 12m
        )
        val wOld = workout(
            daysAgo = 75, sport = "Walking", mins = 30, kcal = 120.0, strain = 15.0,
            avgHr = 102, maxHr = 115,
        )
        val all = listOf(w1, w2, w3, w4, wOld)

        // 7-day range: w1 + w2
        val s7 = WorkoutsSummaryEngine.compute(all, rangeDays = 7, anchorDate = anchor, zone = zone)
        assertEquals(2, s7.workoutCount)
        assertEquals(105.0, s7.totalMinutes, 1e-6)
        assertEquals(52.5, s7.avgMinutesPerWorkout!!, 1e-6)
        assertEquals(900.0, s7.totalCaloriesKcal!!, 1e-6)
        assertEquals(450.0, s7.avgCaloriesPerWorkout!!, 1e-6)
        assertEquals(50.0, s7.avgEffort!!, 1e-6)
        assertEquals(WorkoutsEffortBand.MODERATE, s7.effortBand)
        assertEquals("Running", s7.topSportName)
        assertEquals(24.0, s7.zones45CardioMinutes, 1e-6) // Cardio only (w1)
        assertEquals(5, s7.allDedupedSessions.size) // All sessions stays complete

        // 30-day range: w1 + w2 + w3
        val s30 = WorkoutsSummaryEngine.compute(all, rangeDays = 30, anchorDate = anchor, zone = zone)
        assertEquals(3, s30.workoutCount)
        assertEquals(195.0, s30.totalMinutes, 1e-6)
        assertEquals(1900.0, s30.totalCaloriesKcal!!, 1e-6)
        assertEquals((60.0 + 40.0 + 70.0) / 3.0, s30.avgEffort!!, 1e-6)
        assertEquals("Padel", s30.topSportName) // 90m > 60m > 45m
        assertEquals(42.0, s30.zones45CardioMinutes, 1e-6) // 24 + 18
        assertEquals(5, s30.allDedupedSessions.size)

        // 60-day range: w1 + w2 + w3 + w4
        val s60 = WorkoutsSummaryEngine.compute(all, rangeDays = 60, anchorDate = anchor, zone = zone)
        assertEquals(4, s60.workoutCount)
        assertEquals(315.0, s60.totalMinutes, 1e-6)
        assertEquals(2800.0, s60.totalCaloriesKcal!!, 1e-6)
        assertEquals(60.0, s60.avgEffort!!, 1e-6)
        assertEquals("Cycling", s60.topSportName) // 120m > 90m > 60m > 45m
        assertEquals(54.0, s60.zones45CardioMinutes, 1e-6) // 24 + 18 + 12
        assertEquals(5, s60.allDedupedSessions.size)
        // Agreement between Hero Zones 4-5 and Cardio breakdown
        assertEquals(
            s60.breakdown.cardio.zoneMinutes[3] + s60.breakdown.cardio.zoneMinutes[4],
            s60.zones45CardioMinutes,
            1e-6,
        )
    }

    @Test
    fun deduplicatesSameSessionAcrossStrapHealthConnectAndFileAndFiltersDismissed() {
        // Same 50-minute run arriving from strap (rich), Health Connect (thin), and GPX file (distance)
        val strapRun = workout(
            daysAgo = 2, sport = "Running", mins = 50, kcal = 580.0, strain = 62.0,
            avgHr = 148, maxHr = 176, distM = 8_500.0, zonesJson = "[10, 20, 30, 30, 10]",
            source = "my-whoop", deviceId = "my-whoop",
        )
        val hcRun = workout(
            daysAgo = 2, sport = "Running", mins = 50, kcal = 560.0,
            source = "health-connect", deviceId = "health-connect",
        )
        val fileRun = workout(
            daysAgo = 2, sport = "Running", mins = 50, distM = 8_520.0,
            source = "activity-file", deviceId = "activity-file",
        )
        // Dismissed detected bout on another day
        val dismissedDetected = workout(
            daysAgo = 4, sport = "detected", mins = 35, kcal = 220.0,
            source = "my-whoop-noop", deviceId = "my-whoop",
        )
        val marker = DismissedWorkout(
            deviceId = "my-whoop",
            startTs = dismissedDetected.startTs,
            endTs = dismissedDetected.endTs,
        )

        val summary = WorkoutsSummaryEngine.compute(
            rawRows = listOf(hcRun, fileRun, strapRun, dismissedDetected),
            dismissed = listOf(marker),
            rangeDays = 30,
            anchorDate = anchor,
            zone = zone,
        )

        assertEquals(1, summary.workoutCount)
        assertEquals(1, summary.allDedupedSessions.size)
        assertEquals(50.0, summary.totalMinutes, 1e-6)
        assertEquals(580.0, summary.totalCaloriesKcal!!, 1e-6)
        assertEquals("my-whoop", summary.windowSessions.single().source)
    }

    @Test
    fun sessionsWithoutHrAreCountedInTimeAndExcludedFromZones() {
        val noHrRun = workout(
            daysAgo = 1, sport = "Running", mins = 40, kcal = 380.0,
            avgHr = null, maxHr = null, zonesJson = null, distM = 6_000.0,
        )
        val zeroHrWalk = workout(
            daysAgo = 2, sport = "Walking", mins = 30, kcal = 120.0,
            avgHr = 0, maxHr = 0, zonesJson = null,
        )

        val summary = WorkoutsSummaryEngine.compute(
            rawRows = listOf(noHrRun, zeroHrWalk),
            rangeDays = 7,
            anchorDate = anchor,
            zone = zone,
        )

        assertEquals(2, summary.workoutCount)
        assertEquals(70.0, summary.totalMinutes, 1e-6)
        assertEquals(70.0, summary.breakdown.cardio.totalMinutes, 1e-6)
        assertEquals(0.0, summary.breakdown.cardio.totalZoneMinutes, 1e-6)
        assertEquals(0.0, summary.zones45CardioMinutes, 1e-6)
        assertNull(summary.breakdown.cardio.avgHr)
        assertNull(summary.breakdown.cardio.maxHr)
        assertNull(summary.breakdown.cardio.verdict)
    }

    @Test
    fun emptyRangeReturnsCleanEmptySummaryWhileKeepingAllSessions() {
        val oldSession = workout(
            daysAgo = 45, sport = "Running", mins = 45, kcal = 500.0, strain = 55.0,
            avgHr = 144, maxHr = 170,
        )

        val summary = WorkoutsSummaryEngine.compute(
            rawRows = listOf(oldSession),
            rangeDays = 7,
            anchorDate = anchor,
            zone = zone,
        )

        assertTrue(summary.isEmpty)
        assertEquals(0, summary.workoutCount)
        assertEquals(0.0, summary.totalMinutes, 1e-6)
        assertNull(summary.avgEffort)
        assertNull(summary.totalCaloriesKcal)
        assertEquals(WorkoutsEffortBand.NONE, summary.effortBand)
        assertTrue(summary.topSports.isEmpty())
        assertEquals(1, summary.allDedupedSessions.size)
    }

    @Test
    fun calendarNamesBothSportsOnTwoSportDayAndAssignsHeatLevels() {
        val morningRun = workout(daysAgo = 1, sport = "Running", mins = 45, kcal = 520.0, hour = 7)
        val eveningLift = workout(daysAgo = 1, sport = "Strength", mins = 50, kcal = 410.0, hour = 18)

        val summary = WorkoutsSummaryEngine.compute(
            rawRows = listOf(morningRun, eveningLift),
            rangeDays = 7,
            anchorDate = anchor,
            zone = zone,
        )

        assertEquals(DayOfWeek.MONDAY, summary.calendarDays.first().date.dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, summary.calendarDays.last().date.dayOfWeek)

        val targetDay = anchor.minusDays(1)
        val cell = summary.calendarDays.first { it.date == targetDay }
        assertTrue(cell.hasWorkouts)
        assertEquals(930.0, cell.totalKcal, 1e-6)
        assertEquals(4, cell.level) // >= 900 kcal -> darkest red
        assertEquals("Strength and Running", cell.combinedSportLabel) // newest-first order, both named
        assertFalse(summary.calendarDays.first { it.date == anchor }.hasWorkouts)
    }

    @Test
    fun rs14Item6StrengthVolumeTooltipMatchesExactFormat() {
        val dec14 = LocalDate.of(2026, 12, 14) // Monday
        assertEquals(
            "Mon 14 Dec - 4,250 kg lifted",
            WorkoutsSummaryEngine.formatStrengthVolumeTooltip(dec14, 4_250.0, UnitSystem.METRIC),
        )
        val jan5 = LocalDate.of(2026, 1, 5) // Monday (2-digit day ##)
        assertEquals(
            "Mon 05 Jan - 0 kg lifted",
            WorkoutsSummaryEngine.formatStrengthVolumeTooltip(jan5, 0.0, UnitSystem.METRIC),
        )
        assertEquals(
            "Mon 14 Dec - 9,370 lb lifted",
            WorkoutsSummaryEngine.formatStrengthVolumeTooltip(dec14, 4_250.0, UnitSystem.IMPERIAL),
        )
    }

    @Test
    fun strengthVolumeBucketsCarryEndDatesForTooltip() {
        val s1Ts = ts(2, 17)
        val ls = LiftSessionRow("ls1", "d1", s1Ts, s1Ts + 3000L, "Strength", programName = "Push")
        val sets = listOf(
            LiftSetEntity("b1", "d1", "ls1", 0, "Bench Press", LiftMuscle.chest.name, null, 1, 100.0, 10),
        )
        val summary = WorkoutsSummaryEngine.compute(
            rawRows = emptyList(),
            rangeDays = 7,
            liftSessions = listOf(ls),
            liftSets = sets,
            anchorDate = anchor,
            zone = zone,
        )
        val nonZeroBucket = summary.breakdown.strength.volumeBuckets.first { it.volumeKg > 0.0 }
        assertEquals(anchor.minusDays(2), nonZeroBucket.endDate)
        assertEquals(
            "Fri 18 Dec - 1,000 kg lifted",
            WorkoutsSummaryEngine.formatStrengthVolumeTooltip(nonZeroBucket.endDate!!, nonZeroBucket.volumeKg),
        )
    }
}
