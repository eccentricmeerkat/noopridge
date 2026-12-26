package com.noop.analytics

import com.noop.data.AchievementRow
import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.FoodEntry
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.JournalEntry
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.MindSessionRow
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import com.noop.ui.UnitFormatter
import com.noop.ui.UnitSystem
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure, JVM-testable achievement evaluation, personal records, streaks, and notable stats engine
 * (Ridge-S12 / R2-S12-03).
 *
 * Design invariants:
 *  - **Idempotent & unlock-once-only:** once an [AchievementRow] has a non-null `unlockedAt`, it
 *    is never downgraded, re-locked, or re-unlocked. Its original `unlockedAt` and `notified`
 *    state are preserved across re-evaluations.
 *  - **Never unlock on partial or missing data:** empty inputs, null metrics, and zero/negative
 *    readings produce `progress = 0.0` and `unlockedAt = null`.
 *  - **Silent history backfill:** when `isBackfill = true`, newly unlocked rows are written with
 *    `notified = true` so existing users are not flooded with celebration modals at first launch.
 *    Fresh live evaluations (`isBackfill = false`) write `notified = false` for newly unlocked
 *    badges.
 *  - **Timezone-safe calendar boundaries:** all day streaks and early-bird checks use [LocalDate]
 *    and an explicit [ZoneId] (immune to DST 23 h / 25 h day length changes).
 */
object AchievementEngine {

    const val STEP_STREAK_DAILY_THRESHOLD = 8_000
    const val SLEEP_7H_MINUTES = 420.0
    const val REST_STRONG_THRESHOLD = 85.0
    const val CHARGE_HIGH_THRESHOLD = 80.0
    const val CHARGE_STREAK_DISPLAY_THRESHOLD = 60.0
    const val CHARGE_LOW_THRESHOLD = 40.0
    const val CHARGE_BOUNCE_DELTA = 25.0
    const val EFFORT_HIGH_THRESHOLD = 70.0
    const val EFFORT_STREAK_DISPLAY_THRESHOLD = 65.0
    const val EARLY_BIRD_HOUR_EXCLUSIVE = 7
    const val NOTABLE_STATS_WINDOW_DAYS = 90L

    private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    /** Pure data snapshot consumed by [evaluate], [computePersonalRecords], [computeStreaks], and [computeNotableStats]. */
    data class EvaluationInput(
        val dailyMetrics: List<DailyMetric> = emptyList(),
        val sleepSessions: List<SleepSession> = emptyList(),
        val workouts: List<WorkoutRow> = emptyList(),
        val mindSessions: List<MindSessionRow> = emptyList(),
        val goals: List<GoalRow> = emptyList(),
        val goalPeriods: List<GoalPeriodRow> = emptyList(),
        val foodDays: List<FoodDay> = emptyList(),
        val foodEntries: List<FoodEntry> = emptyList(),
        val liftSessions: List<LiftSessionRow> = emptyList(),
        val liftSets: List<LiftSetEntity> = emptyList(),
        val journalEntries: List<JournalEntry> = emptyList(),
        val hydrationMlByDay: Map<String, Double> = emptyMap(),
        val hydrationGoalMl: Double = 2500.0,
        val climbMByDay: Map<String, Double> = emptyMap(),
        val bodyAgeSeries: List<Pair<String, Double>> = emptyList(),
        val calendarAgeYears: Double? = null,
        val vo2MaxSeries: List<Pair<String, Double>> = emptyList(),
        val heartDataHours: Double? = null,
        val pairedDeviceCount: Int = 0,
        val onboardingCompleted: Boolean = false,
        /**
         * RS-11d (B11.3): the day Ridge was first installed on this device. "Time on the Ridge" counts from here, not from the
         * first day of any data, which includes years of imported WHOOP / Health Connect history from before Ridge.
         */
        val ridgeSinceDay: LocalDate? = null,
        val backupCompleted: Boolean = false,
        val peerCheckOpened: Boolean = false,
        val experimentsCompletedCount: Int = 0,
        val patternsFoundCount: Int = 0,
        val sageQuestionsCount: Int = 0,
        val labResultsCount: Int = 0,
    )

    /** Result of a full evaluation pass. */
    data class EvaluationResult(
        /** All catalog rows after evaluation (ready to upsert into Room). */
        val rows: List<AchievementRow>,
        /** Rows that transitioned from locked -> unlocked during THIS pass. */
        val newlyUnlocked: List<AchievementRow>,
        /** Subset of [newlyUnlocked] with `notified == false` (eligible for live celebration UI). */
        val pendingCelebrations: List<AchievementRow>,
    )

    /** One row in the "Personal records" card (`Achievements.dc.html`). */
    data class PersonalRecord(
        val id: String,
        val name: String,
        val whenLabel: String,
        val valueText: String,
        val rawValue: Double,
    )

    /** One column in the "Streaks" triad (`Achievements.dc.html`). */
    data class StreakStat(
        val id: String,
        val valueText: String,
        val subtitle: String,
        val accentHex: Long,
        val iconKey: String,
        val count: Int,
    )

    /** One row in the "Notable stats" 90-day extremes card (`Achievements.dc.html`). */
    data class NotableStat(
        val id: String,
        val name: String,
        val whenLabel: String,
        val valueText: String,
        val iconKey: String,
        val isHigh: Boolean,
    )

    private data class RuleOutcome(
        val bestValue: Double?,
        val thresholdCrossedAtEpochSec: Long?,
    )

    // MARK: - Main evaluation pass

    /**
     * Evaluate every achievement in [AchievementCatalog.ALL] against [input] and [existingRows].
     *
     * @param isBackfill `true` on initial history backfill so newly unlocked rows get
     *   `notified = true` (silent); `false` on live post-event evaluations so newly unlocked rows
     *   get `notified = false` (eligible for celebration modal).
     */
    fun evaluate(
        input: EvaluationInput,
        existingRows: List<AchievementRow> = emptyList(),
        nowEpochSec: Long,
        isBackfill: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): EvaluationResult {
        val existingById = existingRows.associateBy { it.id }
        val metricsByDay = deduplicateDailyMetrics(input.dailyMetrics)
        val sortedDays = metricsByDay.keys.sorted()
        val overnightSleeps = input.sleepSessions
            .filter { it.endTs > it.effectiveStartTs && !isNapInZone(it, zoneId) }
            .sortedBy { it.endTs }
        val validWorkouts = input.workouts
            .filter { it.endTs > it.startTs || (it.durationS != null && it.durationS > 0.0) }
            .sortedBy { it.startTs }
        val validMindSessions = input.mindSessions
            .filter { it.durationSec > 0 }
            .sortedBy { it.startedAt }
        val goalsById = input.goals.associateBy { it.id }

        // Precompute per-day sleep minutes (prefer DailyMetric.totalSleepMin, fallback to overnight SleepSession)
        val sleepMinByDay: Map<LocalDate, Double> = buildSleepMinutesByDay(metricsByDay, overnightSleeps, zoneId)

        val evaluatedRows = ArrayList<AchievementRow>(AchievementCatalog.ALL.size)
        val newlyUnlocked = mutableListOf<AchievementRow>()

        for (def in AchievementCatalog.ALL) {
            val existing = existingById[def.id]
            val outcome = evaluateRule(
                def = def,
                input = input,
                metricsByDay = metricsByDay,
                sortedDays = sortedDays,
                sleepMinByDay = sleepMinByDay,
                overnightSleeps = overnightSleeps,
                workouts = validWorkouts,
                mindSessions = validMindSessions,
                goals = input.goals,
                goalsById = goalsById,
                goalPeriods = input.goalPeriods,
                zoneId = zoneId,
            )

            val best = maxNullable(existing?.bestValue, outcome.bestValue)
            val alreadyUnlocked = existing?.unlockedAt != null
            val meetsThreshold = outcome.bestValue != null && outcome.bestValue >= def.threshold && def.threshold > 0.0

            val row = if (alreadyUnlocked) {
                // Unlock-once-only: never downgrade, never alter unlockedAt, preserve notified flag.
                AchievementRow(
                    id = def.id,
                    tier = def.tier.id,
                    unlockedAt = existing!!.unlockedAt,
                    progress = 1.0,
                    bestValue = best,
                    notified = existing.notified,
                    updatedAt = nowEpochSec,
                )
            } else if (meetsThreshold) {
                val unlockTs = outcome.thresholdCrossedAtEpochSec ?: nowEpochSec
                val unlockedRow = AchievementRow(
                    id = def.id,
                    tier = def.tier.id,
                    unlockedAt = unlockTs,
                    progress = 1.0,
                    bestValue = best,
                    notified = isBackfill,
                    updatedAt = nowEpochSec,
                )
                newlyUnlocked.add(unlockedRow)
                unlockedRow
            } else {
                val computedProgress = if (best != null && def.threshold > 0.0) {
                    (best / def.threshold).coerceIn(0.0, 0.9999)
                } else {
                    0.0
                }
                AchievementRow(
                    id = def.id,
                    tier = def.tier.id,
                    unlockedAt = null,
                    progress = max(existing?.progress?.coerceAtMost(0.9999) ?: 0.0, computedProgress),
                    bestValue = best,
                    notified = false,
                    updatedAt = nowEpochSec,
                )
            }

            evaluatedRows.add(row)
        }

        return EvaluationResult(
            rows = evaluatedRows,
            newlyUnlocked = newlyUnlocked,
            pendingCelebrations = newlyUnlocked.filter { !it.notified },
        )
    }

    // MARK: - Rule evaluators

    private fun evaluateRule(
        def: AchievementCatalog.Definition,
        input: EvaluationInput,
        metricsByDay: Map<LocalDate, DailyMetric>,
        sortedDays: List<LocalDate>,
        sleepMinByDay: Map<LocalDate, Double>,
        overnightSleeps: List<SleepSession>,
        workouts: List<WorkoutRow>,
        mindSessions: List<MindSessionRow>,
        goals: List<GoalRow>,
        goalsById: Map<String, GoalRow>,
        goalPeriods: List<GoalPeriodRow>,
        zoneId: ZoneId,
    ): RuleOutcome = when (def.rule) {
        AchievementCatalog.RuleKind.STEPS_SINGLE_DAY -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (day in sortedDays) {
                val steps = metricsByDay[day]?.steps ?: continue
                if (steps <= 0) continue
                val v = steps.toDouble()
                if (best == null || v > best) best = v
                if (crossedAt == null && v >= def.threshold) crossedAt = dayEndEpoch(day, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.STEPS_TOTAL -> {
            var total = 0.0
            var hasAny = false
            var crossedAt: Long? = null
            for (day in sortedDays) {
                val steps = metricsByDay[day]?.steps ?: continue
                if (steps <= 0) continue
                hasAny = true
                total += steps.toDouble()
                if (crossedAt == null && total >= def.threshold) crossedAt = dayEndEpoch(day, zoneId)
            }
            RuleOutcome(if (hasAny) total else null, crossedAt)
        }

        AchievementCatalog.RuleKind.STEPS_STREAK_DAYS -> {
            val qualifyingDays = sortedDays.filter { (metricsByDay[it]?.steps ?: 0) >= STEP_STREAK_DAILY_THRESHOLD }
            evaluateLongestStreak(qualifyingDays, def.threshold, zoneId)
        }

        AchievementCatalog.RuleKind.WORKOUTS_TOTAL -> {
            if (workouts.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val thresholdIdx = def.threshold.roundToInt() - 1
                val crossedAt = workouts.getOrNull(thresholdIdx)?.endTs
                RuleOutcome(workouts.size.toDouble(), crossedAt)
            }
        }

        AchievementCatalog.RuleKind.WORKOUT_LONGEST_MIN -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (w in workouts) {
                val durMin = workoutDurationMinutes(w) ?: continue
                if (best == null || durMin > best) best = durMin
                if (crossedAt == null && durMin >= def.threshold) crossedAt = w.endTs
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.RUN_LONGEST_KM -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (w in workouts) {
                if (!isRunSport(w.sport)) continue
                val km = (w.distanceM ?: continue) / 1000.0
                if (km <= 0.0) continue
                if (best == null || km > best) best = km
                if (crossedAt == null && km >= def.threshold) crossedAt = w.endTs
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.SLEEP_7H_TOTAL_NIGHTS -> {
            val qualifying = sleepMinByDay.entries
                .filter { it.value >= SLEEP_7H_MINUTES }
                .map { it.key }
                .sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.SLEEP_7H_STREAK_NIGHTS -> {
            val qualifying = sleepMinByDay.entries
                .filter { it.value >= SLEEP_7H_MINUTES }
                .map { it.key }
                .sorted()
            evaluateLongestStreak(qualifying, def.threshold, zoneId)
        }

        AchievementCatalog.RuleKind.REST_85_TOTAL_NIGHTS -> {
            val qualifying = sortedDays.filter { (metricsByDay[it]?.efficiency ?: -1.0) >= REST_STRONG_THRESHOLD }
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.REST_90_SINGLE_NIGHT -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (day in sortedDays) {
                val eff = metricsByDay[day]?.efficiency ?: continue
                if (eff <= 0.0) continue
                if (best == null || eff > best) best = eff
                if (crossedAt == null && eff >= def.threshold) crossedAt = dayEndEpoch(day, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.DEEP_SLEEP_SINGLE_NIGHT_MIN -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (day in sortedDays) {
                val deep = metricsByDay[day]?.deepMin ?: continue
                if (deep <= 0.0) continue
                if (best == null || deep > best) best = deep
                if (crossedAt == null && deep >= def.threshold) crossedAt = dayEndEpoch(day, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.CHARGE_80_TOTAL_DAYS -> {
            val qualifying = sortedDays.filter { (metricsByDay[it]?.recovery ?: -1.0) >= CHARGE_HIGH_THRESHOLD }
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.CHARGE_80_STREAK_DAYS -> {
            val qualifying = sortedDays.filter { (metricsByDay[it]?.recovery ?: -1.0) >= CHARGE_HIGH_THRESHOLD }
            evaluateLongestStreak(qualifying, def.threshold, zoneId)
        }

        AchievementCatalog.RuleKind.CHARGE_BOUNCE_BACK -> {
            var bestJump: Double? = null
            var crossedAt: Long? = null
            for (i in 1 until sortedDays.size) {
                val prevDay = sortedDays[i - 1]
                val currDay = sortedDays[i]
                if (ChronoUnit.DAYS.between(prevDay, currDay) != 1L) continue
                val prevRec = metricsByDay[prevDay]?.recovery ?: continue
                val currRec = metricsByDay[currDay]?.recovery ?: continue
                if (prevRec < CHARGE_LOW_THRESHOLD) {
                    val delta = currRec - prevRec
                    if (delta > 0.0) {
                        if (bestJump == null || delta > bestJump) bestJump = delta
                        if (crossedAt == null && delta >= def.threshold) crossedAt = dayEndEpoch(currDay, zoneId)
                    }
                }
            }
            RuleOutcome(bestJump, crossedAt)
        }

        AchievementCatalog.RuleKind.DAYS_WITH_DATA_TOTAL -> {
            val validDays = sortedDays.filter { hasMeaningfulDailyData(metricsByDay[it]!!) }
            if (validDays.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(validDays.size.toDouble(), validDays.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.EFFORT_70_TOTAL_DAYS -> {
            val qualifying = sortedDays.filter { (metricsByDay[it]?.strain ?: -1.0) >= EFFORT_HIGH_THRESHOLD }
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.EARLY_BIRD_WORKOUTS -> {
            val early = workouts.filter { w ->
                Instant.ofEpochSecond(w.startTs).atZone(zoneId).hour < EARLY_BIRD_HOUR_EXCLUSIVE
            }
            if (early.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(early.size.toDouble(), early.getOrNull(idx)?.endTs)
            }
        }

        AchievementCatalog.RuleKind.FIRST_NIGHT_TRACKED -> {
            val firstSleepTs = overnightSleeps.firstOrNull()?.endTs
            val firstDailySleepDay = sleepMinByDay.keys.minOrNull()
            val count = max(overnightSleeps.size, sleepMinByDay.size)
            if (count <= 0) {
                RuleOutcome(null, null)
            } else {
                val ts = firstSleepTs ?: firstDailySleepDay?.let { dayEndEpoch(it, zoneId) }
                RuleOutcome(count.toDouble(), ts)
            }
        }

        AchievementCatalog.RuleKind.FIRST_WORKOUT -> {
            if (workouts.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                RuleOutcome(workouts.size.toDouble(), workouts.first().endTs)
            }
        }

        AchievementCatalog.RuleKind.MINDFUL_SESSIONS_TOTAL -> {
            if (mindSessions.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(mindSessions.size.toDouble(), mindSessions.getOrNull(idx)?.endedAt)
            }
        }

        AchievementCatalog.RuleKind.MINDFUL_MINUTES_TOTAL -> {
            if (mindSessions.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                var totalMin = 0.0
                var crossedAt: Long? = null
                for (m in mindSessions) {
                    totalMin += m.durationSec / 60.0
                    if (crossedAt == null && totalMin >= def.threshold) crossedAt = m.endedAt
                }
                RuleOutcome(totalMin, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.MINDFUL_LONGEST_SESSION_MIN -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (m in mindSessions) {
                val min = m.durationSec / 60.0
                if (best == null || min > best) best = min
                if (crossedAt == null && min >= def.threshold) crossedAt = m.endedAt
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.BREATHE_SESSIONS_TOTAL -> {
            val breathe = mindSessions.filter {
                it.kind == MindSessionRow.KIND_BREATHE ||
                    it.kind == MindSessionRow.KIND_RIDGE_BREATH ||
                    it.source == MindSessionRow.SOURCE_BREATHE
            }
            if (breathe.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(breathe.size.toDouble(), breathe.getOrNull(idx)?.endedAt)
            }
        }

        AchievementCatalog.RuleKind.FIRST_GOAL_SET -> {
            if (goals.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val first = goals.minByOrNull { it.createdAt }
                RuleOutcome(goals.size.toDouble(), first?.createdAt)
            }
        }

        AchievementCatalog.RuleKind.WEEKLY_GOALS_REACHED -> {
            val metWeekly = goalPeriods
                .filter { p -> p.met && p.value != null && goalsById[p.goalId]?.kind == GoalRow.KIND_WEEKLY }
                .sortedBy { it.periodEnd }
            if (metWeekly.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                val crossed = metWeekly.getOrNull(idx)?.let { parseLocalDate(it.periodEnd)?.let { d -> dayEndEpoch(d, zoneId) } ?: it.updatedAt }
                RuleOutcome(metWeekly.size.toDouble(), crossed)
            }
        }

        AchievementCatalog.RuleKind.MONTHLY_GOALS_REACHED -> {
            val metMonthly = goalPeriods
                .filter { p -> p.met && p.value != null && goalsById[p.goalId]?.kind == GoalRow.KIND_MONTHLY }
                .sortedBy { it.periodEnd }
            if (metMonthly.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                val crossed = metMonthly.getOrNull(idx)?.let { parseLocalDate(it.periodEnd)?.let { d -> dayEndEpoch(d, zoneId) } ?: it.updatedAt }
                RuleOutcome(metMonthly.size.toDouble(), crossed)
            }
        }

        AchievementCatalog.RuleKind.LONG_TERM_GOALS_REACHED -> {
            val completedIds = linkedSetOf<String>()
            val completionTimes = mutableListOf<Long>()
            for (g in goals) {
                if (g.kind == GoalRow.KIND_LONG && g.status == GoalRow.STATUS_COMPLETED) {
                    if (completedIds.add(g.id)) completionTimes.add(g.updatedAt)
                }
            }
            for (p in goalPeriods) {
                val g = goalsById[p.goalId] ?: continue
                if (g.kind == GoalRow.KIND_LONG && p.met && p.value != null) {
                    if (completedIds.add(g.id)) completionTimes.add(p.updatedAt)
                }
            }
            if (completedIds.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                completionTimes.sort()
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(completedIds.size.toDouble(), completionTimes.getOrNull(idx))
            }
        }

        // ── Additional Rest rules ──
        AchievementCatalog.RuleKind.STEADY_BEDTIME_STREAK -> {
            if (overnightSleeps.size < 2) {
                RuleOutcome(null, null)
            } else {
                var best = 1
                var run = 1
                var crossedAt: Long? = null
                for (i in 1 until overnightSleeps.size) {
                    val prev = overnightSleeps[i - 1]
                    val curr = overnightSleeps[i]
                    val prevZ = prev.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zoneId
                    val currZ = curr.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zoneId
                    val prevDt = Instant.ofEpochSecond(prev.effectiveStartTs).atZone(prevZ)
                    val currDt = Instant.ofEpochSecond(curr.effectiveStartTs).atZone(currZ)
                    val dayGap = ChronoUnit.DAYS.between(
                        Instant.ofEpochSecond(prev.endTs).atZone(prevZ).toLocalDate(),
                        Instant.ofEpochSecond(curr.endTs).atZone(currZ).toLocalDate(),
                    )
                    val diffMin = circularMinuteDiff(
                        prevDt.hour * 60 + prevDt.minute,
                        currDt.hour * 60 + currDt.minute,
                    )
                    if (dayGap == 1L && diffMin <= 45) {
                        run++
                    } else if (dayGap >= 1L) {
                        run = 1
                    }
                    if (run > best) best = run
                    if (crossedAt == null && run.toDouble() >= def.threshold) crossedAt = curr.endTs
                }
                RuleOutcome(best.toDouble(), crossedAt)
            }
        }

        AchievementCatalog.RuleKind.NIGHTS_TRACKED_TOTAL -> {
            val nights = sleepMinByDay.keys.sorted()
            if (nights.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(nights.size.toDouble(), nights.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.SLEEP_DEBT_CLEARED -> {
            val days = sleepMinByDay.keys.sorted()
            var sawShort = false
            var clearedAt: Long? = null
            for (d in days) {
                val min = sleepMinByDay[d] ?: continue
                if (min < 390.0) {
                    sawShort = true
                } else if (sawShort && min >= 480.0) {
                    clearedAt = dayEndEpoch(d, zoneId)
                    break
                }
            }
            if (clearedAt != null) RuleOutcome(1.0, clearedAt) else RuleOutcome(null, null)
        }

        // ── Additional Effort rules ──
        AchievementCatalog.RuleKind.ACTIVE_MINUTES_SINGLE_DAY -> {
            val byDay = workouts.groupBy { Instant.ofEpochSecond(it.startTs).atZone(zoneId).toLocalDate() }
            var best: Double? = null
            var crossedAt: Long? = null
            for (d in byDay.keys.sorted()) {
                val totalMin = byDay[d]!!.sumOf { workoutDurationMinutes(it) ?: 0.0 }
                if (totalMin <= 0.0) continue
                if (best == null || totalMin > best) best = totalMin
                if (crossedAt == null && totalMin >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.ACTIVE_MINUTES_SINGLE_WEEK -> {
            val byWeek = workouts.groupBy {
                Instant.ofEpochSecond(it.startTs).atZone(zoneId).toLocalDate()
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            }
            var best: Double? = null
            var crossedAt: Long? = null
            for (w in byWeek.keys.sorted()) {
                val totalMin = byWeek[w]!!.sumOf { workoutDurationMinutes(it) ?: 0.0 }
                if (totalMin <= 0.0) continue
                if (best == null || totalMin > best) best = totalMin
                if (crossedAt == null && totalMin >= def.threshold) crossedAt = dayEndEpoch(w.plusDays(6), zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.WEEKS_150_ACTIVE_MIN -> {
            val byWeek = workouts.groupBy {
                Instant.ofEpochSecond(it.startTs).atZone(zoneId).toLocalDate()
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            }
            val qualifying = byWeek.entries
                .filter { e -> e.value.sumOf { workoutDurationMinutes(it) ?: 0.0 } >= 150.0 }
                .map { it.key }
                .sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it.plusDays(6), zoneId) })
            }
        }

        AchievementCatalog.RuleKind.HARD_ZONES_HOURS_TOTAL -> {
            var totalHours = 0.0
            var hasAny = false
            var crossedAt: Long? = null
            for (w in workouts) {
                val durMin = workoutDurationMinutes(w) ?: continue
                val z45Frac = parseHardZonesFraction(w.zonesJSON) ?: continue
                if (z45Frac <= 0.0) continue
                hasAny = true
                totalHours += (durMin * z45Frac) / 60.0
                if (crossedAt == null && totalHours >= def.threshold) crossedAt = w.endTs
            }
            RuleOutcome(if (hasAny) totalHours else null, crossedAt)
        }

        AchievementCatalog.RuleKind.ACTIVE_KCAL_SINGLE_DAY -> {
            val workoutKcalByDay = workouts
                .filter { (it.energyKcal ?: 0.0) > 0.0 }
                .groupBy { Instant.ofEpochSecond(it.startTs).atZone(zoneId).toLocalDate() }
                .mapValues { e -> e.value.sumOf { it.energyKcal ?: 0.0 } }
            val allDays = (sortedDays + workoutKcalByDay.keys).distinct().sorted()
            var best: Double? = null
            var crossedAt: Long? = null
            for (d in allDays) {
                val kcal = maxNullable(
                    metricsByDay[d]?.activeKcalEst?.takeIf { it > 0.0 },
                    workoutKcalByDay[d]?.takeIf { it > 0.0 },
                ) ?: continue
                if (best == null || kcal > best) best = kcal
                if (crossedAt == null && kcal >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        // ── Additional Charge rules ──
        AchievementCatalog.RuleKind.CHARGE_PEAK_SINGLE_DAY -> {
            var best: Double? = null
            var crossedAt: Long? = null
            for (d in sortedDays) {
                val rec = metricsByDay[d]?.recovery ?: continue
                if (rec <= 0.0) continue
                if (best == null || rec > best) best = rec
                if (crossedAt == null && rec >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        // ── Heart rules ──
        AchievementCatalog.RuleKind.RHR_BELOW_BASELINE_BPM -> {
            val rhrs = sortedDays.mapNotNull { d -> metricsByDay[d]?.restingHr?.takeIf { it > 0 }?.let { d to it.toDouble() } }
            if (rhrs.size < 7) {
                RuleOutcome(null, null)
            } else {
                val baseline = median(rhrs.map { it.second })
                var bestDrop: Double? = null
                var crossedAt: Long? = null
                for ((d, v) in rhrs) {
                    val drop = baseline - v
                    if (drop > 0.0) {
                        if (bestDrop == null || drop > bestDrop) bestDrop = drop
                        if (crossedAt == null && drop >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
                    }
                }
                RuleOutcome(bestDrop, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.HRV_ABOVE_BASELINE_PCT -> {
            val hrvs = sortedDays.mapNotNull { d -> metricsByDay[d]?.avgHrv?.takeIf { it > 0.0 }?.let { d to it } }
            if (hrvs.size < 7) {
                RuleOutcome(null, null)
            } else {
                val baseline = median(hrvs.map { it.second })
                if (baseline <= 0.0) {
                    RuleOutcome(null, null)
                } else {
                    var bestGainPct: Double? = null
                    var crossedAt: Long? = null
                    for ((d, v) in hrvs) {
                        val pct = ((v - baseline) / baseline) * 100.0
                        if (pct > 0.0) {
                            if (bestGainPct == null || pct > bestGainPct) bestGainPct = pct
                            if (crossedAt == null && pct >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
                        }
                    }
                    RuleOutcome(bestGainPct, crossedAt)
                }
            }
        }

        AchievementCatalog.RuleKind.HEART_DATA_HOURS_TOTAL -> {
            val explicitHours = input.heartDataHours?.takeIf { it > 0.0 }
            val heartDays = sortedDays.filter {
                val m = metricsByDay[it]
                (m?.restingHr ?: 0) > 0 || (m?.avgHrv ?: 0.0) > 0.0
            }
            val estHours = explicitHours ?: if (heartDays.isEmpty()) null else heartDays.size * 24.0
            if (estHours == null) {
                RuleOutcome(null, null)
            } else {
                val neededDays = ((def.threshold + 23.0) / 24.0).toInt().coerceAtLeast(1) - 1
                val crossed = heartDays.getOrNull(neededDays)?.let { dayEndEpoch(it, zoneId) }
                RuleOutcome(estHours, crossed)
            }
        }

        AchievementCatalog.RuleKind.RHR_PERSONAL_LOW -> {
            val rhrs = sortedDays.mapNotNull { d -> metricsByDay[d]?.restingHr?.takeIf { it > 0 }?.let { d to it } }
            if (rhrs.size < 7) {
                RuleOutcome(null, null)
            } else {
                var runningMin = rhrs.take(6).minOf { it.second }
                var beatAt: Long? = null
                for (i in 6 until rhrs.size) {
                    if (rhrs[i].second < runningMin) {
                        runningMin = rhrs[i].second
                        if (beatAt == null) beatAt = dayEndEpoch(rhrs[i].first, zoneId)
                    }
                }
                if (beatAt != null) RuleOutcome(1.0, beatAt) else RuleOutcome(null, null)
            }
        }

        AchievementCatalog.RuleKind.HRV_PERSONAL_HIGH -> {
            val hrvs = sortedDays.mapNotNull { d -> metricsByDay[d]?.avgHrv?.takeIf { it > 0.0 }?.let { d to it } }
            if (hrvs.size < 7) {
                RuleOutcome(null, null)
            } else {
                var runningMax = hrvs.take(6).maxOf { it.second }
                var beatAt: Long? = null
                for (i in 6 until hrvs.size) {
                    if (hrvs[i].second > runningMax) {
                        runningMax = hrvs[i].second
                        if (beatAt == null) beatAt = dayEndEpoch(hrvs[i].first, zoneId)
                    }
                }
                if (beatAt != null) RuleOutcome(1.0, beatAt) else RuleOutcome(null, null)
            }
        }

        // ── Stress & breathing rules ──
        AchievementCatalog.RuleKind.CALM_DAYS_TOTAL -> {
            val calmDays = sortedDays.filter { d ->
                val m = metricsByDay[d]
                val rec = m?.recovery ?: return@filter false
                val st = m.strain ?: 0.0
                rec >= 70.0 && st < 55.0
            }
            if (calmDays.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(calmDays.size.toDouble(), calmDays.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.BREATHE_CALMED_DOWN_TOTAL -> {
            val calmed = mindSessions.filter {
                (it.kind == MindSessionRow.KIND_BREATHE ||
                    it.kind == MindSessionRow.KIND_RIDGE_BREATH ||
                    it.source == MindSessionRow.SOURCE_BREATHE) &&
                    it.durationSec >= 180
            }
            if (calmed.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(calmed.size.toDouble(), calmed.getOrNull(idx)?.endedAt)
            }
        }

        // ── Additional Mindfulness rules ──
        AchievementCatalog.RuleKind.MINDFUL_DAYS_IN_MONTH -> {
            val byMonth = mindSessions
                .map { Instant.ofEpochSecond(it.startedAt).atZone(zoneId).toLocalDate() }
                .distinct()
                .groupBy { YearMonth.from(it) }
            var best: Double? = null
            var crossedAt: Long? = null
            for (ym in byMonth.keys.sorted()) {
                val days = byMonth[ym]!!.sorted()
                val cnt = days.size.toDouble()
                if (best == null || cnt > best) best = cnt
                if (crossedAt == null && cnt >= def.threshold) {
                    val idx = def.threshold.roundToInt() - 1
                    crossedAt = days.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) }
                }
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.MINDFUL_RHYTHM_WEEKS -> {
            val byWeek = mindSessions
                .map { Instant.ofEpochSecond(it.startedAt).atZone(zoneId).toLocalDate() }
                .distinct()
                .groupBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            val qualifying = byWeek.entries.filter { it.value.size >= 3 }.map { it.key }.sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it.plusDays(6), zoneId) })
            }
        }

        AchievementCatalog.RuleKind.MINDFUL_SUNRISE_SESSIONS -> {
            val sunrise = mindSessions.filter { Instant.ofEpochSecond(it.startedAt).atZone(zoneId).hour < 9 }
            if (sunrise.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(sunrise.size.toDouble(), sunrise.getOrNull(idx)?.endedAt)
            }
        }

        AchievementCatalog.RuleKind.MINDFUL_WINDDOWN_SESSIONS -> {
            val winddown = mindSessions.filter { Instant.ofEpochSecond(it.startedAt).atZone(zoneId).hour >= 20 }
            if (winddown.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(winddown.size.toDouble(), winddown.getOrNull(idx)?.endedAt)
            }
        }

        // ── Hydration rules ──
        AchievementCatalog.RuleKind.HYDRATION_GOAL_DAYS_TOTAL -> {
            val goalMl = input.hydrationGoalMl.coerceAtLeast(500.0)
            val qualifying = input.hydrationMlByDay.entries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v >= goalMl } }
                .sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.HYDRATION_GOAL_STREAK_DAYS -> {
            val goalMl = input.hydrationGoalMl.coerceAtLeast(500.0)
            val qualifying = input.hydrationMlByDay.entries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v >= goalMl } }
                .sorted()
            evaluateLongestStreak(qualifying, def.threshold, zoneId)
        }

        AchievementCatalog.RuleKind.HYDRATION_LITRES_TOTAL -> {
            val entries = input.hydrationMlByDay.entries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 }?.let { it to v } }
                .sortedBy { it.first }
            if (entries.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                var totalL = 0.0
                var crossedAt: Long? = null
                for ((d, ml) in entries) {
                    totalL += ml / 1000.0
                    if (crossedAt == null && totalL >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
                }
                RuleOutcome(totalL, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.HYDRATION_HEAT_DAYS_TOTAL -> {
            val goalMl = input.hydrationGoalMl.coerceAtLeast(500.0)
            val qualifying = input.hydrationMlByDay.entries
                .mapNotNull { (k, v) ->
                    val d = parseLocalDate(k) ?: return@mapNotNull null
                    if (v < goalMl) return@mapNotNull null
                    val m = metricsByDay[d]
                    val highEffort = (m?.strain ?: 0.0) >= 65.0 || (m?.activeKcalEst ?: 0.0) >= 600.0
                    if (highEffort) d else null
                }
                .sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        // ── Food and energy rules ──
        AchievementCatalog.RuleKind.FOOD_DAYS_LOGGED_TOTAL -> {
            val days = input.foodDays
                .filter { it.mealCount > 0 || it.energyKcal > 0.0 }
                .mapNotNull { parseLocalDate(it.day) }
                .distinct()
                .sorted()
            if (days.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(days.size.toDouble(), days.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.FOOD_MEALS_LOGGED_TOTAL -> {
            val sortedEntries = input.foodEntries.sortedBy { it.startTs }
            val count = if (sortedEntries.isNotEmpty()) {
                sortedEntries.size
            } else {
                input.foodDays.sumOf { it.mealCount.coerceAtLeast(0) }
            }
            if (count <= 0) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                val crossed = sortedEntries.getOrNull(idx)?.endTs
                RuleOutcome(count.toDouble(), crossed)
            }
        }

        AchievementCatalog.RuleKind.FOOD_LOGGING_WEEKS -> {
            val byWeek = input.foodDays
                .filter { it.mealCount > 0 || it.energyKcal > 0.0 }
                .mapNotNull { parseLocalDate(it.day) }
                .distinct()
                .groupBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            val qualifying = byWeek.entries.filter { it.value.size >= 5 }.map { it.key }.sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it.plusDays(6), zoneId) })
            }
        }

        AchievementCatalog.RuleKind.FOOD_PROTEIN_GOAL_DAYS -> {
            val qualifying = input.foodDays
                .filter { it.proteinG >= 100.0 }
                .mapNotNull { parseLocalDate(it.day) }
                .distinct()
                .sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.CAFFEINE_WITHIN_LIMIT_DAYS -> {
            val foodCafDays = input.foodDays
                .filter { (it.mealCount > 0 || it.caffeineMg > 0.0) && it.caffeineMg <= 400.0 }
                .mapNotNull { parseLocalDate(it.day) }
            val journalCafDays = input.journalEntries
                .filter { it.question.contains("caffeine", ignoreCase = true) && (it.numericValue ?: 0.0) <= 400.0 }
                .mapNotNull { parseLocalDate(it.day) }
            val qualifying = (foodCafDays + journalCafDays).distinct().sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        // ── Strength and muscle rules ──
        AchievementCatalog.RuleKind.STRENGTH_SESSIONS_TOTAL -> {
            val sessionTimes = buildList {
                input.liftSessions.forEach { add(it.endTs ?: it.startTs) }
                val liftStartSet = input.liftSessions.map { it.startTs }.toHashSet()
                workouts.filter { isStrengthSport(it.sport) && it.startTs !in liftStartSet }
                    .forEach { add(it.endTs) }
            }.sorted()
            if (sessionTimes.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(sessionTimes.size.toDouble(), sessionTimes.getOrNull(idx))
            }
        }

        AchievementCatalog.RuleKind.STRENGTH_PRS_TOTAL -> {
            val workingSets = input.liftSets
                .filter { !it.isWarmup && (it.weightKg ?: 0.0) > 0.0 && (it.reps ?: 0) > 0 }
                .sortedBy { it.startTs ?: 0L }
            val maxByExercise = HashMap<String, Double>()
            val prTimes = mutableListOf<Long>()
            for (s in workingSets) {
                val key = s.exercise.trim().lowercase(Locale.ENGLISH)
                val w = s.weightKg ?: continue
                val prev = maxByExercise[key]
                if (prev == null) {
                    maxByExercise[key] = w
                } else if (w > prev) {
                    maxByExercise[key] = w
                    prTimes.add(s.endTs ?: s.startTs ?: 0L)
                }
            }
            if (prTimes.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(prTimes.size.toDouble(), prTimes.getOrNull(idx)?.takeIf { it > 0L })
            }
        }

        AchievementCatalog.RuleKind.STRENGTH_TONNES_TOTAL -> {
            val workingSets = input.liftSets
                .filter { !it.isWarmup && (it.weightKg ?: 0.0) > 0.0 && (it.reps ?: 0) > 0 }
                .sortedBy { it.startTs ?: 0L }
            if (workingSets.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                var tonnes = 0.0
                var crossedAt: Long? = null
                for (s in workingSets) {
                    tonnes += ((s.weightKg ?: 0.0) * (s.reps ?: 0)) / 1000.0
                    if (crossedAt == null && tonnes >= def.threshold) crossedAt = s.endTs ?: s.startTs
                }
                RuleOutcome(tonnes, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.STRENGTH_ALL_OVER_WEEKS -> {
            val sessionStartById = input.liftSessions.associate { it.id to it.startTs }
            val byWeek = input.liftSets
                .filter { !it.isWarmup && !it.primaryMuscle.isNullOrBlank() }
                .mapNotNull { s ->
                    val ts = s.startTs ?: sessionStartById[s.sessionId] ?: return@mapNotNull null
                    val week = Instant.ofEpochSecond(ts).atZone(zoneId).toLocalDate()
                        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    week to s.primaryMuscle!!.lowercase(Locale.ENGLISH)
                }
                .groupBy({ it.first }, { it.second })
            val qualifying = byWeek.entries.filter { it.value.toSet().size >= 4 }.map { it.key }.sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it.plusDays(6), zoneId) })
            }
        }

        AchievementCatalog.RuleKind.STRENGTH_LEG_WEEKS -> {
            val sessionStartById = input.liftSessions.associate { it.id to it.startTs }
            val legTokens = setOf("quad", "hamstring", "glute", "calf", "calves", "leg", "adductor", "abductor")
            val qualifying = input.liftSets
                .filter { !it.isWarmup }
                .mapNotNull { s ->
                    val muscle = (s.primaryMuscle ?: "") + " " + (s.secondaryMuscles ?: "")
                    if (legTokens.none { muscle.contains(it, ignoreCase = true) }) return@mapNotNull null
                    val ts = s.startTs ?: sessionStartById[s.sessionId] ?: return@mapNotNull null
                    Instant.ofEpochSecond(ts).atZone(zoneId).toLocalDate()
                        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                }
                .distinct()
                .sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it.plusDays(6), zoneId) })
            }
        }

        // ── Running and distance rules ──
        AchievementCatalog.RuleKind.RUN_DISTANCE_TOTAL_KM -> {
            var totalKm = 0.0
            var hasAny = false
            var crossedAt: Long? = null
            for (w in workouts) {
                if (!isRunSport(w.sport)) continue
                val km = (w.distanceM ?: continue) / 1000.0
                if (km <= 0.0) continue
                hasAny = true
                totalKm += km
                if (crossedAt == null && totalKm >= def.threshold) crossedAt = w.endTs
            }
            RuleOutcome(if (hasAny) totalKm else null, crossedAt)
        }

        AchievementCatalog.RuleKind.RUNS_TOTAL -> {
            val runs = workouts.filter { isRunSport(it.sport) }
            if (runs.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(runs.size.toDouble(), runs.getOrNull(idx)?.endTs)
            }
        }

        AchievementCatalog.RuleKind.CLIMB_TOTAL_M -> {
            val entries = input.climbMByDay.entries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 }?.let { it to v } }
                .sortedBy { it.first }
            if (entries.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                var total = 0.0
                var crossedAt: Long? = null
                for ((d, m) in entries) {
                    total += m
                    if (crossedAt == null && total >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
                }
                RuleOutcome(total, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.CLIMB_SINGLE_DAY_M -> {
            var best: Double? = null
            var crossedAt: Long? = null
            val entries = input.climbMByDay.entries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 }?.let { it to v } }
                .sortedBy { it.first }
            for ((d, m) in entries) {
                if (best == null || m > best) best = m
                if (crossedAt == null && m >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
            }
            RuleOutcome(best, crossedAt)
        }

        AchievementCatalog.RuleKind.CYCLING_DISTANCE_TOTAL_KM -> {
            var totalKm = 0.0
            var hasAny = false
            var crossedAt: Long? = null
            for (w in workouts) {
                if (!isBikeSport(w.sport)) continue
                val km = (w.distanceM ?: continue) / 1000.0
                if (km <= 0.0) continue
                hasAny = true
                totalKm += km
                if (crossedAt == null && totalKm >= def.threshold) crossedAt = w.endTs
            }
            RuleOutcome(if (hasAny) totalKm else null, crossedAt)
        }

        AchievementCatalog.RuleKind.SWIM_DISTANCE_TOTAL_KM -> {
            var totalKm = 0.0
            var hasAny = false
            var crossedAt: Long? = null
            for (w in workouts) {
                if (!isSwimSport(w.sport)) continue
                val km = (w.distanceM ?: continue) / 1000.0
                if (km <= 0.0) continue
                hasAny = true
                totalKm += km
                if (crossedAt == null && totalKm >= def.threshold) crossedAt = w.endTs
            }
            RuleOutcome(if (hasAny) totalKm else null, crossedAt)
        }

        // ── Body age rules ──
        AchievementCatalog.RuleKind.BODY_AGE_YOUNGER_THAN_START -> {
            val series = input.bodyAgeSeries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 }?.let { it to v } }
                .sortedBy { it.first }
            if (series.size < 2) {
                RuleOutcome(null, null)
            } else {
                val startAge = series.first().second
                var bestDrop: Double? = null
                var crossedAt: Long? = null
                for ((d, age) in series.drop(1)) {
                    val drop = startAge - age
                    if (drop > 0.0) {
                        if (bestDrop == null || drop > bestDrop) bestDrop = drop
                        if (crossedAt == null && drop >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
                    }
                }
                RuleOutcome(bestDrop, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.BODY_AGE_PLAN_WEEKS -> {
            val bodyAgeParentIds = goals
                .filter { it.kind == GoalRow.KIND_LONG && it.metricKey == GoalEngine.METRIC_BODY_AGE }
                .map { it.id }
                .toHashSet()
            val planChildIds = goals.filter { it.parentGoalId in bodyAgeParentIds }.map { it.id }.toHashSet()
            val metWeeks = goalPeriods
                .filter { p -> p.met && p.value != null && p.goalId in planChildIds }
                .mapNotNull { parseLocalDate(it.periodEnd) }
                .distinct()
                .sorted()
            if (metWeeks.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(metWeeks.size.toDouble(), metWeeks.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.BODY_AGE_CHECKINS -> {
            val months = input.bodyAgeSeries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 } }
                .groupBy { YearMonth.from(it) }
                .entries
                .sortedBy { it.key }
            if (months.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(months.size.toDouble(), months.getOrNull(idx)?.value?.minOrNull()?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.VO2_MAX_GAIN -> {
            val series = input.vo2MaxSeries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 }?.let { it to v } }
                .sortedBy { it.first }
            if (series.size < 2) {
                RuleOutcome(null, null)
            } else {
                val startVo2 = series.first().second
                var bestGain: Double? = null
                var crossedAt: Long? = null
                for ((d, vo2) in series.drop(1)) {
                    val gain = vo2 - startVo2
                    if (gain > 0.0) {
                        if (bestGain == null || gain > bestGain) bestGain = gain
                        if (crossedAt == null && gain >= def.threshold) crossedAt = dayEndEpoch(d, zoneId)
                    }
                }
                RuleOutcome(bestGain, crossedAt)
            }
        }

        AchievementCatalog.RuleKind.BODY_AGE_FOUND -> {
            val first = input.bodyAgeSeries
                .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 } }
                .minOrNull()
            if (first == null) RuleOutcome(null, null) else RuleOutcome(1.0, dayEndEpoch(first, zoneId))
        }

        AchievementCatalog.RuleKind.BODY_AGE_YOUNGER_THAN_CALENDAR -> {
            val calAge = input.calendarAgeYears
            if (calAge == null || calAge <= 0.0) {
                RuleOutcome(null, null)
            } else {
                val firstYounger = input.bodyAgeSeries
                    .mapNotNull { (k, v) -> parseLocalDate(k)?.takeIf { v > 0.0 && v < calAge } }
                    .minOrNull()
                if (firstYounger != null) RuleOutcome(1.0, dayEndEpoch(firstYounger, zoneId)) else RuleOutcome(null, null)
            }
        }

        // ── Consistency and data rules ──
        AchievementCatalog.RuleKind.DAYS_WORN_STREAK -> {
            val validDays = sortedDays.filter { hasMeaningfulDailyData(metricsByDay[it]!!) }
            evaluateLongestStreak(validDays, def.threshold, zoneId)
        }

        AchievementCatalog.RuleKind.TIME_ON_RIDGE_DAYS -> {
            val validDays = sortedDays.filter { hasMeaningfulDailyData(metricsByDay[it]!!) }
            val since = input.ridgeSinceDay
            if (since == null || validDays.isEmpty()) {
                // No install date, or nothing recorded yet: nothing honest to count.
                RuleOutcome(null, null)
            } else {
                val first = since
                // Until the last day Ridge has data for, so a long-unused install does not keep earning time.
                val last = maxOf(validDays.last(), since)
                val span = ChronoUnit.DAYS.between(first, last).toDouble()
                if (span <= 0.0) {
                    RuleOutcome(null, null)
                } else {
                    val crossed = if (span >= def.threshold) {
                        dayEndEpoch(first.plusDays(def.threshold.toLong()), zoneId)
                    } else {
                        null
                    }
                    RuleOutcome(span, crossed)
                }
            }
        }

        // ── Additional Goals & summits rules ──
        AchievementCatalog.RuleKind.PERFECT_WEEKS_TOTAL -> {
            val weeklyByPeriod = goalPeriods
                .filter { p -> p.value != null && goalsById[p.goalId]?.kind == GoalRow.KIND_WEEKLY }
                .groupBy { it.periodStart }
            val perfect = weeklyByPeriod.entries
                .filter { (_, list) -> list.isNotEmpty() && list.all { it.met } }
                .mapNotNull { (_, list) -> parseLocalDate(list.first().periodEnd) }
                .sorted()
            if (perfect.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(perfect.size.toDouble(), perfect.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.PERFECT_MONTHS_TOTAL -> {
            val monthlyByPeriod = goalPeriods
                .filter { p -> p.value != null && goalsById[p.goalId]?.kind == GoalRow.KIND_MONTHLY }
                .groupBy { it.periodStart }
            val perfect = monthlyByPeriod.entries
                .filter { (_, list) -> list.isNotEmpty() && list.all { it.met } }
                .mapNotNull { (_, list) -> parseLocalDate(list.first().periodEnd) }
                .sorted()
            if (perfect.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(perfect.size.toDouble(), perfect.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.WEEKS_IN_REVIEW_TOTAL -> {
            val byWeek = sortedDays
                .filter { hasMeaningfulDailyData(metricsByDay[it]!!) }
                .groupBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            val qualifying = byWeek.entries.filter { it.value.size >= 5 }.map { it.key }.sorted()
            if (qualifying.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(qualifying.size.toDouble(), qualifying.getOrNull(idx)?.let { dayEndEpoch(it.plusDays(6), zoneId) })
            }
        }

        // ── Insights and journal rules ──
        AchievementCatalog.RuleKind.JOURNAL_ENTRIES_TOTAL -> {
            // RS-11c (B10): one per day journalled, however many questions were answered that day.
            val entries = input.journalEntries.mapNotNull { parseLocalDate(it.day) }.distinct().sorted()
            if (entries.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(entries.size.toDouble(), entries.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        AchievementCatalog.RuleKind.EXPERIMENTS_COMPLETED_TOTAL -> {
            if (input.experimentsCompletedCount <= 0) RuleOutcome(null, null)
            else RuleOutcome(input.experimentsCompletedCount.toDouble(), null)
        }

        AchievementCatalog.RuleKind.PATTERNS_FOUND_TOTAL -> {
            if (input.patternsFoundCount <= 0) RuleOutcome(null, null)
            else RuleOutcome(input.patternsFoundCount.toDouble(), null)
        }

        AchievementCatalog.RuleKind.SAGE_QUESTIONS_TOTAL -> {
            if (input.sageQuestionsCount <= 0) RuleOutcome(null, null)
            else RuleOutcome(input.sageQuestionsCount.toDouble(), null)
        }

        AchievementCatalog.RuleKind.LAB_RESULTS_TOTAL -> {
            if (input.labResultsCount <= 0) RuleOutcome(null, null)
            else RuleOutcome(input.labResultsCount.toDouble(), null)
        }

        AchievementCatalog.RuleKind.SUPPLEMENT_DAYS_TOTAL -> {
            val suppKeywords = listOf("supplement", "vitamin", "magnesium", "creatine", "omega", "zinc", "iron", "electrolyte", "melatonin", "ashwagandha")
            val days = input.journalEntries
                .filter { e -> e.answeredYes && suppKeywords.any { e.question.contains(it, ignoreCase = true) } }
                .mapNotNull { parseLocalDate(it.day) }
                .distinct()
                .sorted()
            if (days.isEmpty()) {
                RuleOutcome(null, null)
            } else {
                val idx = def.threshold.roundToInt() - 1
                RuleOutcome(days.size.toDouble(), days.getOrNull(idx)?.let { dayEndEpoch(it, zoneId) })
            }
        }

        // ── Firsts and special rules ──
        AchievementCatalog.RuleKind.ONBOARDING_COMPLETED -> {
            if (input.onboardingCompleted) RuleOutcome(1.0, null) else RuleOutcome(null, null)
        }

        AchievementCatalog.RuleKind.FIRST_SYNC -> {
            val hasData = sortedDays.any { hasMeaningfulDailyData(metricsByDay[it]!!) } ||
                overnightSleeps.isNotEmpty() ||
                workouts.isNotEmpty()
            if (!hasData) {
                RuleOutcome(null, null)
            } else {
                val ts = sortedDays.firstOrNull { hasMeaningfulDailyData(metricsByDay[it]!!) }
                    ?.let { dayEndEpoch(it, zoneId) }
                    ?: overnightSleeps.firstOrNull()?.endTs
                    ?: workouts.firstOrNull()?.endTs
                RuleOutcome(1.0, ts)
            }
        }

        AchievementCatalog.RuleKind.STRAP_CONNECTED -> {
            if (input.pairedDeviceCount > 0) RuleOutcome(input.pairedDeviceCount.toDouble(), null) else RuleOutcome(null, null)
        }

        AchievementCatalog.RuleKind.FIRST_BACKUP -> {
            if (input.backupCompleted) RuleOutcome(1.0, null) else RuleOutcome(null, null)
        }

        AchievementCatalog.RuleKind.PEER_CHECK_OPENED -> {
            if (input.peerCheckOpened) RuleOutcome(1.0, null) else RuleOutcome(null, null)
        }

        AchievementCatalog.RuleKind.NEW_YEAR_GOAL -> {
            val fromGoals = goals.firstOrNull { g ->
                val d = Instant.ofEpochSecond(g.createdAt).atZone(zoneId).toLocalDate()
                d.monthValue == 1 && d.dayOfMonth in 1..7
            }?.createdAt
            val fromPeriods = goalPeriods.firstOrNull { p ->
                if (!p.met || p.value == null) return@firstOrNull false
                val d = parseLocalDate(p.periodEnd) ?: return@firstOrNull false
                d.monthValue == 1 && d.dayOfMonth in 1..7
            }?.updatedAt
            val ts = fromGoals ?: fromPeriods
            if (ts != null) RuleOutcome(1.0, ts) else RuleOutcome(null, null)
        }

        AchievementCatalog.RuleKind.SOLSTICE_JUNE_WORKOUT -> {
            val match = workouts.firstOrNull { w ->
                val d = Instant.ofEpochSecond(w.startTs).atZone(zoneId).toLocalDate()
                d.monthValue == 6 && d.dayOfMonth == 21
            }
            if (match != null) RuleOutcome(1.0, match.endTs) else RuleOutcome(null, null)
        }

        AchievementCatalog.RuleKind.SOLSTICE_DEC_WORKOUT -> {
            val match = workouts.firstOrNull { w ->
                val d = Instant.ofEpochSecond(w.startTs).atZone(zoneId).toLocalDate()
                d.monthValue == 12 && d.dayOfMonth == 21
            }
            if (match != null) RuleOutcome(1.0, match.endTs) else RuleOutcome(null, null)
        }
    }

    // MARK: - Personal records, streaks & notable stats (`Achievements.dc.html`)

    /**
     * Compute the "Personal records" card rows (`Achievements.dc.html`):
     *  - Most workouts in a week
     *  - Most steps in a day
     *  - Longest run (formatted via [UnitFormat] per D2-02)
     *  - Longest run of goal weeks
     */
    fun computePersonalRecords(
        input: EvaluationInput,
        distanceUnit: UnitSystem = UnitSystem.METRIC,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<PersonalRecord> {
        val out = mutableListOf<PersonalRecord>()

        // 1. Most workouts in a week
        val validWorkouts = input.workouts.filter { it.endTs > it.startTs || (it.durationS ?: 0.0) > 0.0 }
        if (validWorkouts.isNotEmpty()) {
            val byWeek = validWorkouts.groupBy { w ->
                Instant.ofEpochSecond(w.startTs).atZone(zoneId).toLocalDate()
                    .with(TemporalAdjusters.previousOrSame(weekStart))
            }
            val bestWeek = byWeek.maxWithOrNull(compareBy<Map.Entry<LocalDate, List<WorkoutRow>>> { it.value.size }.thenBy { it.key })
            if (bestWeek != null && bestWeek.value.isNotEmpty()) {
                out.add(
                    PersonalRecord(
                        id = "pr_workouts_week",
                        name = "Most workouts in a week",
                        whenLabel = "w/c ${bestWeek.key.format(shortDateFormatter)}",
                        valueText = bestWeek.value.size.toString(),
                        rawValue = bestWeek.value.size.toDouble(),
                    ),
                )
            }
        }

        // 2. Most steps in a day
        val metricsByDay = deduplicateDailyMetrics(input.dailyMetrics)
        val bestStepsEntry = metricsByDay.entries
            .filter { (it.value.steps ?: 0) > 0 }
            .maxWithOrNull(compareBy<Map.Entry<LocalDate, DailyMetric>> { it.value.steps!! }.thenBy { it.key })
        if (bestStepsEntry != null) {
            val steps = bestStepsEntry.value.steps!!
            out.add(
                PersonalRecord(
                    id = "pr_steps_day",
                    name = "Most steps in a day",
                    whenLabel = bestStepsEntry.key.format(shortDateFormatter),
                    valueText = String.format(Locale.ENGLISH, "%,d", steps),
                    rawValue = steps.toDouble(),
                ),
            )
        }

        // 3. Longest run (Units.kt D2-02)
        val bestRun = validWorkouts
            .filter { isRunSport(it.sport) && (it.distanceM ?: 0.0) > 0.0 }
            .maxWithOrNull(compareBy<WorkoutRow> { it.distanceM!! }.thenBy { it.startTs })
        if (bestRun != null) {
            val km = bestRun.distanceM!! / 1000.0
            val runDate = Instant.ofEpochSecond(bestRun.startTs).atZone(zoneId).toLocalDate()
            out.add(
                PersonalRecord(
                    id = "pr_longest_run",
                    name = "Longest run",
                    whenLabel = runDate.format(shortDateFormatter),
                    valueText = UnitFormatter.distanceFromKilometers(km, distanceUnit),
                    rawValue = km,
                ),
            )
        }

        // 4. Longest run of goal weeks
        val weeklyGoalIds = input.goals.filter { it.kind == GoalRow.KIND_WEEKLY }.map { it.id }.toSet()
        val metWeekStarts = input.goalPeriods
            .filter { it.met && it.value != null && it.goalId in weeklyGoalIds }
            .mapNotNull { parseLocalDate(it.periodStart) }
            .distinct()
            .sorted()
        if (metWeekStarts.isNotEmpty()) {
            var bestStreak = 1
            var bestEndDate = metWeekStarts.first()
            var run = 1
            for (i in 1 until metWeekStarts.size) {
                val gapDays = ChronoUnit.DAYS.between(metWeekStarts[i - 1], metWeekStarts[i])
                if (gapDays == 7L) {
                    run++
                } else {
                    run = 1
                }
                if (run >= bestStreak) {
                    bestStreak = run
                    bestEndDate = metWeekStarts[i]
                }
            }
            val unitWord = if (bestStreak == 1) "week" else "weeks"
            out.add(
                PersonalRecord(
                    id = "pr_goal_weeks",
                    name = "Longest run of goal weeks",
                    whenLabel = bestEndDate.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)),
                    valueText = "$bestStreak $unitWord",
                    rawValue = bestStreak.toDouble(),
                ),
            )
        }

        return out
    }

    /**
     * Compute the 3-column "Streaks" triad (`Achievements.dc.html`):
     *  - 7 h+ sleep nights (current/best active streak ending on or before [today])
     *  - Charge 60+ days
     *  - Effort 65+ days
     */
    fun computeStreaks(
        input: EvaluationInput,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<StreakStat> {
        val metricsByDay = deduplicateDailyMetrics(input.dailyMetrics)
        val overnightSleeps = input.sleepSessions.filter { it.endTs > it.effectiveStartTs && !isNapInZone(it, zoneId) }
        val sleepMinByDay = buildSleepMinutesByDay(metricsByDay, overnightSleeps, zoneId)

        val sleepDays = sleepMinByDay.entries
            .filter { !it.key.isAfter(today) && it.value >= SLEEP_7H_MINUTES }
            .map { it.key }
            .sorted()
        val chargeDays = metricsByDay.entries
            .filter { !it.key.isAfter(today) && (it.value.recovery ?: -1.0) >= CHARGE_STREAK_DISPLAY_THRESHOLD }
            .map { it.key }
            .sorted()
        val effortDays = metricsByDay.entries
            .filter { !it.key.isAfter(today) && (it.value.strain ?: -1.0) >= EFFORT_STREAK_DISPLAY_THRESHOLD }
            .map { it.key }
            .sorted()

        val sleepStreak = activeStreakAsOf(sleepDays, today)
        val chargeStreak = activeStreakAsOf(chargeDays, today)
        val effortStreak = activeStreakAsOf(effortDays, today)

        return listOf(
            StreakStat(
                id = "streak_sleep_7h",
                valueText = "$sleepStreak ${if (sleepStreak == 1) "night" else "nights"}",
                subtitle = "7 h+ sleep",
                accentHex = 0xFF59ECAA,
                iconKey = "moon",
                count = sleepStreak,
            ),
            StreakStat(
                id = "streak_charge_60",
                valueText = "$chargeStreak ${if (chargeStreak == 1) "day" else "days"}",
                subtitle = "Charge 60+",
                accentHex = 0xFFE8B84F,
                iconKey = "bolt",
                count = chargeStreak,
            ),
            StreakStat(
                id = "streak_effort_65",
                valueText = "$effortStreak ${if (effortStreak == 1) "day" else "days"}",
                subtitle = "Effort 65+",
                accentHex = 0xFF6BA1FD,
                iconKey = "dumbbell",
                count = effortStreak,
            ),
        )
    }

    /**
     * Compute the "Notable stats" 90-day personal extremes (`Achievements.dc.html`):
     * Lowest/Highest resting HR, Lowest/Highest HRV, Max heart rate, Longest sleep, Lowest Charge.
     * Omits any stat with no readings in the 90-day window (never fabricates values).
     */
    fun computeNotableStats(
        input: EvaluationInput,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<NotableStat> {
        val windowStart = today.minusDays(NOTABLE_STATS_WINDOW_DAYS - 1)
        val metrics = deduplicateDailyMetrics(input.dailyMetrics)
            .filterKeys { !it.isBefore(windowStart) && !it.isAfter(today) }

        val out = mutableListOf<NotableStat>()

        val rhrEntries = metrics.entries.filter { (it.value.restingHr ?: 0) > 0 }
        rhrEntries.minByOrNull { it.value.restingHr!! }?.let { (d, m) ->
            out.add(NotableStat("ns_low_rhr", "Lowest resting HR", d.format(shortDateFormatter), "${m.restingHr} bpm", "heart", false))
        }
        rhrEntries.maxByOrNull { it.value.restingHr!! }?.let { (d, m) ->
            out.add(NotableStat("ns_high_rhr", "Highest resting HR", d.format(shortDateFormatter), "${m.restingHr} bpm", "heart", true))
        }

        val hrvEntries = metrics.entries.filter { (it.value.avgHrv ?: 0.0) > 0.0 }
        hrvEntries.minByOrNull { it.value.avgHrv!! }?.let { (d, m) ->
            out.add(NotableStat("ns_low_hrv", "Lowest HRV", d.format(shortDateFormatter), "${m.avgHrv!!.roundToInt()} ms", "wave", false))
        }
        hrvEntries.maxByOrNull { it.value.avgHrv!! }?.let { (d, m) ->
            out.add(NotableStat("ns_high_hrv", "Highest HRV", d.format(shortDateFormatter), "${m.avgHrv!!.roundToInt()} ms", "wave", true))
        }

        val windowWorkouts = input.workouts.filter { w ->
            val d = Instant.ofEpochSecond(w.startTs).atZone(zoneId).toLocalDate()
            !d.isBefore(windowStart) && !d.isAfter(today) && (w.maxHr ?: 0) > 0
        }
        windowWorkouts.maxByOrNull { it.maxHr!! }?.let { w ->
            val d = Instant.ofEpochSecond(w.startTs).atZone(zoneId).toLocalDate()
            val label = "${d.format(shortDateFormatter)} · ${w.sport.lowercase(Locale.ENGLISH)}"
            out.add(NotableStat("ns_max_hr", "Max heart rate", label, "${w.maxHr} bpm", "heart", true))
        }

        val overnightSleeps = input.sleepSessions.filter { it.endTs > it.effectiveStartTs && !isNapInZone(it, zoneId) }
        val sleepMin = buildSleepMinutesByDay(metrics, overnightSleeps, zoneId)
            .filterKeys { !it.isBefore(windowStart) && !it.isAfter(today) }
        sleepMin.maxByOrNull { it.value }?.let { (d, min) ->
            val totalMin = min.roundToInt()
            val h = totalMin / 60
            val rem = totalMin % 60
            out.add(NotableStat("ns_longest_sleep", "Longest sleep", d.format(shortDateFormatter), "${h} h ${"%02d".format(rem)}", "moon", true))
        }

        val chargeEntries = metrics.entries.filter { (it.value.recovery ?: -1.0) >= 0.0 }
        chargeEntries.minByOrNull { it.value.recovery!! }?.let { (d, m) ->
            out.add(NotableStat("ns_low_charge", "Lowest Charge", d.format(shortDateFormatter), "${m.recovery!!.roundToInt()}", "bolt", false))
        }

        return out
    }

    // MARK: - Helpers

    private fun evaluateLongestStreak(
        sortedQualifyingDays: List<LocalDate>,
        threshold: Double,
        zoneId: ZoneId,
    ): RuleOutcome {
        if (sortedQualifyingDays.isEmpty()) return RuleOutcome(null, null)
        var best = 1
        var current = 1
        var crossedAt: Long? = if (1.0 >= threshold) dayEndEpoch(sortedQualifyingDays[0], zoneId) else null
        for (i in 1 until sortedQualifyingDays.size) {
            val gap = ChronoUnit.DAYS.between(sortedQualifyingDays[i - 1], sortedQualifyingDays[i])
            if (gap == 1L) {
                current++
            } else if (gap > 1L) {
                current = 1
            }
            if (current > best) best = current
            if (crossedAt == null && current.toDouble() >= threshold) {
                crossedAt = dayEndEpoch(sortedQualifyingDays[i], zoneId)
            }
        }
        return RuleOutcome(best.toDouble(), crossedAt)
    }

    /** Active streak ending on [today] or yesterday (`today.minusDays(1)`). */
    internal fun activeStreakAsOf(sortedQualifyingDays: List<LocalDate>, today: LocalDate): Int {
        if (sortedQualifyingDays.isEmpty()) return 0
        val daySet = sortedQualifyingDays.toHashSet()
        var cursor = when {
            today in daySet -> today
            today.minusDays(1) in daySet -> today.minusDays(1)
            else -> return 0
        }
        var count = 0
        while (cursor in daySet) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    private fun deduplicateDailyMetrics(metrics: List<DailyMetric>): Map<LocalDate, DailyMetric> {
        val map = LinkedHashMap<LocalDate, DailyMetric>()
        for (m in metrics) {
            val date = parseLocalDate(m.day) ?: continue
            val existing = map[date]
            if (existing == null) {
                map[date] = m
            } else {
                // Merge non-null fields so multi-source rows on the same day don't drop signals.
                map[date] = existing.copy(
                    totalSleepMin = existing.totalSleepMin ?: m.totalSleepMin,
                    efficiency = existing.efficiency ?: m.efficiency,
                    deepMin = existing.deepMin ?: m.deepMin,
                    remMin = existing.remMin ?: m.remMin,
                    lightMin = existing.lightMin ?: m.lightMin,
                    restingHr = existing.restingHr ?: m.restingHr,
                    avgHrv = existing.avgHrv ?: m.avgHrv,
                    recovery = existing.recovery ?: m.recovery,
                    strain = existing.strain ?: m.strain,
                    steps = maxIntNullable(existing.steps, m.steps),
                    activeKcalEst = existing.activeKcalEst ?: m.activeKcalEst,
                )
            }
        }
        return map
    }

    private fun buildSleepMinutesByDay(
        metricsByDay: Map<LocalDate, DailyMetric>,
        overnightSleeps: List<SleepSession>,
        zoneId: ZoneId,
    ): Map<LocalDate, Double> {
        val out = LinkedHashMap<LocalDate, Double>()
        for ((day, m) in metricsByDay) {
            val min = m.totalSleepMin
            if (min != null && min > 0.0) out[day] = min
        }
        for (s in overnightSleeps) {
            val sessionZone = s.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zoneId
            val wakeDay = Instant.ofEpochSecond(s.endTs).atZone(sessionZone).toLocalDate()
            val durMin = (s.endTs - s.effectiveStartTs) / 60.0
            if (durMin > 0.0) {
                val prev = out[wakeDay]
                if (prev == null || durMin > prev) out[wakeDay] = durMin
            }
        }
        return out
    }

    private fun isNapInZone(session: SleepSession, fallbackZone: ZoneId): Boolean {
        val durHours = (session.endTs - session.effectiveStartTs) / 3600.0
        if (durHours < SleepSession.NAP_MAX_HOURS) return true
        val z = session.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: fallbackZone
        val h = Instant.ofEpochSecond(session.effectiveStartTs).atZone(z).hour
        val overnightOnset = h >= 20 || h < 10
        return !overnightOnset
    }

    private fun hasMeaningfulDailyData(m: DailyMetric): Boolean =
        (m.totalSleepMin ?: 0.0) > 0.0 ||
            (m.steps ?: 0) > 0 ||
            m.recovery != null ||
            m.strain != null ||
            (m.restingHr ?: 0) > 0 ||
            (m.avgHrv ?: 0.0) > 0.0

    private fun workoutDurationMinutes(w: WorkoutRow): Double? {
        val fromCol = w.durationS?.takeIf { it > 0.0 }?.div(60.0)
        if (fromCol != null) return fromCol
        val span = (w.endTs - w.startTs)
        return if (span > 0L) span / 60.0 else null
    }

    private fun isRunSport(sport: String): Boolean {
        val s = sport.lowercase(Locale.ENGLISH)
        return s.contains("run") || s.contains("jog") || s.contains("trail") || s.contains("marathon")
    }

    private fun isBikeSport(sport: String): Boolean {
        val s = sport.lowercase(Locale.ENGLISH)
        return s.contains("cycl") || s.contains("bike") || s.contains("biking") || s.contains("spin")
    }

    private fun isSwimSport(sport: String): Boolean {
        val s = sport.lowercase(Locale.ENGLISH)
        return s.contains("swim")
    }

    private fun isStrengthSport(sport: String): Boolean {
        val s = sport.lowercase(Locale.ENGLISH)
        return s.contains("strength") || s.contains("weight") || s.contains("lift") || s.contains("crossfit") || s.contains("functional")
    }

    private fun circularMinuteDiff(a: Int, b: Int): Int {
        val d = abs(a - b)
        return minOf(d, 1440 - d)
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /** Parse zones 4 + 5 fraction (0..1) from WorkoutRow.zonesJSON (e.g., `{"z4":0.2,"z5":0.1}` or `[0,10,20,30,25,15]`). */
    private fun parseHardZonesFraction(zonesJson: String?): Double? {
        if (zonesJson.isNullOrBlank()) return null
        val trimmed = zonesJson.trim()
        return runCatching {
            val z4Match = Regex(""""(?:z4|zone4|zone_4|4)"\s*:\s*([0-9.]+)""", RegexOption.IGNORE_CASE).find(trimmed)
            val z5Match = Regex(""""(?:z5|zone5|zone_5|5)"\s*:\s*([0-9.]+)""", RegexOption.IGNORE_CASE).find(trimmed)
            if (z4Match != null || z5Match != null) {
                val z4 = z4Match?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                val z5 = z5Match?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                val sum = z4 + z5
                return if (sum > 1.0) (sum / 100.0).coerceIn(0.0, 1.0) else sum.coerceIn(0.0, 1.0)
            }
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                val nums = trimmed.removePrefix("[").removeSuffix("]")
                    .split(",")
                    .mapNotNull { it.trim().toDoubleOrNull() }
                if (nums.size >= 5) {
                    val sum = nums[3] + nums[4]
                    return if (sum > 1.0) (sum / 100.0).coerceIn(0.0, 1.0) else sum.coerceIn(0.0, 1.0)
                }
            }
            null
        }.getOrNull()
    }

    private fun parseLocalDate(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

    private fun dayEndEpoch(day: LocalDate, zoneId: ZoneId): Long =
        day.atTime(23, 59, 59).atZone(zoneId).toEpochSecond()

    private fun maxNullable(a: Double?, b: Double?): Double? = when {
        a == null -> b
        b == null -> a
        else -> max(a, b)
    }

    private fun maxIntNullable(a: Int?, b: Int?): Int? = when {
        a == null -> b
        b == null -> a
        else -> max(a, b)
    }
}
