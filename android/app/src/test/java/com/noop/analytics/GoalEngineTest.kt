package com.noop.analytics

import com.noop.data.AppleDaily
import com.noop.data.DailyMetric
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.LiftSessionRow
import com.noop.data.MindSessionRow
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Pure JVM tests for [GoalEngine]:
 *  - R2-S8-02: Progress calculation per metric key (all 17 keys + missing-data honesty)
 *  - R2-S8-03: Period rollover, derived streaks, and history rules
 *  - R2-S8-06: Timezone shifts, midnight boundaries, and Monday/Sunday week-start rules
 */
class GoalEngineTest {

    private fun goal(
        id: String = "g1",
        kind: String = GoalRow.KIND_WEEKLY,
        metricKey: String,
        target: Double,
        unit: String = "days",
        comparator: String = GoalRow.COMP_GTE,
        cadence: String = when (kind) {
            GoalRow.KIND_MONTHLY -> GoalRow.CADENCE_MONTHLY
            GoalRow.KIND_LONG -> GoalRow.CADENCE_LONG
            else -> GoalRow.CADENCE_WEEKLY
        },
        startDate: String = "2026-12-01",
        endDate: String? = null,
        status: String = GoalRow.STATUS_ACTIVE,
    ) = GoalRow(
        id = id,
        kind = kind,
        title = metricKey,
        metricKey = metricKey,
        comparator = comparator,
        target = target,
        unit = unit,
        cadence = cadence,
        startDate = startDate,
        endDate = endDate,
        status = status,
        createdAt = 1_764_547_200L,
        updatedAt = 1_764_547_200L,
    )

    // ── Missing data honesty (never fabricate progress) ──────────────────────────

    @Test
    fun `every supported metric key returns hasData=false and null value when sources are empty`() {
        val emptySources = GoalEngine.GoalDataSources()
        val period = GoalEngine.weekBounds(LocalDate.of(2026, 12, 9))
        for (key in GoalEngine.SUPPORTED_METRIC_KEYS) {
            val g = goal(metricKey = key, target = 5.0)
            val m = GoalEngine.measure(g, period, emptySources, ZoneId.of("UTC"))
            assertFalse("Expected hasData=false for $key with empty sources", m.hasData)
            assertNull("Expected null value for $key with empty sources", m.value)

            val progress = GoalEngine.evaluateGoal(
                goal = g,
                sources = emptySources,
                today = LocalDate.of(2026, 12, 9),
                zoneId = ZoneId.of("UTC"),
            )
            assertFalse(progress.hasData)
            assertFalse(progress.met)
            assertEquals(0f, progress.progressFraction, 1e-6f)
            assertEquals(GoalEngine.PaceStatus.NO_DATA, progress.status)
        }
    }

    // ── R2-S8-02: Per-metric progress calculation ────────────────────────────────

    @Test
    fun `sleep_nights_7h counts nights with at least 420 minutes`() {
        val sources = GoalEngine.GoalDataSources(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2026-12-07", totalSleepMin = 450.0), // >= 7h
                DailyMetric("my-whoop", "2026-12-08", totalSleepMin = 390.0), // < 7h
                DailyMetric("my-whoop", "2026-12-09", totalSleepMin = 420.0), // == 7h
                DailyMetric("my-whoop", "2026-12-10", totalSleepMin = 480.0), // >= 7h
            ),
        )
        val p = GoalEngine.evaluateGoal(
            goal = goal(metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H, target = 5.0),
            sources = sources,
            today = LocalDate.of(2026, 12, 10),
            zoneId = ZoneId.of("UTC"),
        )
        assertTrue(p.hasData)
        assertEquals(3.0, p.value!!, 1e-6)
        assertFalse(p.met)
        assertEquals(0.6f, p.progressFraction, 1e-4f)
    }

    @Test
    fun `workouts_count, active_minutes, zone2_minutes, strength_sessions, distance_km compute from workouts`() {
        val utc = ZoneId.of("UTC")
        val mon = ZonedDateTime.of(2026, 12, 7, 8, 0, 0, 0, utc).toEpochSecond()
        val tue = ZonedDateTime.of(2026, 12, 8, 18, 0, 0, 0, utc).toEpochSecond()
        val wed = ZonedDateTime.of(2026, 12, 9, 7, 0, 0, 0, utc).toEpochSecond()

        val workouts = listOf(
            WorkoutRow("my-whoop", mon, mon + 3600, "Running", "my-whoop", durationS = 3600.0, distanceM = 10_000.0, zonesJSON = "[10,50,30,10,0]"),
            WorkoutRow("my-whoop", tue, tue + 2700, "Strength Training", "my-whoop", durationS = 2700.0, avgHr = 120),
            WorkoutRow("my-whoop", wed, wed + 1800, "Cycling", "my-whoop", durationS = 1800.0, distanceM = 15_000.0),
        )
        val liftSessions = listOf(
            // Same start time as Strength Training -> deduped
            LiftSessionRow("lift-1", "my-whoop", tue + 120, tue + 2700, "Strength"),
            // Separate Hevy session on Thu -> counted
            LiftSessionRow("lift-2", "my-whoop", wed + 86400, wed + 86400 + 2400, "Weightlifting"),
        )
        val sources = GoalEngine.GoalDataSources(workouts = workouts, liftSessions = liftSessions)
        val period = GoalEngine.weekBounds(LocalDate.of(2026, 12, 9))

        assertEquals(3.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_WORKOUTS_COUNT, target = 3.0), period, sources, utc).value!!, 1e-6)
        assertEquals(135.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_ACTIVE_MINUTES, target = 150.0, unit = "min"), period, sources, utc).value!!, 1e-6)
        // Running: 60 min * 50% = 30 min; Strength (avgHr 120 -> 45% Z2): 45 * 0.45 = 20.25 min; Cycling has no HR/zones -> ignored
        assertEquals(50.25, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_ZONE2_MINUTES, target = 100.0, unit = "min"), period, sources, utc).value!!, 1e-2)
        // Strength Training + deduped lift-2 = 2
        assertEquals(2.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_STRENGTH_SESSIONS, target = 3.0), period, sources, utc).value!!, 1e-6)
        // 10 km + 15 km = 25 km
        assertEquals(25.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_DISTANCE_KM, target = 30.0, unit = "km"), period, sources, utc).value!!, 1e-6)
    }

    @Test
    fun `rest_days, steps_daily, mindful_minutes, hydration_ml, effort_target_days compute accurately`() {
        val utc = ZoneId.of("UTC")
        val mon = ZonedDateTime.of(2026, 12, 7, 9, 0, 0, 0, utc).toEpochSecond()
        val sources = GoalEngine.GoalDataSources(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2026-12-07", steps = 9500, strain = 62.0, exerciseCount = 1),
                DailyMetric("my-whoop", "2026-12-08", steps = 6200, strain = 34.0, exerciseCount = 0),
                DailyMetric("my-whoop", "2026-12-09", steps = 11200, strain = 55.0, exerciseCount = 0),
            ),
            workouts = listOf(
                WorkoutRow("my-whoop", mon, mon + 2400, "Running", "my-whoop"),
            ),
            mindSessions = listOf(
                MindSessionRow("m1", "2026-12-07", mon, mon + 600, 600, MindSessionRow.KIND_RIDGE_BREATH, null, MindSessionRow.SOURCE_IN_APP, null, null, mon),
                MindSessionRow("m2", "2026-12-09", mon + 172800, mon + 173700, 900, MindSessionRow.KIND_UNGUIDED, null, MindSessionRow.SOURCE_IN_APP, null, null, mon),
            ),
            hydrationMlByDay = mapOf(
                "2026-12-07" to 2600.0,
                "2026-12-08" to 1900.0,
                "2026-12-09" to 2500.0,
            ),
        )
        val period = GoalEngine.weekBounds(LocalDate.of(2026, 12, 9))

        // Rest days: Dec 8 & Dec 9 had no workout & exerciseCount == 0 -> 2
        assertEquals(2.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_REST_DAYS, target = 2.0), period, sources, utc).value!!, 1e-6)
        // Steps days (>= 8000): Dec 7 & Dec 9 -> 2
        assertEquals(2.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_STEPS_DAILY, target = 5.0, unit = "days"), period, sources, utc).value!!, 1e-6)
        // Steps total (unit="steps"): 9500 + 6200 + 11200 = 26900
        assertEquals(26900.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_STEPS_DAILY, target = 50000.0, unit = "steps"), period, sources, utc).value!!, 1e-6)
        // Mindful days: 2; Mindful minutes: 10 + 15 = 25 min
        assertEquals(2.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_MINDFUL_MINUTES, target = 4.0, unit = "days"), period, sources, utc).value!!, 1e-6)
        assertEquals(25.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_MINDFUL_MINUTES, target = 60.0, unit = "min"), period, sources, utc).value!!, 1e-6)
        // Hydration days (>= 2500 ml): Dec 7 & Dec 9 -> 2
        assertEquals(2.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_HYDRATION_ML, target = 5.0, unit = "days"), period, sources, utc).value!!, 1e-6)
        // Effort target days (>= 50): Dec 7 & Dec 9 -> 2
        assertEquals(2.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_EFFORT_TARGET_DAYS, target = 3.0, unit = "days"), period, sources, utc).value!!, 1e-6)
    }

    @Test
    fun `body_age, resting_hr, vo2_max, weight, sleep_regularity, stress_avg compute with LTE and GTE`() {
        val utc = ZoneId.of("UTC")
        val sources = GoalEngine.GoalDataSources(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2026-12-07", restingHr = 52),
                DailyMetric("my-whoop", "2026-12-08", restingHr = 50),
            ),
            appleDaily = listOf(
                AppleDaily("health-connect", "2026-12-08", vo2max = 48.5, weightKg = 78.2),
            ),
            bodyAgeByDay = mapOf("2026-12-07" to 34.2, "2026-12-09" to 33.8),
            stressByDay = mapOf("2026-12-07" to 1.2, "2026-12-08" to 1.6),
            sleepSessions = listOf(
                SleepSession("my-whoop", ZonedDateTime.of(2026, 12, 6, 23, 0, 0, 0, utc).toEpochSecond(), ZonedDateTime.of(2026, 12, 7, 7, 0, 0, 0, utc).toEpochSecond(), zoneId = "UTC"),
                SleepSession("my-whoop", ZonedDateTime.of(2026, 12, 7, 23, 0, 0, 0, utc).toEpochSecond(), ZonedDateTime.of(2026, 12, 8, 7, 0, 0, 0, utc).toEpochSecond(), zoneId = "UTC"),
            ),
        )
        val period = GoalEngine.weekBounds(LocalDate.of(2026, 12, 9))

        assertEquals(33.8, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_BODY_AGE, target = 31.0, comparator = GoalRow.COMP_LTE), period, sources, utc).value!!, 1e-6)
        assertEquals(51.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_RESTING_HR, target = 52.0, comparator = GoalRow.COMP_LTE), period, sources, utc).value!!, 1e-6)
        assertTrue(GoalEngine.isMet(51.0, 52.0, GoalRow.COMP_LTE))
        assertEquals(48.5, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_VO2_MAX, target = 50.0), period, sources, utc).value!!, 1e-6)
        assertEquals(78.2, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_WEIGHT, target = 75.0, comparator = GoalRow.COMP_LTE), period, sources, utc).value!!, 1e-6)
        assertEquals(100.0, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_SLEEP_REGULARITY, target = 85.0), period, sources, utc).value!!, 1e-6)
        assertEquals(1.4, GoalEngine.measure(goal(metricKey = GoalEngine.METRIC_STRESS_AVG, target = 1.5, comparator = GoalRow.COMP_LTE), period, sources, utc).value!!, 1e-6)
    }

    // ── R2-S8-03: Derived streak rules ──────────────────────────────────────────

    @Test
    fun `streak counts consecutive completed met periods and excludes current in-progress period`() {
        val today = LocalDate.of(2026, 12, 16) // Wednesday of week 2026-12-14..2026-12-20
        val periods = listOf(
            GoalPeriodRow("g1", "2026-11-16", "2026-11-22", value = 5.0, met = true, updatedAt = 1L),
            GoalPeriodRow("g1", "2026-11-23", "2026-11-29", value = 2.0, met = false, updatedAt = 2L), // missed -> resets
            GoalPeriodRow("g1", "2026-11-30", "2026-12-06", value = 5.0, met = true, updatedAt = 3L),
            GoalPeriodRow("g1", "2026-12-07", "2026-12-13", value = 6.0, met = true, updatedAt = 4L),
            // Current in-progress week: already met, MUST NOT count toward streak until period ends!
            GoalPeriodRow("g1", "2026-12-14", "2026-12-20", value = 5.0, met = true, updatedAt = 5L),
        )
        assertEquals(2, GoalEngine.computeCurrentStreak(periods, today, GoalRow.CADENCE_WEEKLY, DayOfWeek.MONDAY))
        assertEquals(2, GoalEngine.computeBestStreak(periods, today, GoalRow.CADENCE_WEEKLY, DayOfWeek.MONDAY))

        // On Monday 2026-12-21, week 2026-12-14..2026-12-20 is now completed -> streak becomes 3!
        val nextMonday = LocalDate.of(2026, 12, 21)
        assertEquals(3, GoalEngine.computeCurrentStreak(periods, nextMonday, GoalRow.CADENCE_WEEKLY, DayOfWeek.MONDAY))
        assertEquals(3, GoalEngine.computeBestStreak(periods, nextMonday, GoalRow.CADENCE_WEEKLY, DayOfWeek.MONDAY))
    }

    @Test
    fun `missing gap between completed periods breaks streak`() {
        val today = LocalDate.of(2026, 12, 16)
        val periods = listOf(
            GoalPeriodRow("g1", "2026-11-23", "2026-11-29", value = 5.0, met = true, updatedAt = 1L),
            // Missing week 2026-11-30..2026-12-06
            GoalPeriodRow("g1", "2026-12-07", "2026-12-13", value = 5.0, met = true, updatedAt = 2L),
        )
        assertEquals(1, GoalEngine.computeCurrentStreak(periods, today, GoalRow.CADENCE_WEEKLY, DayOfWeek.MONDAY))
    }

    // ── R2-S8-06: Timezone, midnight boundary, and week-start tests ──────────────

    @Test
    fun `weekStart MONDAY vs SUNDAY shifts period boundaries cleanly`() {
        // Sunday 2026-12-13
        val sunday = LocalDate.of(2026, 12, 13)
        val mondayWeek = GoalEngine.weekBounds(sunday, DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 12, 7), mondayWeek.start)
        assertEquals(LocalDate.of(2026, 12, 13), mondayWeek.end)

        val sundayWeek = GoalEngine.weekBounds(sunday, DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 12, 13), sundayWeek.start)
        assertEquals(LocalDate.of(2026, 12, 19), sundayWeek.end)
    }

    @Test
    fun `midnight boundary and timezone change bucket the same workout instant into the local calendar week`() {
        // 2026-12-14 01:00 UTC is Monday Dec 14 in UTC/Tokyo, but Sunday Dec 13 17:00 in Los Angeles!
        val instant = Instant.parse("2026-12-14T01:00:00Z").epochSecond
        val w = WorkoutRow("my-whoop", instant, instant + 1800, "Running", "my-whoop", durationS = 1800.0)
        val sources = GoalEngine.GoalDataSources(workouts = listOf(w))
        val g = goal(metricKey = GoalEngine.METRIC_WORKOUTS_COUNT, target = 1.0)

        val weekDec7 = GoalEngine.weekBounds(LocalDate.of(2026, 12, 13), DayOfWeek.MONDAY)   // Dec 7..13
        val weekDec14 = GoalEngine.weekBounds(LocalDate.of(2026, 12, 14), DayOfWeek.MONDAY)  // Dec 14..20

        // In America/Los_Angeles (UTC-8), workout is on Sunday Dec 13 -> belongs to weekDec7
        val la = ZoneId.of("America/Los_Angeles")
        assertEquals(1.0, GoalEngine.measure(g, weekDec7, sources, la).value!!, 1e-6)
        assertFalse(GoalEngine.measure(g, weekDec14, sources, la).hasData)

        // In Asia/Tokyo (UTC+9), workout is on Monday Dec 14 -> belongs to weekDec14
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertFalse(GoalEngine.measure(g, weekDec7, sources, tokyo).hasData)
        assertEquals(1.0, GoalEngine.measure(g, weekDec14, sources, tokyo).value!!, 1e-6)
    }

    @Test
    fun `month rollover handles leap year February and year boundaries`() {
        val feb2028 = GoalEngine.monthBounds(LocalDate.of(2028, 2, 15))
        assertEquals(LocalDate.of(2028, 2, 1), feb2028.start)
        assertEquals(LocalDate.of(2028, 2, 29), feb2028.end)
        assertEquals(29, feb2028.totalDays)

        val jan2027 = GoalEngine.monthBounds(LocalDate.of(2027, 1, 1))
        val prevDec = GoalEngine.previousPeriod(jan2027, GoalRow.CADENCE_MONTHLY)
        assertEquals(LocalDate.of(2026, 12, 1), prevDec.start)
        assertEquals(LocalDate.of(2026, 12, 31), prevDec.end)
    }

    @Test
    fun `paused goal sets PaceStatus PAUSED without losing history`() {
        val today = LocalDate.of(2026, 12, 16)
        val history = listOf(
            GoalPeriodRow("g1", "2026-12-07", "2026-12-13", value = 5.0, met = true, updatedAt = 1L),
        )
        val p = GoalEngine.evaluateGoal(
            goal = goal(metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H, target = 5.0),
            sources = GoalEngine.GoalDataSources(),
            today = today,
            persistedPeriods = history,
            globalPaused = true,
        )
        assertEquals(GoalEngine.PaceStatus.PAUSED, p.status)
        assertEquals(1, p.currentStreak)
        assertTrue(p.history.any { it.periodStart == "2026-12-07" && it.met })
    }

    @Test
    fun `average steps is the mean of the days with a count and settles on the last day`() {
        val sources = GoalEngine.GoalDataSources(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2026-12-07", steps = 12_000),
                DailyMetric("my-whoop", "2026-12-08", steps = 8_000),
            ),
        )
        val g = goal(metricKey = GoalEngine.METRIC_STEPS_AVERAGE, target = 9_000.0)
        val midWeek = GoalEngine.evaluateGoal(g, sources, today = LocalDate.of(2026, 12, 9), zoneId = ZoneId.of("UTC"))
        assertEquals(10_000.0, midWeek.value!!, 1e-6)
        assertFalse(midWeek.met)
        assertEquals(GoalEngine.PaceStatus.ON_TRACK, midWeek.status)
        val lastDay = GoalEngine.evaluateGoal(g, sources, today = LocalDate.of(2026, 12, 13), zoneId = ZoneId.of("UTC"))
        assertTrue(lastDay.met)
    }
}
