package com.noop.analytics

import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.MindSessionRow
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class WeekReviewEngineTest {

    private val utc = ZoneId.of("UTC")
    private val mondayDec7 = LocalDate.of(2026, 12, 7) // Monday
    private val sundayDec6 = LocalDate.of(2026, 12, 6) // Sunday

    private fun daily(
        day: LocalDate,
        charge: Double? = 65.0,
        effort: Double? = 42.0,
        sleepMin: Double? = 450.0,
        efficiency: Double? = 90.0,
        rhr: Int? = 54,
        hrv: Double? = 48.0,
        steps: Int? = 9_200,
        activeKcal: Double? = 520.0,
    ): DailyMetric = DailyMetric(
        deviceId = "my-whoop",
        day = day.toString(),
        totalSleepMin = sleepMin,
        efficiency = efficiency,
        deepMin = sleepMin?.let { it * 0.20 },
        remMin = sleepMin?.let { it * 0.22 },
        lightMin = sleepMin?.let { it * 0.58 },
        restingHr = rhr,
        avgHrv = hrv,
        recovery = charge,
        strain = effort,
        steps = steps,
        activeKcalEst = activeKcal,
    )

    private fun workout(
        day: LocalDate,
        sport: String = "Running",
        durationMin: Int = 45,
        zoneId: ZoneId = utc,
    ): WorkoutRow {
        val start = day.atTime(8, 0).atZone(zoneId).toEpochSecond()
        val end = start + durationMin * 60L
        return WorkoutRow(
            deviceId = "my-whoop",
            startTs = start,
            endTs = end,
            sport = sport,
            source = "my-whoop",
            durationS = durationMin * 60.0,
            energyKcal = 420.0,
        )
    }

    private fun goal(
        id: String,
        kind: String,
        title: String,
        metricKey: String,
        target: Double,
        unit: String,
        comparator: String = GoalRow.COMP_GTE,
        startDate: String = "2026-11-01",
        endDate: String? = null,
    ): GoalRow = GoalRow(
        id = id,
        kind = kind,
        title = title,
        metricKey = metricKey,
        comparator = comparator,
        target = target,
        unit = unit,
        cadence = kind,
        startDate = startDate,
        endDate = endDate,
        status = GoalRow.STATUS_ACTIVE,
        createdAt = 1_700_000_000L,
        updatedAt = 1_700_000_000L,
    )

    private fun assertNoJudgmentalWords(text: String) {
        val lower = text.lowercase()
        val regex = Regex("\\b(good|bad)\\b")
        assertFalse(
            "Copy must remain non-judgmental (no 'good'/'bad'): \"$text\"",
            regex.containsMatchIn(lower),
        )
    }

    @Test
    fun fullWeekFixtureComputesAveragesDeltasGoalsMetricsAndHighlights() {
        // Current week (Mon 2026-11-30 .. Sun 2026-12-06) viewed on Mon 2026-12-07 with weekOffset = -1
        val curStart = LocalDate.of(2026, 11, 30)
        val prevStart = curStart.minusWeeks(1)

        val curDays = (0..6).map { i ->
            val d = curStart.plusDays(i.toLong())
            daily(
                day = d,
                charge = 60.0 + i * 2.0, // avg 66.0
                effort = 40.0 + i * 2.0, // avg 46.0, sum 322.0
                sleepMin = 440.0 + i * 5.0, // avg 455.0
                rhr = 54,
                hrv = 48.0,
                steps = 9_000 + i * 100, // avg 9300
                activeKcal = 500.0 + i * 20.0, // avg 560
            )
        }
        val prevDays = (0..6).map { i ->
            val d = prevStart.plusDays(i.toLong())
            daily(
                day = d,
                charge = 56.0,
                effort = 40.0,
                sleepMin = 430.0,
                rhr = 56,
                hrv = 44.0,
                steps = 8_500,
                activeKcal = 450.0,
            )
        }

        val workouts = listOf(
            workout(curStart.plusDays(1), "Running", 50),
            workout(curStart.plusDays(3), "Strength Training", 45),
            workout(curStart.plusDays(5), "Cycling", 65),
            workout(prevStart.plusDays(2), "Running", 40),
        )
        val mindSessions = listOf(
            MindSessionRow(
                id = "m1",
                day = curStart.plusDays(1).toString(),
                startedAt = 1000L,
                endedAt = 1900L,
                durationSec = 900, // 15 min
                kind = MindSessionRow.KIND_RIDGE_BREATH,
                source = MindSessionRow.SOURCE_IN_APP,
                createdAt = 1000L,
            ),
            MindSessionRow(
                id = "m2",
                day = curStart.plusDays(4).toString(),
                startedAt = 2000L,
                endedAt = 3200L,
                durationSec = 1200, // 20 min -> total 35 min
                kind = MindSessionRow.KIND_MEDITATION,
                source = MindSessionRow.SOURCE_IN_APP,
                createdAt = 2000L,
            ),
        )
        val foodDays = listOf(
            FoodDay(
                day = curStart.plusDays(2).toString(),
                energyKcal = 2200.0,
                proteinG = 140.0,
                carbsG = 240.0,
                fatG = 70.0,
                fibreG = 30.0,
                sugarG = 40.0,
                sodiumMg = 2000.0,
                caffeineMg = 120.0,
                mealCount = 3,
                sourcePackages = "com.example.food",
                updatedAt = 1000L,
            ),
        )
        val goals = listOf(
            goal("g1", GoalRow.KIND_WEEKLY, "Nights of 7 h or more", GoalEngine.METRIC_SLEEP_NIGHTS_7H, 5.0, "days"),
            goal("g2", GoalRow.KIND_WEEKLY, "Workouts", GoalEngine.METRIC_WORKOUTS_COUNT, 3.0, "sessions"),
            goal("g3", GoalRow.KIND_WEEKLY, "Active minutes", GoalEngine.METRIC_ACTIVE_MINUTES, 180.0, "min"),
            goal("m1", GoalRow.KIND_MONTHLY, "Monthly workouts", GoalEngine.METRIC_WORKOUTS_COUNT, 12.0, "sessions"),
        )

        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = mondayDec7,
                weekOffset = -1,
                weekStart = DayOfWeek.MONDAY,
                zoneId = utc,
                sources = GoalEngine.GoalDataSources(
                    dailyMetrics = prevDays + curDays,
                    workouts = workouts,
                    mindSessions = mindSessions,
                    foodDays = foodDays,
                    weightByDay = mapOf(
                        prevStart.plusDays(3).toString() to 83.0,
                        curStart.plusDays(4).toString() to 82.4,
                    ),
                    stressByDay = mapOf(
                        prevStart.plusDays(2).toString() to 1.6,
                        curStart.plusDays(2).toString() to 1.2,
                    ),
                ),
                goals = goals,
            ),
        )

        assertEquals(curStart, report.weekBounds.start)
        assertEquals(curStart.plusDays(6), report.weekBounds.end)
        assertEquals(7, report.daysWithData)
        assertTrue(report.hasAnyData)
        assertTrue(report.canGoNext)

        // Headline orb averages & WoW deltas
        assertEquals(66.0, report.chargeAvg.current!!, 0.01)
        assertEquals(10.0, report.chargeAvg.delta!!, 0.01)
        assertEquals(46.0, report.effortAvg.current!!, 0.01)
        assertEquals(6.0, report.effortAvg.delta!!, 0.01)
        assertNotNull(report.restAvg.current)
        assertTrue(report.restAvg.hasDelta)

        // Goals: 2 of 3 weekly goals hit (7h sleep: 7/5 hit; workouts: 3/3 hit; active min: 160/180 missed)
        assertEquals(2, report.goals.weeklyHitCount)
        assertEquals(3, report.goals.weeklyTotalCount)
        assertEquals(1, report.goals.monthlyTotalCount)
        assertTrue(report.goals.monthProgressLabel.startsWith("Month "))
        assertTrue(report.goals.monthlyPaceLabel.startsWith("on pace for "))

        // Key metrics match underlying sources
        val activeMinRow = report.keyMetrics.first { it.kind == WeekReviewEngine.KeyMetricKind.ACTIVE_MINUTES }
        assertEquals(160.0, activeMinRow.current!!, 0.01)
        assertEquals(120.0, activeMinRow.delta!!, 0.01)

        val mindRow = report.keyMetrics.first { it.kind == WeekReviewEngine.KeyMetricKind.MINDFUL_MINUTES }
        assertEquals(35.0, mindRow.current!!, 0.01)

        val foodRow = report.keyMetrics.first { it.kind == WeekReviewEngine.KeyMetricKind.FOOD_KCAL_PER_DAY }
        assertEquals(2200.0, foodRow.current!!, 0.01)

        val weightRow = report.keyMetrics.first { it.kind == WeekReviewEngine.KeyMetricKind.WEIGHT_KG }
        assertEquals(82.4, weightRow.current!!, 0.01)
        assertEquals(-0.6, weightRow.delta!!, 0.01)
        assertEquals(WeekReviewEngine.DeltaDirection.NEUTRAL, weightRow.direction)

        // Training load comparison uses prior baseline
        assertEquals(322.0, report.training.trainingLoad7d!!, 0.01)
        assertEquals(40.0, report.training.usualEffort!!, 0.01)
        assertEquals(280.0, report.training.usualTrainingLoad7d!!, 0.01)
        assertTrue(report.training.hasLoadComparison)
        assertTrue(report.training.trainingLoadInUsualRange)
        assertEquals(3, report.training.totalWorkouts)

        // Best & hardest day are distinct
        assertNotNull(report.recoverySleep.bestDay)
        assertNotNull(report.recoverySleep.hardestDay)
        assertEquals(curStart.plusDays(6), report.recoverySleep.bestDay!!.date)
        assertEquals(curStart, report.recoverySleep.hardestDay!!.date)

        // Non-judgmental copy check
        assertNoJudgmentalWords(report.headline)
        assertNoJudgmentalWords(report.subtitle)
        assertNoJudgmentalWords(report.recoverySleep.verdictLabel)
        report.callouts.forEach {
            assertNoJudgmentalWords(it.title)
            assertNoJudgmentalWords(it.detail)
        }
    }

    @Test
    fun weekWithGapsLeavesMissingDaysNullAndNeverFabricatesZeros() {
        val curStart = LocalDate.of(2026, 11, 30)
        // Only Monday, Wednesday, Friday have readings; Tue/Thu/Sat/Sun are missing
        val sparseDays = listOf(
            daily(curStart, charge = 60.0, effort = 30.0, sleepMin = 420.0, activeKcal = 400.0),
            daily(curStart.plusDays(2), charge = 75.0, effort = 60.0, sleepMin = 480.0, activeKcal = 700.0),
            daily(curStart.plusDays(4), charge = 75.0, effort = 45.0, sleepMin = 450.0, activeKcal = 550.0),
        )

        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                weekOffset = 0,
                weekStart = DayOfWeek.MONDAY,
                zoneId = utc,
                sources = GoalEngine.GoalDataSources(dailyMetrics = sparseDays),
            ),
        )

        assertEquals(3, report.daysWithData)
        // Means divide by 3 tracked days, NOT 7
        assertEquals(70.0, report.chargeAvg.current!!, 0.01)
        assertEquals(45.0, report.effortAvg.current!!, 0.01)
        assertEquals(450.0, report.recoverySleep.sleepAvgMin!!, 0.01)
        assertEquals(550.0, report.training.avgActiveKcal!!, 0.01)

        // Missing slots (indices 1, 3, 5, 6) must be strictly null, never 0.0
        listOf(1, 3, 5, 6).forEach { idx ->
            assertNull("Effort slot $idx must be null", report.training.days[idx].effort)
            assertNull("Active kcal slot $idx must be null", report.training.days[idx].activeKcal)
            assertNull("Sleep min slot $idx must be null", report.recoverySleep.days[idx].sleepMin)
            assertNull("Sleep score slot $idx must be null", report.recoverySleep.days[idx].sleepScore)
        }

        // Absent optional sources stay null
        val weightRow = report.keyMetrics.first { it.kind == WeekReviewEngine.KeyMetricKind.WEIGHT_KG }
        assertNull(weightRow.current)
        assertFalse(weightRow.hasData)
    }

    @Test
    fun firstWeekHasNoPriorWeekDeltasAndNoPersonalBestCallout() {
        val curStart = LocalDate.of(2026, 11, 30)
        val firstWeekDays = (0..6).map { i ->
            daily(curStart.plusDays(i.toLong()), charge = 70.0, effort = 50.0, steps = 12_000)
        }

        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                weekOffset = 0,
                weekStart = DayOfWeek.MONDAY,
                zoneId = utc,
                sources = GoalEngine.GoalDataSources(dailyMetrics = firstWeekDays),
            ),
        )

        assertTrue(report.hasAnyData)
        assertNull(report.chargeAvg.delta)
        assertFalse(report.chargeAvg.hasDelta)
        assertNull(report.effortAvg.delta)
        assertNull(report.restAvg.delta)
        assertNull(report.training.usualEffort)
        assertFalse(report.training.hasLoadComparison)

        report.keyMetrics.forEach { row ->
            assertNull("First week ${row.kind} must not fabricate a WoW delta", row.delta)
        }

        // Personal Best requires >= 7 prior days of history -> must NOT fire on first week
        assertTrue(report.callouts.none { it.kind == WeekReviewEngine.CalloutKind.PERSONAL_BEST })
    }

    @Test
    fun travelTimezoneWeekHonoursPerSessionZoneIdAndCustomWeekStart() {
        // User travels from New York to London while device is currently set to Asia/Tokyo.
        // Week starts on SUNDAY (2026-11-29 .. 2026-12-05).
        val nyZone = ZoneId.of("America/New_York")
        val londonZone = ZoneId.of("Europe/London")
        val tokyoZone = ZoneId.of("Asia/Tokyo")

        // Slept 23:00 Sun Nov 29 -> 07:00 Mon Nov 30 in New York (which is 21:00 Mon Nov 30 in Tokyo,
        // and if it were 06:00 Tue Dec 1 in NY it's still Tue Dec 1; test a late wake: 15:30 UTC = 10:30 NY = 00:30 NEXT day Tokyo!)
        val nyStart = ZonedDateTime.of(2026, 11, 30, 2, 0, 0, 0, nyZone).toEpochSecond()
        val nyEnd = ZonedDateTime.of(2026, 11, 30, 10, 30, 0, 0, nyZone).toEpochSecond() // 8h 30m, wake Mon Nov 30 in NY, Tue Dec 1 in Tokyo!
        val londonStart = ZonedDateTime.of(2026, 12, 2, 23, 0, 0, 0, londonZone).toEpochSecond()
        val londonEnd = ZonedDateTime.of(2026, 12, 3, 7, 0, 0, 0, londonZone).toEpochSecond() // 8h 00m, wake Thu Dec 3 in London

        val sessions = listOf(
            SleepSession(
                deviceId = "my-whoop",
                startTs = nyStart,
                endTs = nyEnd,
                efficiency = 91.0,
                zoneId = nyZone.id,
            ),
            SleepSession(
                deviceId = "my-whoop",
                startTs = londonStart,
                endTs = londonEnd,
                efficiency = 88.0,
                zoneId = londonZone.id,
            ),
        )

        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = LocalDate.of(2026, 12, 5),
                weekOffset = 0,
                weekStart = DayOfWeek.SUNDAY,
                zoneId = tokyoZone,
                sources = GoalEngine.GoalDataSources(sleepSessions = sessions),
            ),
        )

        // Honours Sunday week start
        assertEquals(LocalDate.of(2026, 11, 29), report.weekBounds.start)
        assertEquals(LocalDate.of(2026, 12, 5), report.weekBounds.end)
        assertEquals("Su", report.recoverySleep.days[0].dayShort)

        // NY sleep lands on Monday Nov 30 (slot index 1), NOT Tuesday Dec 1 (Tokyo date)!
        assertEquals(510.0, report.recoverySleep.days[1].sleepMin!!, 0.1)
        assertNull(report.recoverySleep.days[2].sleepMin)
        // London sleep lands on Thursday Dec 3 (slot index 4)
        assertEquals(480.0, report.recoverySleep.days[4].sleepMin!!, 0.1)
    }

    @Test
    fun calloutsRespectMinimumDataThresholdsAndFireWhenMet() {
        val curStart = LocalDate.of(2026, 11, 30)
        // 10 days of prior history (meets MIN_HISTORY_DAYS_PERSONAL_BEST = 7)
        val history = (1..10).map { i ->
            daily(curStart.minusDays(i.toLong()), charge = 68.0, effort = 40.0, steps = 8_000, hrv = 45.0)
        }

        // Case A: Only 3 days in current week -> below MIN_DAYS_PERSONAL_BEST (4), MIN_DAYS_CONSISTENCY (5), MIN_DAYS_RECOVERY_DEFICIT (4)
        val belowThreshold = (0..2).map { i ->
            daily(curStart.plusDays(i.toLong()), charge = 42.0, sleepMin = 330.0, steps = 18_000)
        }
        val gatedReport = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                weekOffset = 0,
                weekStart = DayOfWeek.MONDAY,
                zoneId = utc,
                sources = GoalEngine.GoalDataSources(dailyMetrics = history + belowThreshold),
            ),
        )
        assertTrue("No callouts should fire below minimum data thresholds", gatedReport.callouts.isEmpty())

        // Case B: 5 days in current week with a new steps record AND recovery deficit (Charge 45 vs prior 68)
        val aboveThreshold = (0..4).map { i ->
            daily(
                day = curStart.plusDays(i.toLong()),
                charge = 45.0,
                effort = 58.0,
                sleepMin = 440.0, // 5 nights >= 7h -> consistency streak too!
                steps = if (i == 2) 16_500 else 8_500,
            )
        }
        val activeReport = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                weekOffset = 0,
                weekStart = DayOfWeek.MONDAY,
                zoneId = utc,
                sources = GoalEngine.GoalDataSources(dailyMetrics = history + aboveThreshold),
            ),
        )
        val kinds = activeReport.callouts.map { it.kind }.toSet()
        assertTrue(WeekReviewEngine.CalloutKind.PERSONAL_BEST in kinds)
        assertTrue(WeekReviewEngine.CalloutKind.CONSISTENCY_STREAK in kinds)
        assertTrue(WeekReviewEngine.CalloutKind.RECOVERY_DEFICIT in kinds)
        activeReport.callouts.forEach {
            assertNoJudgmentalWords(it.title)
            assertNoJudgmentalWords(it.detail)
        }
    }

    @Test
    fun d215HidesSageWhenKeyUnavailableAndShowsWhenAvailable() {
        val sampleInsight = WeekReviewEngine.SageOneThing(
            headline = "Your three earliest bedtimes preceded your highest Charge mornings.",
            sampleNote = "n = 3 nights · too few to call yet.",
        )

        val withoutKey = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                sageAvailable = false,
                sageInsight = sampleInsight,
            ),
        )
        assertNull("D2-15: Sage card MUST be hidden when sageAvailable is false", withoutKey.sageOneThing)

        val withKey = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                sageAvailable = true,
                sageInsight = sampleInsight,
            ),
        )
        assertEquals(sampleInsight, withKey.sageOneThing)
    }

    @Test
    fun d216GetYoungerAlwaysShowsRangeAndTypicalPaceCaveat() {
        val curStart = LocalDate.of(2026, 11, 30)
        val prevStart = curStart.minusWeeks(1)
        val longGoal = goal(
            id = "long-ba",
            kind = GoalRow.KIND_LONG,
            title = "Get younger",
            metricKey = GoalEngine.METRIC_BODY_AGE,
            target = 30.0,
            unit = "years",
            comparator = GoalRow.COMP_LTE,
            startDate = "2026-11-02",
            endDate = "2027-02-21",
        )

        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                weekOffset = 0,
                weekStart = DayOfWeek.MONDAY,
                zoneId = utc,
                goals = listOf(longGoal),
                sources = GoalEngine.GoalDataSources(
                    dailyMetrics = listOf(
                        daily(prevStart.plusDays(2), rhr = 55, hrv = 44.0),
                        daily(curStart.plusDays(2), rhr = 54, hrv = 46.0),
                    ),
                    bodyAgeByDay = mapOf(
                        prevStart.plusDays(5).toString() to 33.1,
                        curStart.plusDays(5).toString() to 33.0,
                    ),
                ),
            ),
        )

        val gy = report.getYounger
        assertNotNull(gy)
        assertTrue(gy!!.hasEstimate)
        assertTrue("D2-16: must be a range, not a single point", gy.rangeLowYears!! < gy.rangeHighYears!!)
        assertTrue("D2-16: rangeDisplay must contain en-dash range", gy.rangeDisplay.contains("–"))
        assertEquals(WeekReviewEngine.BODY_AGE_CAVEAT, gy.caveat)
        assertEquals("typical pace; people differ", gy.caveat)
        assertEquals("week 5 of 16", gy.weekProgressLabel)
        assertTrue(gy.drivers.isNotEmpty())

        // Without an active long-term body age goal, Get younger is hidden
        val noLongGoalReport = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(today = sundayDec6),
        )
        assertNull(noLongGoalReport.getYounger)
    }

    @Test
    fun badgesHiddenWhenEmptyAndShownWhenSupplied() {
        val emptyReport = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(today = sundayDec6, earnedBadges = emptyList()),
        )
        assertFalse(emptyReport.hasBadges)

        val withBadges = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(
                today = sundayDec6,
                earnedBadges = listOf(
                    WeekReviewEngine.WeekReviewBadgePreview("b1", "blue", "10K", "Steps", "Tue"),
                ),
            ),
        )
        assertTrue(withBadges.hasBadges)
        assertEquals(1, withBadges.earnedBadges.size)
    }

    @Test
    fun emptyWeekReturnsCleanEmptyState() {
        val report = WeekReviewEngine.build(
            WeekReviewEngine.WeekReviewInput(today = sundayDec6),
        )
        assertFalse(report.hasAnyData)
        assertEquals(0, report.daysWithData)
        assertNull(report.chargeAvg.current)
        assertNull(report.effortAvg.current)
        assertNull(report.restAvg.current)
        assertNull(report.recoverySleep.bestDay)
        assertNull(report.recoverySleep.hardestDay)
        assertTrue(report.callouts.isEmpty())
    }

    @Test
    fun latestReportIsTheWeekJustEndedFromNineOnSunday() {
        fun offset(day: LocalDate, hour: Int, minute: Int = 0) =
            WeekReviewEngine.latestPublishedOffset(day.atTime(hour, minute))
        assertEquals(-2, offset(sundayDec6, 8, 59))
        assertEquals(-1, offset(sundayDec6, 9))
        assertEquals(-1, offset(mondayDec7, 0))
        assertEquals(-1, offset(sundayDec6.minusDays(1), 23))
    }
}
