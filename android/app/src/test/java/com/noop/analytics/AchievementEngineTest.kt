package com.noop.analytics

import com.noop.data.AchievementRow
import com.noop.data.DailyMetric
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.MindSessionRow
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import com.noop.ui.UnitSystem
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

/**
 * Unit tests for [AchievementCatalog] and [AchievementEngine] (Ridge-S12 / R2-S12-03 & R2-S12-05):
 *  - Catalogue integrity (unique IDs, all 5 tiers, all 5 categories).
 *  - Never unlocks on empty, null, or zero/partial data.
 *  - Unlock once only (idempotent; never downgrades or re-unlocks when data disappears or changes).
 *  - Silent history backfill (`notified = true`) vs fresh live unlock (`notified = false`).
 *  - Timezone & DST edge cases (consecutive-day streaks across spring-forward / fall-back,
 *    early-bird local hour resolution).
 *  - Personal records (with metric/imperial formatting), streaks, and 90-day notable stats.
 */
class AchievementEngineTest {

    private val utc = ZoneId.of("UTC")
    private val london = ZoneId.of("Europe/London")
    private val now = 1_765_238_400L // 2025-12-09T00:00:00Z

    @Test
    fun `catalog has unique ids and spans all five tiers and sixteen categories`() {
        val ids = AchievementCatalog.ALL.map { it.id }
        assertEquals("duplicate achievement IDs", ids.size, ids.toSet().size)
        assertEquals(16, AchievementCatalog.Category.entries.size)
        assertEquals(365, AchievementCatalog.ALL.size)
        assertEquals(AchievementCatalog.Tier.entries.toSet(), AchievementCatalog.ALL.map { it.tier }.toSet())
        assertEquals(AchievementCatalog.Category.entries.toSet(), AchievementCatalog.ALL.map { it.category }.toSet())
        assertTrue(AchievementCatalog.ALL.all { it.threshold > 0.0 })
    }

    @Test
    fun `no two badges are the same rule at the same threshold`() {
        // RS-11d: "150 active minutes in a week" and "1 week at 150+ active min" were one achievement twice.
        val dupes = AchievementCatalog.ALL.groupBy { it.rule to it.threshold }.filter { it.value.size > 1 }
            .map { (k, v) -> "${k.first}@${k.second}: ${v.map { it.id }}" }
        assertEquals("duplicate badges: $dupes", emptyList<String>(), dupes)
    }

    @Test
    fun `time on the ridge counts from the install day, not from imported history`() {
        // RS-11d: two years of imported history, but Ridge was installed 40 days before the last data day.
        val input = AchievementEngine.EvaluationInput(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2023-12-01", recovery = 60.0),
                DailyMetric("my-whoop", "2025-11-01", recovery = 62.0),
                DailyMetric("my-whoop", "2025-12-09", recovery = 64.0),
            ),
            ridgeSinceDay = java.time.LocalDate.of(2025, 10, 30),
        )
        val rows = AchievementEngine.evaluate(input, emptyList(), nowEpochSec = now, isBackfill = false, zoneId = java.time.ZoneOffset.UTC).rows
            .associateBy { it.id }
        assertTrue(rows.getValue("time_on_ridge_1").isUnlocked)   // 30 days
        assertTrue(!rows.getValue("time_on_ridge_6").isUnlocked)  // 180 days
        assertTrue(!rows.getValue("time_on_ridge_2").isUnlocked)  // 2 years
    }

    @Test
    fun `time on the ridge has no outcome without an install day`() {
        val input = AchievementEngine.EvaluationInput(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2023-12-01", recovery = 60.0),
                DailyMetric("my-whoop", "2025-12-09", recovery = 64.0),
            ),
        )
        val rows = AchievementEngine.evaluate(input, emptyList(), nowEpochSec = now, isBackfill = false, zoneId = java.time.ZoneOffset.UTC).rows
        assertTrue(rows.none { it.id.startsWith("time_on_ridge") && it.isUnlocked })
    }

    @Test
    fun `journal badges count days journalled, not questions answered`() {
        // RS-11c: ten questions on each of one day is one entry; ten different days is ten.
        fun entries(days: List<String>, perDay: Int) = days.flatMap { d ->
            (1..perDay).map { q -> com.noop.data.JournalEntry("my-whoop", d, "Q$q", true) }
        }
        fun unlocked(list: List<com.noop.data.JournalEntry>): Boolean = AchievementEngine.evaluate(
            AchievementEngine.EvaluationInput(journalEntries = list), emptyList(),
            nowEpochSec = now, isBackfill = false, zoneId = java.time.ZoneOffset.UTC,
        ).rows.associateBy { it.id }.getValue("journal_entries_10").isUnlocked
        assertTrue(!unlocked(entries(listOf("2025-11-01"), 12)))
        assertTrue(unlocked(entries((1..10).map { "2025-11-%02d".format(it) }, 1)))
    }

    @Test
    fun `welcome badge unlocks once onboarding is completed`() {
        val rows = AchievementEngine.evaluate(
            AchievementEngine.EvaluationInput(onboardingCompleted = true), emptyList(),
            nowEpochSec = now, isBackfill = false, zoneId = java.time.ZoneOffset.UTC,
        ).rows.associateBy { it.id }
        assertTrue(rows.getValue("welcome_ridge").isUnlocked)
    }

    @Test
    fun `empty or partial null data unlocks nothing`() {
        val partialInput = AchievementEngine.EvaluationInput(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2025-12-01", steps = null, totalSleepMin = null, recovery = null, strain = null),
                DailyMetric("my-whoop", "2025-12-02", steps = 0, totalSleepMin = 0.0),
            ),
            sleepSessions = listOf(
                // Short nap (< 3h) should not count as an overnight night tracked
                SleepSession("my-whoop", startTs = 1_764_676_800L, endTs = 1_764_680_400L, zoneId = "UTC"),
            ),
            workouts = listOf(
                // Invalid zero-length workout
                WorkoutRow("my-whoop", startTs = 1_764_680_000L, endTs = 1_764_680_000L, sport = "Running", source = "manual", durationS = 0.0),
            ),
            mindSessions = listOf(
                MindSessionRow("m0", "2025-12-01", 1_764_680_000L, 1_764_680_000L, durationSec = 0, kind = MindSessionRow.KIND_MEDITATION, source = MindSessionRow.SOURCE_IN_APP, createdAt = now),
            ),
            goals = emptyList(),
            goalPeriods = listOf(
                // met=true with value=null must not unlock
                GoalPeriodRow("missing-goal", "2025-12-01", "2025-12-07", value = null, met = true, updatedAt = now),
            ),
        )

        val result = AchievementEngine.evaluate(partialInput, nowEpochSec = now, isBackfill = false, zoneId = utc)
        assertTrue("expected zero unlocks on partial/null data, got ${result.newlyUnlocked.map { it.id }}", result.newlyUnlocked.isEmpty())
        assertTrue(result.rows.all { !it.isUnlocked && it.progress == 0.0 })
    }

    @Test
    fun `silent history backfill marks unlocked rows notified while live unlocks stay unnotified`() {
        val historyInput = AchievementEngine.EvaluationInput(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2025-11-10", steps = 12_500, totalSleepMin = 450.0, efficiency = 92.0, deepMin = 95.0),
            ),
        )

        // 1. First run: silent history backfill
        val backfill = AchievementEngine.evaluate(
            input = historyInput,
            existingRows = emptyList(),
            nowEpochSec = now,
            isBackfill = true,
            zoneId = utc,
        )
        val steps10k = backfill.rows.first { it.id == "steps_day_10k" }
        assertTrue(steps10k.isUnlocked)
        assertTrue("backfill unlock must be silently notified", steps10k.notified)
        assertTrue("backfill must produce zero pending celebrations", backfill.pendingCelebrations.isEmpty())

        val perfectNight = backfill.rows.first { it.id == "rest_perfect_90" }
        assertTrue(perfectNight.isUnlocked)
        assertTrue(perfectNight.notified)

        // 2. Second run (live): new 16,000-step day unlocks 15K with notified = false,
        //    while 10K stays unlocked with its original timestamp & notified = true.
        val liveInput = historyInput.copy(
            dailyMetrics = historyInput.dailyMetrics + DailyMetric("my-whoop", "2025-12-09", steps = 16_200),
        )
        val live = AchievementEngine.evaluate(
            input = liveInput,
            existingRows = backfill.rows,
            nowEpochSec = now + 3600L,
            isBackfill = false,
            zoneId = utc,
        )

        val steps10kAfter = live.rows.first { it.id == "steps_day_10k" }
        assertEquals(steps10k.unlockedAt, steps10kAfter.unlockedAt)
        assertTrue(steps10kAfter.notified)
        assertFalse(live.newlyUnlocked.any { it.id == "steps_day_10k" })

        val steps15k = live.rows.first { it.id == "steps_day_15k" }
        assertTrue(steps15k.isUnlocked)
        assertFalse("live unlock must be pending notification", steps15k.notified)
        assertTrue(live.pendingCelebrations.any { it.id == "steps_day_15k" })
    }

    @Test
    fun `unlock once only preserves unlocked badges even if underlying data is removed`() {
        val originalTs = 1_760_000_000L
        val existing = listOf(
            AchievementRow(
                id = "steps_day_10k",
                tier = AchievementRow.TIER_BLUE,
                unlockedAt = originalTs,
                progress = 1.0,
                bestValue = 14_000.0,
                notified = true,
                updatedAt = originalTs,
            ),
        )

        val result = AchievementEngine.evaluate(
            input = AchievementEngine.EvaluationInput(),
            existingRows = existing,
            nowEpochSec = now,
            isBackfill = false,
            zoneId = utc,
        )

        val row = result.rows.first { it.id == "steps_day_10k" }
        assertTrue(row.isUnlocked)
        assertEquals(originalTs, row.unlockedAt)
        assertEquals(1.0, row.progress, 0.0)
        assertEquals(14_000.0, row.bestValue!!, 0.0)
        assertTrue(row.notified)
        assertTrue(result.newlyUnlocked.isEmpty())
    }

    @Test
    fun `streaks and early bird workouts handle DST transitions and local timezones accurately`() {
        // UK BST spring-forward is 2025-03-30 (23-hour calendar day).
        val dstDays = listOf("2025-03-29", "2025-03-30", "2025-03-31").map { d ->
            DailyMetric("my-whoop", d, steps = 9_000, totalSleepMin = 440.0, recovery = 85.0)
        }
        // 06:15 BST on 2025-03-31 is 05:15 UTC -> early bird in Europe/London (< 07:00)
        val earlyStart = ZonedDateTime.of(2025, 3, 31, 6, 15, 0, 0, london).toEpochSecond()
        // 08:30 BST is NOT early bird
        val lateStart = ZonedDateTime.of(2025, 3, 31, 8, 30, 0, 0, london).toEpochSecond()

        val input = AchievementEngine.EvaluationInput(
            dailyMetrics = dstDays,
            workouts = listOf(
                WorkoutRow("my-whoop", earlyStart, earlyStart + 3_600L, "Running", "manual", durationS = 3_600.0, distanceM = 10_500.0),
                WorkoutRow("my-whoop", lateStart, lateStart + 1_800L, "Cycling", "manual", durationS = 1_800.0),
            ),
        )

        val result = AchievementEngine.evaluate(input, nowEpochSec = now, isBackfill = true, zoneId = london)
        val byId = result.rows.associateBy { it.id }

        assertTrue("3-day step streak should survive spring-forward DST", byId.getValue("steps_streak_3").isUnlocked)
        assertTrue("3-night sleep streak should survive spring-forward DST", byId.getValue("sleep_7h_streak_3").isUnlocked)
        assertTrue("3-day charge 80+ streak should unlock", byId.getValue("charge_80_streak_3").isUnlocked)
        assertTrue("early-bird workout before 07:00 local should unlock", byId.getValue("early_bird_1").isUnlocked)
        assertEquals(1.0, byId.getValue("early_bird_1").bestValue!!, 0.001)
        assertTrue("10 km run should unlock", byId.getValue("run_longest_10k").isUnlocked)
        assertTrue("60-min workout should unlock", byId.getValue("workout_longest_60").isUnlocked)
    }

    @Test
    fun `mindfulness, goals, and charge bounce back rules evaluate accurately`() {
        val goalWeekly = GoalRow(
            id = "g-w1", kind = GoalRow.KIND_WEEKLY, title = "Sleep", metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            target = 5.0, unit = "days", cadence = GoalRow.CADENCE_WEEKLY, startDate = "2025-11-01",
            createdAt = now - 86_400L * 20, updatedAt = now,
        )
        val goalLong = GoalRow(
            id = "g-l1", kind = GoalRow.KIND_LONG, title = "Half marathon", metricKey = GoalEngine.METRIC_DISTANCE_KM,
            target = 21.1, unit = "km", cadence = GoalRow.CADENCE_LONG, startDate = "2025-09-01",
            status = GoalRow.STATUS_COMPLETED, createdAt = now - 86_400L * 60, updatedAt = now - 86_400L,
        )

        val input = AchievementEngine.EvaluationInput(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2025-12-01", recovery = 32.0),
                DailyMetric("my-whoop", "2025-12-02", recovery = 68.0), // +36 bounce back after <40
            ),
            mindSessions = listOf(
                MindSessionRow(
                    id = "ms-1", day = "2025-12-01", startedAt = now - 7200L, endedAt = now - 6600L,
                    durationSec = 600, kind = MindSessionRow.KIND_RIDGE_BREATH,
                    source = MindSessionRow.SOURCE_BREATHE, createdAt = now - 6600L,
                ),
            ),
            goals = listOf(goalWeekly, goalLong),
            goalPeriods = listOf(
                GoalPeriodRow("g-w1", "2025-11-24", "2025-11-30", value = 6.0, met = true, updatedAt = now),
            ),
        )

        val result = AchievementEngine.evaluate(input, nowEpochSec = now, isBackfill = false, zoneId = utc)
        val byId = result.rows.associateBy { it.id }

        assertTrue(byId.getValue("charge_bounce_back").isUnlocked)
        assertTrue(byId.getValue("mind_sessions_1").isUnlocked)
        assertTrue(byId.getValue("mind_longest_10").isUnlocked)
        assertTrue(byId.getValue("breathe_1").isUnlocked)
        assertTrue(byId.getValue("first_goal_set").isUnlocked)
        assertTrue(byId.getValue("weekly_goals_1").isUnlocked)
        assertTrue(byId.getValue("summits_1").isUnlocked)
    }

    @Test
    fun `personal records, streaks, and notable stats compute accurately and format units`() {
        val today = LocalDate.of(2025, 12, 9)
        val runTs = ZonedDateTime.of(2025, 10, 20, 8, 0, 0, 0, utc).toEpochSecond() // Monday
        val input = AchievementEngine.EvaluationInput(
            dailyMetrics = listOf(
                DailyMetric("my-whoop", "2025-10-14", restingHr = 51, avgHrv = 62.0, recovery = 82.0, steps = 24_310, totalSleepMin = 594.0),
                DailyMetric("my-whoop", "2025-11-19", restingHr = 69, avgHrv = 28.0, recovery = 19.0, strain = 70.0),
                DailyMetric("my-whoop", "2025-12-08", totalSleepMin = 450.0, recovery = 72.0, strain = 68.0),
                DailyMetric("my-whoop", "2025-12-09", totalSleepMin = 460.0, recovery = 75.0, strain = 70.0),
            ),
            workouts = listOf(
                WorkoutRow("my-whoop", runTs, runTs + 6000L, "Tempo run", "manual", durationS = 6000.0, distanceM = 21_100.0, maxHr = 179),
                WorkoutRow("my-whoop", runTs + 86_400L, runTs + 88_200L, "Strength", "manual", durationS = 1800.0),
            ),
        )

        val prsMetric = AchievementEngine.computePersonalRecords(input, UnitSystem.METRIC, DayOfWeek.MONDAY, utc)
        assertEquals("24,310", prsMetric.first { it.id == "pr_steps_day" }.valueText)
        assertTrue(prsMetric.first { it.id == "pr_longest_run" }.valueText.contains("km"))
        assertEquals("2", prsMetric.first { it.id == "pr_workouts_week" }.valueText)

        val prsImperial = AchievementEngine.computePersonalRecords(input, UnitSystem.IMPERIAL, DayOfWeek.MONDAY, utc)
        assertTrue(prsImperial.first { it.id == "pr_longest_run" }.valueText.contains("mi"))

        val streaks = AchievementEngine.computeStreaks(input, today, utc)
        assertEquals(2, streaks.first { it.id == "streak_sleep_7h" }.count)
        assertEquals(2, streaks.first { it.id == "streak_charge_60" }.count)
        assertEquals(2, streaks.first { it.id == "streak_effort_65" }.count)

        val notable = AchievementEngine.computeNotableStats(input, today, utc)
        assertEquals("51 bpm", notable.first { it.id == "ns_low_rhr" }.valueText)
        assertEquals("69 bpm", notable.first { it.id == "ns_high_rhr" }.valueText)
        assertEquals("28 ms", notable.first { it.id == "ns_low_hrv" }.valueText)
        assertEquals("62 ms", notable.first { it.id == "ns_high_hrv" }.valueText)
        assertEquals("179 bpm", notable.first { it.id == "ns_max_hr" }.valueText)
        assertEquals("9 h 54", notable.first { it.id == "ns_longest_sleep" }.valueText)
        assertEquals("19", notable.first { it.id == "ns_low_charge" }.valueText)
    }
}
