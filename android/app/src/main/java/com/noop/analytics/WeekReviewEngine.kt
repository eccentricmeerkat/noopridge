package com.noop.analytics

import com.noop.data.AchievementRow
import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.MindSessionRow
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure, JVM-testable Week in Review aggregation, delta, and callout engine (Ridge-S9).
 *
 * Design invariants:
 *  - **No fabrication:** Missing days stay `null` in per-day slots and are excluded from means.
 *    When a metric has no readings in a week, its average is `null` (displayed as `"—"`).
 *    When the previous week has no readings, week-over-week deltas are `null` (never `+0`).
 *  - **Calendar-week boundaries:** Honours [GoalPrefs.weekStart] (`weekStart: DayOfWeek`).
 *  - **Timezone / travel safe:** `SleepSession` uses its own recorded [SleepSession.zoneId] when
 *    present before falling back to [WeekReviewInput.zoneId].
 *  - **D2-15 (Sage gate):** [WeekReviewReport.sageOneThing] is always `null` when
 *    [WeekReviewInput.sageAvailable] is `false`.
 *  - **D2-16 (Body age honesty):** [GetYoungerSummary] always presents a range
 *    (`[rangeLowYears]..[rangeHighYears]`) and the exact caveat [BODY_AGE_CAVEAT]
 *    (`"typical pace; people differ"`), never a single-point promise.
 *  - **Non-judgmental copy:** Callouts and verdicts never use `"good"` or `"bad"`.
 */
object WeekReviewEngine {

    /** Required D2-16 caveat shown on every Body age / Get younger progress surface. */
    const val BODY_AGE_CAVEAT = "typical pace; people differ"

    /** Minimum tracked days in the current week before a Personal Best callout may fire. */
    const val MIN_DAYS_PERSONAL_BEST = 4

    /** Minimum historical days before [weekBounds.start] for Personal Best comparisons. */
    const val MIN_HISTORY_DAYS_PERSONAL_BEST = 7

    /** Minimum tracked days in the current week for a Consistency Streak callout (non-goal path). */
    const val MIN_DAYS_CONSISTENCY = 5

    /** Minimum days with Charge or Sleep in the current week for a Recovery Deficit callout. */
    const val MIN_DAYS_RECOVERY_DEFICIT = 4

    /** Minimum prior-week baseline days for a "usual" Effort / Training Load comparison. */
    const val MIN_BASELINE_DAYS_LOAD = 4

    /** Default nightly sleep target band in minutes (7–9 h, matching `WeekReview.dc.html`). */
    const val SLEEP_TARGET_MIN_MINUTES = 420.0
    const val SLEEP_TARGET_MAX_MINUTES = 540.0

    // MARK: - Input & Output Models

    /** Optional Sage "one thing" card payload (hidden unless `sageAvailable == true`, D2-15). */
    data class SageOneThing(
        val headline: String,
        val sampleNote: String,
    )

    /** Optional badge preview earned during the week (S12 wires live badges; empty hides section). */
    data class WeekReviewBadgePreview(
        val id: String,
        val tier: String,
        val bigText: String,
        val label: String,
        val dayShort: String,
        /** The catalog's glyph for the badge, as the Achievements page draws it. */
        val iconKey: String? = null,
    )

    /** All read-only inputs required to compute a [WeekReviewReport]. */
    data class WeekReviewInput(
        val today: LocalDate,
        val weekOffset: Int = 0,
        val weekStart: DayOfWeek = DayOfWeek.MONDAY,
        val zoneId: ZoneId = ZoneId.systemDefault(),
        val sources: GoalEngine.GoalDataSources = GoalEngine.GoalDataSources(),
        val goals: List<GoalRow> = emptyList(),
        val persistedGoalPeriods: List<GoalPeriodRow> = emptyList(),
        val globalGoalsPaused: Boolean = false,
        /** True only when `AiKeyStore.hasKey(context)` is true (D2-15). */
        val sageAvailable: Boolean = false,
        val sageInsight: SageOneThing? = null,
        val earnedBadges: List<WeekReviewBadgePreview> = emptyList(),
        val calendarAge: Int? = null,
    )

    /** A metric's current-week value paired with the previous week and delta. */
    data class MetricDelta(
        val current: Double?,
        val previous: Double?,
        val delta: Double?,
        val sampleCount: Int,
        val previousSampleCount: Int,
    ) {
        val hasData: Boolean get() = current != null && sampleCount > 0
        val hasDelta: Boolean get() = delta != null && hasData && previous != null && previousSampleCount > 0
    }

    enum class DeltaDirection {
        FAVORABLE,
        ATTENTION,
        NEUTRAL,
        NONE,
    }

    enum class KeyMetricKind {
        SLEEP_AVG_MIN,
        RESTING_HR_BPM,
        HRV_MS,
        ACTIVE_MINUTES,
        WORKOUTS_COUNT,
        STEPS_PER_DAY,
        STRESS_AVG,
        WEIGHT_KG,
        MINDFUL_MINUTES,
        FOOD_KCAL_PER_DAY,
    }

    data class KeyMetricRow(
        val kind: KeyMetricKind,
        val label: String,
        val current: Double?,
        val previous: Double?,
        val delta: Double?,
        val sampleCount: Int,
        val direction: DeltaDirection,
    ) {
        val hasData: Boolean get() = current != null && sampleCount > 0
    }

    data class WeekGoalRow(
        val goalId: String,
        val title: String,
        val value: Double?,
        val target: Double,
        val unit: String,
        val comparator: String,
        val met: Boolean,
        val hasData: Boolean,
    )

    data class GoalsSummary(
        val weeklyGoals: List<WeekGoalRow>,
        val weeklyHitCount: Int,
        val weeklyTotalCount: Int,
        val monthName: String,
        val monthPercentThrough: Int,
        val monthlyOnPaceCount: Int,
        val monthlyTotalCount: Int,
        val paused: Boolean,
    ) {
        val hasWeeklyGoals: Boolean get() = weeklyTotalCount > 0
        val hasMonthlyGoals: Boolean get() = monthlyTotalCount > 0
        val hasAnyGoals: Boolean get() = hasWeeklyGoals || hasMonthlyGoals
        val monthlyPaceLabel: String get() = "on pace for $monthlyOnPaceCount of $monthlyTotalCount"
        val monthProgressLabel: String get() = "Month $monthPercentThrough% through"
    }

    enum class WorkoutKind {
        RUN,
        STRENGTH,
        RIDE,
        OTHER,
    }

    data class TrainingDaySlot(
        val date: LocalDate,
        val dayShort: String,
        /** Stored 0–100 Effort score for the day, or `null` if missing (never 0). */
        val effort: Double?,
        val activeKcal: Double?,
        val workoutKind: WorkoutKind?,
        val workoutCount: Int,
    )

    data class TrainingSummary(
        val days: List<TrainingDaySlot>,
        val effortAvg: Double?,
        val usualEffort: Double?,
        val totalWorkouts: Int,
        val sessionsSummary: String,
        val trainingLoad7d: Double?,
        val usualTrainingLoad7d: Double?,
        val trainingLoadRatio: Double?,
        val trainingLoadPercentDelta: Int?,
        val trainingLoadInUsualRange: Boolean,
        val avgActiveKcal: Double?,
    ) {
        val hasEffortData: Boolean get() = effortAvg != null
        val hasLoadComparison: Boolean get() = trainingLoad7d != null && usualTrainingLoad7d != null && trainingLoadRatio != null
        val hasActiveKcalData: Boolean get() = avgActiveKcal != null
    }

    data class SleepDaySlot(
        val date: LocalDate,
        val dayShort: String,
        /** Total sleep minutes for the night, or `null` if missing (never 0). */
        val sleepMin: Double?,
        /** Sleep / Rest score 0–100, or `null` if missing. */
        val sleepScore: Int?,
        val inTargetRange: Boolean,
        val deepMin: Double? = null,
        val remMin: Double? = null,
        val lightMin: Double? = null,
        val awakeMin: Double? = null,
    )

    data class HighlightDay(
        val date: LocalDate,
        val dayName: String,
        val summary: String,
    )

    data class RecoverySleepSummary(
        val verdictLabel: String,
        val verdictBalanced: Boolean,
        val summaryLine: String,
        val sleepAvgMin: Double?,
        val restAvg: Double?,
        val days: List<SleepDaySlot>,
        val bestDay: HighlightDay?,
        val hardestDay: HighlightDay?,
    ) {
        val hasSleepData: Boolean get() = sleepAvgMin != null
        val hasScoreData: Boolean get() = restAvg != null
    }

    data class BodyAgeDriver(
        val label: String,
        val transitionText: String,
        val direction: DeltaDirection,
    )

    /**
     * Long-term Get Younger / Body Age progress card (D2-16).
     * Always carries an explicit numeric range (`rangeLowYears..rangeHighYears`) when data is present
     * and the required `"typical pace; people differ"` caveat.
     */
    data class GetYoungerSummary(
        val goalId: String,
        val title: String,
        val currentWeekNumber: Int,
        val totalWeeks: Int,
        val rangeLowYears: Double?,
        val rangeHighYears: Double?,
        val weeklyDeltaYears: Double?,
        val bandYears: Double,
        val caveat: String = BODY_AGE_CAVEAT,
        val drivers: List<BodyAgeDriver>,
    ) {
        val hasEstimate: Boolean get() = rangeLowYears != null && rangeHighYears != null
        val weekProgressLabel: String get() = "week $currentWeekNumber of $totalWeeks"
        val rangeDisplay: String
            get() = if (rangeLowYears != null && rangeHighYears != null) {
                val low = rangeLowYears.roundToInt()
                val high = rangeHighYears.roundToInt()
                val base = "$low–$high yrs"
                val deltaStr = weeklyDeltaYears?.let { d ->
                    val rounded = (d * 10.0).roundToInt() / 10.0
                    when {
                        abs(rounded) < 0.05 -> " · 0.0"
                        rounded < 0 -> " · −${String.format(Locale.US, "%.1f", abs(rounded))}"
                        else -> " · +${String.format(Locale.US, "%.1f", rounded)}"
                    }
                }.orEmpty()
                "$base$deltaStr"
            } else {
                "Collecting range"
            }
    }

    enum class CalloutKind {
        PERSONAL_BEST,
        CONSISTENCY_STREAK,
        RECOVERY_DEFICIT,
    }

    data class WeekCallout(
        val kind: CalloutKind,
        val title: String,
        val detail: String,
    )

    /** Complete weekly review model consumed by `WeekReviewScreenContent`. */
    data class WeekReviewReport(
        val weekOffset: Int,
        val weekBounds: GoalEngine.PeriodBounds,
        val previousWeekBounds: GoalEngine.PeriodBounds,
        val rangeLabel: String,
        val generatedLabel: String,
        val canGoNext: Boolean,
        val daysWithData: Int,
        val headline: String,
        val subtitle: String,
        val chargeAvg: MetricDelta,
        val effortAvg: MetricDelta,
        val restAvg: MetricDelta,
        val goals: GoalsSummary,
        val keyMetrics: List<KeyMetricRow>,
        val training: TrainingSummary,
        val recoverySleep: RecoverySleepSummary,
        val getYounger: GetYoungerSummary?,
        val callouts: List<WeekCallout>,
        val earnedBadges: List<WeekReviewBadgePreview>,
        val sageOneThing: SageOneThing?,
        val nextWeekFocus: String,
    ) {
        val hasAnyData: Boolean get() = daysWithData > 0
        val hasBadges: Boolean get() = earnedBadges.isNotEmpty()
    }

    /** The hour on Sunday at which the week just ended gets its report. */
    private const val PUBLISH_HOUR = 9

    /**
     * The `weekOffset` of the newest report to show at [now], for Sunday-to-Saturday weeks: the week before this one,
     * or the one before that until 9am on Sunday.
     */
    fun latestPublishedOffset(now: LocalDateTime): Int =
        if (now.dayOfWeek == DayOfWeek.SUNDAY && now.hour < PUBLISH_HOUR) -2 else -1

    /**
     * RS-13 (#2): publication date (Sunday) of the newest weekly review report available at [now].
     * Uses the same Sunday-to-Saturday week window and 9am Sunday publish cutoff as [latestPublishedOffset].
     */
    fun latestReportDate(now: LocalDateTime): LocalDate {
        val anchor = now.toLocalDate().plusWeeks(latestPublishedOffset(now).toLong())
        val bounds = GoalEngine.weekBounds(anchor, DayOfWeek.SUNDAY)
        return bounds.end.plusDays(1)
    }

    /** The badges unlocked from [start] to [end] inclusive, oldest first. */
    fun badgesEarnedIn(
        rows: List<AchievementRow>,
        start: LocalDate,
        end: LocalDate,
        zoneId: ZoneId,
    ): List<WeekReviewBadgePreview> = rows
        .mapNotNull { row -> row.unlockedAt?.let { row to GoalEngine.epochToLocalDate(it, zoneId) } }
        .filter { (_, day) -> !day.isBefore(start) && !day.isAfter(end) }
        .sortedBy { (row, _) -> row.unlockedAt }
        .mapNotNull { (row, day) ->
            AchievementCatalog.byId(row.id)?.let { def ->
                WeekReviewBadgePreview(
                    id = row.id,
                    tier = row.tier,
                    bigText = def.bigValue,
                    label = def.badgeLabel,
                    dayShort = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    iconKey = def.iconKey,
                )
            }
        }

    // MARK: - Main Entry Point

    /** Compute the full [WeekReviewReport] for the calendar week specified by [input]. */
    fun build(input: WeekReviewInput): WeekReviewReport {
        val clampedOffset = input.weekOffset.coerceAtMost(0)
        val anchor = input.today.plusWeeks(clampedOffset.toLong())
        val weekBounds = GoalEngine.weekBounds(anchor, input.weekStart)
        val prevBounds = GoalEngine.previousPeriod(weekBounds, GoalRow.CADENCE_WEEKLY, input.weekStart)
        val weekDates = (0..6).map { weekBounds.start.plusDays(it.toLong()) }
        val prevDates = (0..6).map { prevBounds.start.plusDays(it.toLong()) }

        // Index data sources cleanly by local date.
        val dailyByDate = indexDailyMetrics(input.sources.dailyMetrics)
        val sleepByWakeDate = indexPrimarySleep(input.sources.sleepSessions, input.zoneId)
        val workoutsByDate = indexWorkouts(input.sources.workouts, input.zoneId)
        val mindByDate = indexMindMinutes(input.sources.mindSessions)
        val foodByDate = indexFoodDays(input.sources.foodDays)
        val appleByDate = input.sources.appleDaily.mapNotNull { row ->
            GoalEngine.parseLocalDate(row.day)?.let { it to row }
        }.toMap()
        val weightByDate = mergeDateSeries(input.sources.weightByDay, appleByDate.mapValues { it.value.weightKg })
        val stressByDate = parseDateSeries(input.sources.stressByDay)
        val bodyAgeByDate = parseDateSeries(input.sources.bodyAgeByDay)

        val daysWithData = weekDates.count { date ->
            hasAnyDataOnDay(
                daily = dailyByDate[date],
                sleep = sleepByWakeDate[date],
                workouts = workoutsByDate[date].orEmpty(),
                mindMin = mindByDate[date],
                food = foodByDate[date],
                weight = weightByDate[date],
                stress = stressByDate[date],
            )
        }

        // Headline orbs: Charge, Effort, Rest.
        val chargeAvg = buildDailyDelta(weekDates, prevDates) { d -> dailyByDate[d]?.recovery }
        val effortAvg = buildDailyDelta(weekDates, prevDates) { d -> dailyByDate[d]?.strain }
        val restAvg = buildDailyDelta(weekDates, prevDates) { d ->
            resolveSleepScore(dailyByDate[d], sleepByWakeDate[d])
        }

        // Goals summary (weekly hit count for this week + monthly pace as of min(today, weekBounds.end)).
        val goalsSummary = buildGoalsSummary(input, weekBounds)

        // Key metrics table.
        val keyMetrics = buildKeyMetrics(
            weekDates = weekDates,
            prevDates = prevDates,
            dailyByDate = dailyByDate,
            sleepByWakeDate = sleepByWakeDate,
            workoutsByDate = workoutsByDate,
            appleByDate = appleByDate,
            mindByDate = mindByDate,
            foodByDate = foodByDate,
            weightByDate = weightByDate,
            stressByDate = stressByDate,
        )

        // Training & Activity section.
        val training = buildTrainingSummary(
            weekDates = weekDates,
            weekBounds = weekBounds,
            dailyByDate = dailyByDate,
            workoutsByDate = workoutsByDate,
        )

        // Recovery & Sleep section (includes Best / Hardest day).
        val recoverySleep = buildRecoverySleepSummary(
            weekDates = weekDates,
            dailyByDate = dailyByDate,
            sleepByWakeDate = sleepByWakeDate,
            effortAvg = effortAvg.current,
            usualEffort = training.usualEffort,
            chargeAvg = chargeAvg.current,
            restAvg = restAvg.current,
        )

        // Get younger (long-term Body Age goal, D2-16).
        val getYounger = buildGetYoungerSummary(
            input = input,
            weekBounds = weekBounds,
            prevBounds = prevBounds,
            weekDates = weekDates,
            prevDates = prevDates,
            dailyByDate = dailyByDate,
            bodyAgeByDate = bodyAgeByDate,
        )

        // Rule-based non-judgmental callouts (R2-S9-02).
        val callouts = buildCallouts(
            input = input,
            weekBounds = weekBounds,
            weekDates = weekDates,
            daysWithData = daysWithData,
            dailyByDate = dailyByDate,
            sleepByWakeDate = sleepByWakeDate,
            workoutsByDate = workoutsByDate,
            appleByDate = appleByDate,
            chargeAvg = chargeAvg,
            training = training,
        )

        val (headline, subtitle) = buildHeadlineAndSubtitle(
            daysWithData = daysWithData,
            chargeAvg = chargeAvg,
            training = training,
            recoverySleep = recoverySleep,
            goalsSummary = goalsSummary,
            callouts = callouts,
        )

        val nextWeekFocus = buildNextWeekFocus(
            daysWithData = daysWithData,
            goalsSummary = goalsSummary,
            recoverySleep = recoverySleep,
            training = training,
        )

        // D2-15: strictly hide Sage when unavailable.
        val gatedSage = if (input.sageAvailable) input.sageInsight else null

        val generatedDate = if (!input.today.isAfter(weekBounds.end)) input.today else weekBounds.end.plusDays(1)
        val generatedLabel = if (!input.today.isAfter(weekBounds.end)) {
            "In progress · ${formatShortMonthDay(input.today)}"
        } else {
            val dow = generatedDate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
            "$dow · ${formatShortMonthDay(generatedDate)}"
        }

        return WeekReviewReport(
            weekOffset = clampedOffset,
            weekBounds = weekBounds,
            previousWeekBounds = prevBounds,
            rangeLabel = formatWeekRange(weekBounds),
            generatedLabel = generatedLabel,
            canGoNext = clampedOffset < 0,
            daysWithData = daysWithData,
            headline = headline,
            subtitle = subtitle,
            chargeAvg = chargeAvg,
            effortAvg = effortAvg,
            restAvg = restAvg,
            goals = goalsSummary,
            keyMetrics = keyMetrics,
            training = training,
            recoverySleep = recoverySleep,
            getYounger = getYounger,
            callouts = callouts,
            earnedBadges = input.earnedBadges,
            sageOneThing = gatedSage,
            nextWeekFocus = nextWeekFocus,
        )
    }

    // MARK: - Data Indexing Helpers

    private fun indexDailyMetrics(rows: List<DailyMetric>): Map<LocalDate, DailyMetric> {
        val map = LinkedHashMap<LocalDate, DailyMetric>()
        for (row in rows) {
            val d = GoalEngine.parseLocalDate(row.day) ?: continue
            map[d] = row
        }
        return map
    }

    /**
     * Resolve each night's primary overnight [SleepSession] keyed by wake date in the session's
     * own [SleepSession.zoneId] (RS-8-06 travel safety), falling back to [defaultZone].
     */
    private fun indexPrimarySleep(
        sessions: List<SleepSession>,
        defaultZone: ZoneId,
    ): Map<LocalDate, SleepSession> {
        val map = LinkedHashMap<LocalDate, SleepSession>()
        for (s in sessions) {
            if (s.isNapShaped) continue
            val sZone = s.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone
            val wakeDay = GoalEngine.epochToLocalDate(s.endTs, sZone)
            val duration = (s.endTs - s.effectiveStartTs).coerceAtLeast(0L)
            val existing = map[wakeDay]
            if (existing == null || duration > (existing.endTs - existing.effectiveStartTs)) {
                map[wakeDay] = s
            }
        }
        return map
    }

    private fun indexWorkouts(
        workouts: List<WorkoutRow>,
        zoneId: ZoneId,
    ): Map<LocalDate, List<WorkoutRow>> {
        val map = LinkedHashMap<LocalDate, MutableList<WorkoutRow>>()
        for (w in workouts) {
            val date = GoalEngine.epochToLocalDate(w.startTs, zoneId)
            map.getOrPut(date) { mutableListOf() }.add(w)
        }
        return map
    }

    private fun indexMindMinutes(rows: List<MindSessionRow>): Map<LocalDate, Double> {
        val map = LinkedHashMap<LocalDate, Double>()
        for (r in rows) {
            if (r.durationSec <= 0) continue
            val d = GoalEngine.parseLocalDate(r.day) ?: continue
            map[d] = (map[d] ?: 0.0) + (r.durationSec / 60.0)
        }
        return map
    }

    private fun indexFoodDays(rows: List<FoodDay>): Map<LocalDate, FoodDay> {
        val map = LinkedHashMap<LocalDate, FoodDay>()
        for (r in rows) {
            if (r.mealCount <= 0 && r.energyKcal <= 0.0) continue
            val d = GoalEngine.parseLocalDate(r.day) ?: continue
            map[d] = r
        }
        return map
    }

    private fun parseDateSeries(raw: Map<String, Double>): Map<LocalDate, Double> {
        val map = LinkedHashMap<LocalDate, Double>()
        for ((iso, v) in raw) {
            if (!v.isFinite()) continue
            val d = GoalEngine.parseLocalDate(iso) ?: continue
            map[d] = v
        }
        return map
    }

    private fun mergeDateSeries(
        primary: Map<String, Double>,
        fallback: Map<LocalDate, Double?>,
    ): Map<LocalDate, Double> {
        val map = LinkedHashMap<LocalDate, Double>()
        for ((d, v) in fallback) {
            if (v != null && v.isFinite() && v > 0.0) map[d] = v
        }
        for ((iso, v) in primary) {
            if (!v.isFinite() || v <= 0.0) continue
            val d = GoalEngine.parseLocalDate(iso) ?: continue
            map[d] = v
        }
        return map
    }

    private fun hasAnyDataOnDay(
        daily: DailyMetric?,
        sleep: SleepSession?,
        workouts: List<WorkoutRow>,
        mindMin: Double?,
        food: FoodDay?,
        weight: Double?,
        stress: Double?,
    ): Boolean {
        if (daily != null) {
            if (daily.recovery != null || daily.strain != null || daily.totalSleepMin != null ||
                daily.restingHr != null || daily.avgHrv != null || daily.steps != null ||
                daily.activeKcalEst != null
            ) {
                return true
            }
        }
        if (sleep != null && (sleep.endTs - sleep.effectiveStartTs) > 0L) return true
        if (workouts.isNotEmpty()) return true
        if (mindMin != null && mindMin > 0.0) return true
        if (food != null && (food.mealCount > 0 || food.energyKcal > 0.0)) return true
        if (weight != null && weight > 0.0) return true
        if (stress != null && stress.isFinite()) return true
        return false
    }

    private fun resolveSleepMinutes(daily: DailyMetric?, sleep: SleepSession?): Double? {
        val fromDaily = daily?.totalSleepMin?.takeIf { it.isFinite() && it > 0.0 }
        if (fromDaily != null) return fromDaily
        val fromSession = sleep?.let { ((it.endTs - it.effectiveStartTs) / 60.0).takeIf { m -> m > 0.0 } }
        return fromSession
    }

    private fun resolveSleepScore(daily: DailyMetric?, sleep: SleepSession?): Double? {
        val fromDaily = daily?.let { RestScorer.restFromDaily(it) }?.takeIf { it.isFinite() }
        if (fromDaily != null) return fromDaily.coerceIn(0.0, 100.0)
        val eff = sleep?.efficiency?.takeIf { it.isFinite() && it > 0.0 }
        return eff?.coerceIn(0.0, 100.0)
    }

    private fun resolveSteps(daily: DailyMetric?, apple: com.noop.data.AppleDaily?): Double? {
        val d = daily?.steps?.takeIf { it >= 0 }
        if (d != null) return d.toDouble()
        val a = apple?.steps?.takeIf { it >= 0 }
        return a?.toDouble()
    }

    private fun buildDailyDelta(
        weekDates: List<LocalDate>,
        prevDates: List<LocalDate>,
        extractor: (LocalDate) -> Double?,
    ): MetricDelta {
        val curVals = weekDates.mapNotNull { extractor(it)?.takeIf(Double::isFinite) }
        val prevVals = prevDates.mapNotNull { extractor(it)?.takeIf(Double::isFinite) }
        val curMean = curVals.takeIf { it.isNotEmpty() }?.average()
        val prevMean = prevVals.takeIf { it.isNotEmpty() }?.average()
        val delta = if (curMean != null && prevMean != null) curMean - prevMean else null
        return MetricDelta(
            current = curMean,
            previous = prevMean,
            delta = delta,
            sampleCount = curVals.size,
            previousSampleCount = prevVals.size,
        )
    }

    // MARK: - Goals Section

    private fun buildGoalsSummary(
        input: WeekReviewInput,
        weekBounds: GoalEngine.PeriodBounds,
    ): GoalsSummary {
        val activeGoals = input.goals.filter { it.status != GoalRow.STATUS_ARCHIVED }
        val weeklyGoals = activeGoals
            .filter { it.kind == GoalRow.KIND_WEEKLY }
            .sortedBy { it.sortOrder }
            .map { g ->
                val measurement = GoalEngine.measure(g, weekBounds, input.sources, input.zoneId)
                val met = measurement.hasData && GoalEngine.isMet(measurement.value, g.target, g.comparator)
                WeekGoalRow(
                    goalId = g.id,
                    title = g.title,
                    value = measurement.value,
                    target = g.target,
                    unit = g.unit,
                    comparator = g.comparator,
                    met = met,
                    hasData = measurement.hasData,
                )
            }

        val asOf = if (input.today.isBefore(weekBounds.end)) input.today else weekBounds.end
        val monthBounds = GoalEngine.monthBounds(asOf)
        val monthPace = GoalEngine.paceFraction(monthBounds, asOf)
        val monthPct = (monthPace * 100f).roundToInt().coerceIn(0, 100)
        val monthName = asOf.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

        val monthlyGoals = activeGoals
            .filter { it.kind == GoalRow.KIND_MONTHLY }
            .sortedBy { it.sortOrder }
        val monthlyOnPace = monthlyGoals.count { g ->
            val measurement = GoalEngine.measure(g, monthBounds, input.sources, input.zoneId)
            val met = measurement.hasData && GoalEngine.isMet(measurement.value, g.target, g.comparator)
            val prog = if (measurement.hasData) {
                GoalEngine.progressFraction(measurement.value, g.target, g.comparator)
            } else {
                0f
            }
            val status = GoalEngine.derivePaceStatus(
                hasData = measurement.hasData,
                paused = input.globalGoalsPaused || g.status == GoalRow.STATUS_PAUSED,
                met = met,
                progress = prog,
                pace = monthPace,
            )
            status == GoalEngine.PaceStatus.REACHED || status == GoalEngine.PaceStatus.ON_TRACK
        }

        return GoalsSummary(
            weeklyGoals = weeklyGoals,
            weeklyHitCount = weeklyGoals.count { it.met },
            weeklyTotalCount = weeklyGoals.size,
            monthName = monthName,
            monthPercentThrough = monthPct,
            monthlyOnPaceCount = monthlyOnPace,
            monthlyTotalCount = monthlyGoals.size,
            paused = input.globalGoalsPaused,
        )
    }

    // MARK: - Key Metrics Section

    private fun buildKeyMetrics(
        weekDates: List<LocalDate>,
        prevDates: List<LocalDate>,
        dailyByDate: Map<LocalDate, DailyMetric>,
        sleepByWakeDate: Map<LocalDate, SleepSession>,
        workoutsByDate: Map<LocalDate, List<WorkoutRow>>,
        appleByDate: Map<LocalDate, com.noop.data.AppleDaily>,
        mindByDate: Map<LocalDate, Double>,
        foodByDate: Map<LocalDate, FoodDay>,
        weightByDate: Map<LocalDate, Double>,
        stressByDate: Map<LocalDate, Double>,
    ): List<KeyMetricRow> {
        val rows = mutableListOf<KeyMetricRow>()

        // 1. Sleep duration (avg min/night)
        rows += meanMetricRow(
            kind = KeyMetricKind.SLEEP_AVG_MIN,
            label = "Sleep",
            cur = weekDates.mapNotNull { resolveSleepMinutes(dailyByDate[it], sleepByWakeDate[it]) },
            prev = prevDates.mapNotNull { resolveSleepMinutes(dailyByDate[it], sleepByWakeDate[it]) },
            higherIsBetter = true,
            deadband = 1.0,
        )

        // 2. Resting HR (avg bpm, lower is favorable)
        rows += meanMetricRow(
            kind = KeyMetricKind.RESTING_HR_BPM,
            label = "Resting HR",
            cur = weekDates.mapNotNull { dailyByDate[it]?.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() },
            prev = prevDates.mapNotNull { dailyByDate[it]?.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() },
            higherIsBetter = false,
            deadband = 0.5,
        )

        // 3. HRV (avg ms, higher is favorable)
        rows += meanMetricRow(
            kind = KeyMetricKind.HRV_MS,
            label = "HRV",
            cur = weekDates.mapNotNull { dailyByDate[it]?.avgHrv?.takeIf { v -> v > 0.0 } },
            prev = prevDates.mapNotNull { dailyByDate[it]?.avgHrv?.takeIf { v -> v > 0.0 } },
            higherIsBetter = true,
            deadband = 0.5,
        )

        // 4. Active minutes (weekly total from workouts)
        val curWorkouts = weekDates.flatMap { workoutsByDate[it].orEmpty() }
        val prevWorkouts = prevDates.flatMap { workoutsByDate[it].orEmpty() }
        val curHasActivityContext = curWorkouts.isNotEmpty() || weekDates.any { dailyByDate[it] != null }
        val prevHasActivityContext = prevWorkouts.isNotEmpty() || prevDates.any { dailyByDate[it] != null }
        val curActiveMin = if (curHasActivityContext) {
            curWorkouts.sumOf { w -> ((w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0).coerceAtLeast(0.0) }
        } else null
        val prevActiveMin = if (prevHasActivityContext) {
            prevWorkouts.sumOf { w -> ((w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0).coerceAtLeast(0.0) }
        } else null
        rows += scalarMetricRow(
            kind = KeyMetricKind.ACTIVE_MINUTES,
            label = "Active minutes",
            cur = curActiveMin,
            prev = prevActiveMin,
            sampleCount = if (curHasActivityContext) maxOf(curWorkouts.size, 1) else 0,
            higherIsBetter = true,
            deadband = 1.0,
        )

        // 5. Workouts count (weekly total)
        rows += scalarMetricRow(
            kind = KeyMetricKind.WORKOUTS_COUNT,
            label = "Workouts",
            cur = if (curHasActivityContext) curWorkouts.size.toDouble() else null,
            prev = if (prevHasActivityContext) prevWorkouts.size.toDouble() else null,
            sampleCount = if (curHasActivityContext) maxOf(curWorkouts.size, 1) else 0,
            higherIsBetter = true,
            deadband = 0.5,
        )

        // 6. Steps a day (avg over tracked step days)
        rows += meanMetricRow(
            kind = KeyMetricKind.STEPS_PER_DAY,
            label = "Steps a day",
            cur = weekDates.mapNotNull { resolveSteps(dailyByDate[it], appleByDate[it]) },
            prev = prevDates.mapNotNull { resolveSteps(dailyByDate[it], appleByDate[it]) },
            higherIsBetter = true,
            deadband = 100.0,
        )

        // 7. Stress (avg 0..3, lower is favorable)
        rows += meanMetricRow(
            kind = KeyMetricKind.STRESS_AVG,
            label = "Stress",
            cur = weekDates.mapNotNull { stressByDate[it] },
            prev = prevDates.mapNotNull { stressByDate[it] },
            higherIsBetter = false,
            deadband = 0.05,
        )

        // 8. Weight (latest kg in week, neutral direction)
        val curWeights = weekDates.mapNotNull { weightByDate[it] }
        val prevWeights = prevDates.mapNotNull { weightByDate[it] }
        rows += scalarMetricRow(
            kind = KeyMetricKind.WEIGHT_KG,
            label = "Weight",
            cur = curWeights.lastOrNull(),
            prev = prevWeights.lastOrNull(),
            sampleCount = curWeights.size,
            higherIsBetter = null, // neutral
            deadband = 0.05,
        )

        // 9. Mindful minutes (weekly total)
        val curMindDays = weekDates.mapNotNull { mindByDate[it]?.takeIf { m -> m > 0.0 } }
        val prevMindDays = prevDates.mapNotNull { mindByDate[it]?.takeIf { m -> m > 0.0 } }
        rows += scalarMetricRow(
            kind = KeyMetricKind.MINDFUL_MINUTES,
            label = "Mindful minutes",
            cur = curMindDays.takeIf { it.isNotEmpty() }?.sum(),
            prev = prevMindDays.takeIf { it.isNotEmpty() }?.sum(),
            sampleCount = curMindDays.size,
            higherIsBetter = true,
            deadband = 1.0,
        )

        // 10. Food energy (included when Health Connect food data exists in this or prior week)
        val curFood = weekDates.mapNotNull { foodByDate[it]?.energyKcal?.takeIf { k -> k > 0.0 } }
        val prevFood = prevDates.mapNotNull { foodByDate[it]?.energyKcal?.takeIf { k -> k > 0.0 } }
        if (curFood.isNotEmpty() || prevFood.isNotEmpty()) {
            rows += meanMetricRow(
                kind = KeyMetricKind.FOOD_KCAL_PER_DAY,
                label = "Food energy",
                cur = curFood,
                prev = prevFood,
                higherIsBetter = null, // neutral
                deadband = 25.0,
            )
        }

        return rows
    }

    private fun meanMetricRow(
        kind: KeyMetricKind,
        label: String,
        cur: List<Double>,
        prev: List<Double>,
        higherIsBetter: Boolean?,
        deadband: Double,
    ): KeyMetricRow = scalarMetricRow(
        kind = kind,
        label = label,
        cur = cur.takeIf { it.isNotEmpty() }?.average(),
        prev = prev.takeIf { it.isNotEmpty() }?.average(),
        sampleCount = cur.size,
        higherIsBetter = higherIsBetter,
        deadband = deadband,
    )

    private fun scalarMetricRow(
        kind: KeyMetricKind,
        label: String,
        cur: Double?,
        prev: Double?,
        sampleCount: Int,
        higherIsBetter: Boolean?,
        deadband: Double,
    ): KeyMetricRow {
        val delta = if (cur != null && prev != null) cur - prev else null
        val direction = when {
            delta == null -> DeltaDirection.NONE
            abs(delta) < deadband -> DeltaDirection.NEUTRAL
            higherIsBetter == null -> DeltaDirection.NEUTRAL
            higherIsBetter && delta > 0 -> DeltaDirection.FAVORABLE
            !higherIsBetter && delta < 0 -> DeltaDirection.FAVORABLE
            else -> DeltaDirection.ATTENTION
        }
        return KeyMetricRow(
            kind = kind,
            label = label,
            current = cur,
            previous = prev,
            delta = delta,
            sampleCount = sampleCount,
            direction = direction,
        )
    }

    // MARK: - Training & Activity Section

    private fun buildTrainingSummary(
        weekDates: List<LocalDate>,
        weekBounds: GoalEngine.PeriodBounds,
        dailyByDate: Map<LocalDate, DailyMetric>,
        workoutsByDate: Map<LocalDate, List<WorkoutRow>>,
    ): TrainingSummary {
        val slots = weekDates.map { date ->
            val daily = dailyByDate[date]
            val dayWorkouts = workoutsByDate[date].orEmpty()
            val primaryKind = dayWorkouts.firstOrNull()?.let { classifyWorkout(it.sport) }
            TrainingDaySlot(
                date = date,
                dayShort = shortDayLabel(date.dayOfWeek),
                effort = daily?.strain?.takeIf { it.isFinite() },
                activeKcal = daily?.activeKcalEst?.takeIf { it.isFinite() && it > 0.0 },
                workoutKind = primaryKind,
                workoutCount = dayWorkouts.size,
            )
        }

        val effortVals = slots.mapNotNull { it.effort }
        val effortAvg = effortVals.takeIf { it.isNotEmpty() }?.average()
        val trainingLoad7d = effortVals.takeIf { it.isNotEmpty() }?.sum()

        // 28-day prior baseline for usual Effort & usual 7-day Training Load.
        val baselineStart = weekBounds.start.minusDays(28)
        val baselineEnd = weekBounds.start.minusDays(1)
        val baselineEfforts = dailyByDate.entries
            .filter { (d, _) -> !d.isBefore(baselineStart) && !d.isAfter(baselineEnd) }
            .mapNotNull { (_, m) -> m.strain?.takeIf { it.isFinite() } }
        val usualEffort = baselineEfforts.takeIf { it.size >= MIN_BASELINE_DAYS_LOAD }?.average()
        val usualLoad7d = usualEffort?.let { it * 7.0 }
        val ratio = if (trainingLoad7d != null && usualLoad7d != null && usualLoad7d > 0.0) {
            trainingLoad7d / usualLoad7d
        } else {
            null
        }
        val pctDelta = ratio?.let { ((it - 1.0) * 100.0).roundToInt() }
        val inRange = ratio != null && ratio in 0.8..1.3

        val weekWorkouts = weekDates.flatMap { date ->
            workoutsByDate[date].orEmpty().map { date to it }
        }
        val sessionsSummary = buildSessionsSummary(weekWorkouts)

        val kcalVals = slots.mapNotNull { it.activeKcal }
        val avgActiveKcal = kcalVals.takeIf { it.isNotEmpty() }?.average()

        return TrainingSummary(
            days = slots,
            effortAvg = effortAvg,
            usualEffort = usualEffort,
            totalWorkouts = weekWorkouts.size,
            sessionsSummary = sessionsSummary,
            trainingLoad7d = trainingLoad7d,
            usualTrainingLoad7d = usualLoad7d,
            trainingLoadRatio = ratio,
            trainingLoadPercentDelta = pctDelta,
            trainingLoadInUsualRange = inRange,
            avgActiveKcal = avgActiveKcal,
        )
    }

    internal fun classifyWorkout(sport: String): WorkoutKind {
        val s = sport.trim().lowercase()
        return when {
            GoalEngine.isStrengthSport(s) -> WorkoutKind.STRENGTH
            s.contains("run") || s.contains("jog") || s.contains("trail") || s.contains("sprint") -> WorkoutKind.RUN
            s.contains("cycl") || s.contains("bike") || s.contains("biking") || s.contains("spin") || s.contains("ride") -> WorkoutKind.RIDE
            else -> WorkoutKind.OTHER
        }
    }

    private fun buildSessionsSummary(weekWorkouts: List<Pair<LocalDate, WorkoutRow>>): String {
        if (weekWorkouts.isEmpty()) return "No workouts logged this week."
        val countWord = if (weekWorkouts.size == 1) "1 session" else "${weekWorkouts.size} sessions"
        val items = weekWorkouts.take(4).map { (date, w) ->
            val dayAbbr = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            val sportLabel = w.sport.trim().ifEmpty { "Workout" }
            "$sportLabel $dayAbbr"
        }
        val extra = if (weekWorkouts.size > 4) " +${weekWorkouts.size - 4} more" else ""
        return "$countWord · ${items.joinToString(", ")}$extra."
    }

    // MARK: - Recovery & Sleep Section

    private fun buildRecoverySleepSummary(
        weekDates: List<LocalDate>,
        dailyByDate: Map<LocalDate, DailyMetric>,
        sleepByWakeDate: Map<LocalDate, SleepSession>,
        effortAvg: Double?,
        usualEffort: Double?,
        chargeAvg: Double?,
        restAvg: Double?,
    ): RecoverySleepSummary {
        val slots = weekDates.map { date ->
            val daily = dailyByDate[date]
            val sleep = sleepByWakeDate[date]
            val sleepMin = resolveSleepMinutes(daily, sleep)
            val score = resolveSleepScore(daily, sleep)?.roundToInt()
            SleepDaySlot(
                date = date,
                dayShort = shortDayLabel(date.dayOfWeek),
                sleepMin = sleepMin,
                sleepScore = score,
                inTargetRange = sleepMin != null && sleepMin in SLEEP_TARGET_MIN_MINUTES..SLEEP_TARGET_MAX_MINUTES,
                deepMin = daily?.deepMin?.takeIf { it >= 0.0 },
                remMin = daily?.remMin?.takeIf { it >= 0.0 },
                lightMin = daily?.lightMin?.takeIf { it >= 0.0 },
                awakeMin = null,
            )
        }

        val sleepVals = slots.mapNotNull { it.sleepMin }
        val sleepAvgMin = sleepVals.takeIf { it.isNotEmpty() }?.average()

        val (verdictLabel, verdictBalanced, summaryLine) = buildRecoveryVerdict(
            chargeAvg = chargeAvg,
            effortAvg = effortAvg,
            usualEffort = usualEffort,
            sleepAvgMin = sleepAvgMin,
            sleepDays = sleepVals.size,
        )

        val (bestDay, hardestDay) = buildBestAndHardestDays(weekDates, dailyByDate, sleepByWakeDate)

        return RecoverySleepSummary(
            verdictLabel = verdictLabel,
            verdictBalanced = verdictBalanced,
            summaryLine = summaryLine,
            sleepAvgMin = sleepAvgMin,
            restAvg = restAvg,
            days = slots,
            bestDay = bestDay,
            hardestDay = hardestDay,
        )
    }

    private fun buildRecoveryVerdict(
        chargeAvg: Double?,
        effortAvg: Double?,
        usualEffort: Double?,
        sleepAvgMin: Double?,
        sleepDays: Int,
    ): Triple<String, Boolean, String> {
        if (chargeAvg == null && sleepAvgMin == null) {
            return Triple(
                "No readings",
                false,
                "Wear your strap overnight to build your weekly sleep and recovery summary.",
            )
        }
        return when {
            chargeAvg != null && chargeAvg < 55.0 && sleepAvgMin != null && sleepAvgMin < 390.0 -> Triple(
                "Recovering",
                false,
                "Charge averaged ${chargeAvg.roundToInt()} alongside ${formatHoursMinutes(sleepAvgMin)} average sleep across $sleepDays nights.",
            )
            chargeAvg != null && chargeAvg < 55.0 -> Triple(
                "Slow to recover",
                false,
                "Charge averaged ${chargeAvg.roundToInt()} this week. Extra rest days or earlier bedtimes can help rebuild capacity.",
            )
            effortAvg != null && usualEffort != null && effortAvg > usualEffort + 5.0 && chargeAvg != null && chargeAvg >= 60.0 -> Triple(
                "Balanced",
                true,
                "Effort ran above your usual (${effortAvg.roundToInt()} vs ${usualEffort.roundToInt()}), while Charge held steady around ${chargeAvg.roundToInt()}.",
            )
            sleepAvgMin != null && sleepAvgMin >= SLEEP_TARGET_MIN_MINUTES -> Triple(
                "Balanced",
                true,
                "Sleep averaged ${formatHoursMinutes(sleepAvgMin)} across $sleepDays nights, within the 7–9 h target band.",
            )
            else -> Triple(
                "Steady",
                true,
                "Tracked $sleepDays nights of sleep this week. Keep wearing consistently to sharpen your weekly baseline.",
            )
        }
    }

    private fun buildBestAndHardestDays(
        weekDates: List<LocalDate>,
        dailyByDate: Map<LocalDate, DailyMetric>,
        sleepByWakeDate: Map<LocalDate, SleepSession>,
    ): Pair<HighlightDay?, HighlightDay?> {
        data class ScoredDay(
            val date: LocalDate,
            val score: Double,
            val charge: Double?,
            val effort: Double?,
            val sleepMin: Double?,
        )

        val candidates = weekDates.mapNotNull { date ->
            val d = dailyByDate[date]
            val s = sleepByWakeDate[date]
            val charge = d?.recovery?.takeIf(Double::isFinite)
            val sleepMin = resolveSleepMinutes(d, s)
            val effort = d?.strain?.takeIf(Double::isFinite)
            val composite = when {
                charge != null -> charge
                sleepMin != null -> (sleepMin / 480.0 * 100.0).coerceIn(0.0, 100.0)
                else -> null
            } ?: return@mapNotNull null
            ScoredDay(date, composite, charge, effort, sleepMin)
        }

        if (candidates.size < 2) return null to null

        val best = candidates.maxByOrNull { it.score }!!
        val worst = candidates.filter { it.date != best.date }.minByOrNull { it.score }!!

        val bestSummary = buildString {
            if (best.charge != null) append("Charge ${best.charge.roundToInt()}")
            if (best.sleepMin != null) {
                if (isNotEmpty()) append(" after ")
                append("${formatHoursMinutes(best.sleepMin)} asleep")
            }
            append(".")
        }
        val worstSummary = buildString {
            if (worst.effort != null && worst.effort >= 55.0) {
                append("Effort ${worst.effort.roundToInt()}")
                if (worst.sleepMin != null) append(" on ${formatHoursMinutes(worst.sleepMin)} of sleep")
                if (worst.charge != null) append(". Charge ${worst.charge.roundToInt()}.") else append(".")
            } else {
                if (worst.charge != null) append("Charge ${worst.charge.roundToInt()}")
                if (worst.sleepMin != null) {
                    if (isNotEmpty()) append(" with ")
                    append("${formatHoursMinutes(worst.sleepMin)} asleep")
                }
                append(".")
            }
        }

        return HighlightDay(
            date = best.date,
            dayName = best.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
            summary = bestSummary,
        ) to HighlightDay(
            date = worst.date,
            dayName = worst.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
            summary = worstSummary,
        )
    }

    // MARK: - Get Younger / Body Age Progress (D2-16)

    private fun buildGetYoungerSummary(
        input: WeekReviewInput,
        weekBounds: GoalEngine.PeriodBounds,
        prevBounds: GoalEngine.PeriodBounds,
        weekDates: List<LocalDate>,
        prevDates: List<LocalDate>,
        dailyByDate: Map<LocalDate, DailyMetric>,
        bodyAgeByDate: Map<LocalDate, Double>,
    ): GetYoungerSummary? {
        val longGoal = input.goals
            .filter { it.status == GoalRow.STATUS_ACTIVE && it.kind == GoalRow.KIND_LONG }
            .firstOrNull { it.metricKey == GoalEngine.METRIC_BODY_AGE }
            ?: return null

        val longBounds = GoalEngine.longBounds(longGoal, weekBounds.end)
        val totalWeeks = ((longBounds.totalDays + 6) / 7).coerceAtLeast(1)
        val elapsedDays = ChronoUnit.DAYS.between(longBounds.start, weekBounds.end).toInt().coerceAtLeast(0)
        val currentWeek = ((elapsedDays / 7) + 1).coerceIn(1, totalWeeks)

        val curBodyAge = weekDates.mapNotNull { bodyAgeByDate[it] }.lastOrNull()
        val prevBodyAge = prevDates.mapNotNull { bodyAgeByDate[it] }.lastOrNull()
        val band = FitnessAgeEngine.displayBandYears

        val low = curBodyAge?.let { (it - band).coerceAtLeast(FitnessAgeEngine.minAge) }
        val high = curBodyAge?.let { (it + band).coerceAtMost(FitnessAgeEngine.maxAge) }
        val weeklyDelta = if (curBodyAge != null && prevBodyAge != null) curBodyAge - prevBodyAge else null

        val drivers = mutableListOf<BodyAgeDriver>()

        // Driver 1: Sleep regularity
        val curReg = GoalEngine.measure(
            goal = longGoal.copy(metricKey = GoalEngine.METRIC_SLEEP_REGULARITY),
            period = weekBounds,
            sources = input.sources,
            zoneId = input.zoneId,
        )
        val prevReg = GoalEngine.measure(
            goal = longGoal.copy(metricKey = GoalEngine.METRIC_SLEEP_REGULARITY),
            period = prevBounds,
            sources = input.sources,
            zoneId = input.zoneId,
        )
        if (curReg.hasData && curReg.value != null) {
            val curPct = curReg.value.roundToInt()
            val text = if (prevReg.hasData && prevReg.value != null) {
                "${prevReg.value.roundToInt()}% → $curPct%"
            } else {
                "$curPct%"
            }
            val dir = when {
                prevReg.value == null -> DeltaDirection.NEUTRAL
                curReg.value > prevReg.value + 1.0 -> DeltaDirection.FAVORABLE
                curReg.value < prevReg.value - 1.0 -> DeltaDirection.ATTENTION
                else -> DeltaDirection.NEUTRAL
            }
            drivers += BodyAgeDriver("Sleep regularity", text, dir)
        }

        // Driver 2: Resting HR
        val curRhr = weekDates.mapNotNull { dailyByDate[it]?.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() }
        val prevRhr = prevDates.mapNotNull { dailyByDate[it]?.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() }
        if (curRhr.isNotEmpty()) {
            val c = curRhr.average().roundToInt()
            val text = if (prevRhr.isNotEmpty()) "${prevRhr.average().roundToInt()} → $c bpm" else "$c bpm"
            val dir = when {
                prevRhr.isEmpty() -> DeltaDirection.NEUTRAL
                curRhr.average() < prevRhr.average() - 0.5 -> DeltaDirection.FAVORABLE
                curRhr.average() > prevRhr.average() + 0.5 -> DeltaDirection.ATTENTION
                else -> DeltaDirection.NEUTRAL
            }
            drivers += BodyAgeDriver("Resting heart rate", text, dir)
        }

        // Driver 3: HRV
        val curHrv = weekDates.mapNotNull { dailyByDate[it]?.avgHrv?.takeIf { v -> v > 0.0 } }
        val prevHrv = prevDates.mapNotNull { dailyByDate[it]?.avgHrv?.takeIf { v -> v > 0.0 } }
        if (curHrv.isNotEmpty()) {
            val c = curHrv.average().roundToInt()
            val text = if (prevHrv.isNotEmpty()) "${prevHrv.average().roundToInt()} → $c ms" else "$c ms"
            val dir = when {
                prevHrv.isEmpty() -> DeltaDirection.NEUTRAL
                curHrv.average() > prevHrv.average() + 0.5 -> DeltaDirection.FAVORABLE
                curHrv.average() < prevHrv.average() - 0.5 -> DeltaDirection.ATTENTION
                else -> DeltaDirection.NEUTRAL
            }
            drivers += BodyAgeDriver("HRV", text, dir)
        }

        return GetYoungerSummary(
            goalId = longGoal.id,
            title = longGoal.title.ifBlank { "Get younger" },
            currentWeekNumber = currentWeek,
            totalWeeks = totalWeeks,
            rangeLowYears = low,
            rangeHighYears = high,
            weeklyDeltaYears = weeklyDelta,
            bandYears = band,
            caveat = BODY_AGE_CAVEAT,
            drivers = drivers,
        )
    }

    // MARK: - Rule-Based Non-Judgmental Callouts (R2-S9-02)

    private fun buildCallouts(
        input: WeekReviewInput,
        weekBounds: GoalEngine.PeriodBounds,
        weekDates: List<LocalDate>,
        daysWithData: Int,
        dailyByDate: Map<LocalDate, DailyMetric>,
        sleepByWakeDate: Map<LocalDate, SleepSession>,
        workoutsByDate: Map<LocalDate, List<WorkoutRow>>,
        appleByDate: Map<LocalDate, com.noop.data.AppleDaily>,
        chargeAvg: MetricDelta,
        training: TrainingSummary,
    ): List<WeekCallout> {
        val result = mutableListOf<WeekCallout>()

        // 1. Personal Best (requires >= 4 tracked days this week AND >= 7 prior days of history)
        val priorDates = dailyByDate.keys.filter { it.isBefore(weekBounds.start) }
        if (daysWithData >= MIN_DAYS_PERSONAL_BEST && priorDates.size >= MIN_HISTORY_DAYS_PERSONAL_BEST) {
            val personalBest = detectPersonalBest(
                weekDates = weekDates,
                priorDates = priorDates,
                dailyByDate = dailyByDate,
                appleByDate = appleByDate,
                workoutsByDate = workoutsByDate,
                weekBounds = weekBounds,
            )
            if (personalBest != null) result += personalBest
        }

        // 2. Consistency Streak (multi-week goal streak OR >= 5 nights >= 7h / >= 5 days >= 8k steps)
        val consistency = detectConsistencyStreak(
            input = input,
            weekBounds = weekBounds,
            weekDates = weekDates,
            daysWithData = daysWithData,
            dailyByDate = dailyByDate,
            sleepByWakeDate = sleepByWakeDate,
            appleByDate = appleByDate,
        )
        if (consistency != null) result += consistency

        // 3. Recovery Deficit (requires >= 4 days with Charge or Sleep in the current week)
        val recoveryDeficit = detectRecoveryDeficit(
            weekDates = weekDates,
            dailyByDate = dailyByDate,
            sleepByWakeDate = sleepByWakeDate,
            chargeAvg = chargeAvg,
            training = training,
        )
        if (recoveryDeficit != null) result += recoveryDeficit

        return result
    }

    private fun detectPersonalBest(
        weekDates: List<LocalDate>,
        priorDates: List<LocalDate>,
        dailyByDate: Map<LocalDate, DailyMetric>,
        appleByDate: Map<LocalDate, com.noop.data.AppleDaily>,
        workoutsByDate: Map<LocalDate, List<WorkoutRow>>,
        weekBounds: GoalEngine.PeriodBounds,
    ): WeekCallout? {
        // Check single-day steps personal best
        val priorMaxSteps = priorDates.mapNotNull { resolveSteps(dailyByDate[it], appleByDate[it]) }.maxOrNull()
        val weekBestSteps = weekDates.mapNotNull { d ->
            resolveSteps(dailyByDate[d], appleByDate[d])?.let { d to it }
        }.maxByOrNull { it.second }
        if (priorMaxSteps != null && weekBestSteps != null && weekBestSteps.second > priorMaxSteps && weekBestSteps.second >= 5_000.0) {
            val dayName = weekBestSteps.first.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
            val stepsFormatted = String.format(Locale.US, "%,d", weekBestSteps.second.roundToInt())
            return WeekCallout(
                kind = CalloutKind.PERSONAL_BEST,
                title = "Personal best in daily steps",
                detail = "$stepsFormatted steps on $dayName topped every earlier day on record.",
            )
        }

        // Check single-night HRV personal best
        val priorMaxHrv = priorDates.mapNotNull { dailyByDate[it]?.avgHrv?.takeIf { v -> v > 0.0 } }.maxOrNull()
        val weekBestHrv = weekDates.mapNotNull { d ->
            dailyByDate[d]?.avgHrv?.takeIf { v -> v > 0.0 }?.let { d to it }
        }.maxByOrNull { it.second }
        if (priorMaxHrv != null && weekBestHrv != null && weekBestHrv.second > priorMaxHrv) {
            val dayName = weekBestHrv.first.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
            return WeekCallout(
                kind = CalloutKind.PERSONAL_BEST,
                title = "New high in HRV",
                detail = "${weekBestHrv.second.roundToInt()} ms on $dayName was your highest recorded reading so far.",
            )
        }

        // Check single-session workout duration personal best
        val priorWorkouts = workoutsByDate.entries
            .filter { (d, _) -> d.isBefore(weekBounds.start) }
            .flatMap { it.value }
        val priorMaxDurMin = priorWorkouts
            .map { ((it.durationS ?: (it.endTs - it.startTs).toDouble()) / 60.0).coerceAtLeast(0.0) }
            .maxOrNull()
        val weekBestWorkout = weekDates
            .flatMap { d -> workoutsByDate[d].orEmpty().map { d to it } }
            .maxByOrNull { (_, w) -> (w.durationS ?: (w.endTs - w.startTs).toDouble()).coerceAtLeast(0.0) }
        if (priorMaxDurMin != null && weekBestWorkout != null) {
            val durMin = ((weekBestWorkout.second.durationS ?: (weekBestWorkout.second.endTs - weekBestWorkout.second.startTs).toDouble()) / 60.0)
            if (durMin > priorMaxDurMin && durMin >= 20.0) {
                val dayName = weekBestWorkout.first.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
                return WeekCallout(
                    kind = CalloutKind.PERSONAL_BEST,
                    title = "Longest session on record",
                    detail = "${durMin.roundToInt()} min ${weekBestWorkout.second.sport.lowercase()} on $dayName passed your previous longest workout.",
                )
            }
        }

        return null
    }

    private fun detectConsistencyStreak(
        input: WeekReviewInput,
        weekBounds: GoalEngine.PeriodBounds,
        weekDates: List<LocalDate>,
        daysWithData: Int,
        dailyByDate: Map<LocalDate, DailyMetric>,
        sleepByWakeDate: Map<LocalDate, SleepSession>,
        appleByDate: Map<LocalDate, com.noop.data.AppleDaily>,
    ): WeekCallout? {
        // Check active weekly goals for a multi-week streak (>= 2 consecutive weeks)
        val periodsByGoal = input.persistedGoalPeriods.groupBy { it.goalId }
        val activeWeekly = input.goals.filter {
            it.status == GoalRow.STATUS_ACTIVE && it.kind == GoalRow.KIND_WEEKLY
        }
        val bestGoalStreak = activeWeekly.mapNotNull { g ->
            val progress = GoalEngine.evaluateGoal(
                goal = g,
                sources = input.sources,
                today = weekBounds.end.plusDays(1),
                weekStart = input.weekStart,
                zoneId = input.zoneId,
                persistedPeriods = periodsByGoal[g.id].orEmpty(),
                globalPaused = input.globalGoalsPaused,
            )
            if (progress.currentStreak >= 2) g to progress.currentStreak else null
        }.maxByOrNull { it.second }

        if (bestGoalStreak != null) {
            val (goal, streak) = bestGoalStreak
            return WeekCallout(
                kind = CalloutKind.CONSISTENCY_STREAK,
                title = "${goal.title} · $streak-week streak",
                detail = "Met for $streak consecutive weeks through ${formatWeekRange(weekBounds)}.",
            )
        }

        if (daysWithData < MIN_DAYS_CONSISTENCY) return null

        val sleepNights7h = weekDates.count { d ->
            val m = resolveSleepMinutes(dailyByDate[d], sleepByWakeDate[d])
            m != null && m >= SLEEP_TARGET_MIN_MINUTES
        }
        if (sleepNights7h >= MIN_DAYS_CONSISTENCY) {
            return WeekCallout(
                kind = CalloutKind.CONSISTENCY_STREAK,
                title = "Steady sleep streak",
                detail = "$sleepNights7h of 7 nights reached 7 hours or more this week.",
            )
        }

        val stepDays8k = weekDates.count { d ->
            val s = resolveSteps(dailyByDate[d], appleByDate[d])
            s != null && s >= GoalEngine.DEFAULT_STEPS_DAY_THRESHOLD
        }
        if (stepDays8k >= MIN_DAYS_CONSISTENCY) {
            return WeekCallout(
                kind = CalloutKind.CONSISTENCY_STREAK,
                title = "Consistent daily movement",
                detail = "$stepDays8k of 7 days passed 8,000 steps this week.",
            )
        }

        return null
    }

    private fun detectRecoveryDeficit(
        weekDates: List<LocalDate>,
        dailyByDate: Map<LocalDate, DailyMetric>,
        sleepByWakeDate: Map<LocalDate, SleepSession>,
        chargeAvg: MetricDelta,
        training: TrainingSummary,
    ): WeekCallout? {
        val sleepVals = weekDates.mapNotNull { resolveSleepMinutes(dailyByDate[it], sleepByWakeDate[it]) }
        val recoveryDays = maxOf(chargeAvg.sampleCount, sleepVals.size)
        if (recoveryDays < MIN_DAYS_RECOVERY_DEFICIT) return null

        val curCharge = chargeAvg.current
        val chargeDelta = chargeAvg.delta
        val shortNights = sleepVals.count { it < 390.0 }
        val sleepDeficit = shortNights >= 3 && (curCharge == null || curCharge < 58.0)

        return when {
            curCharge != null && curCharge < 55.0 &&
                chargeDelta != null && chargeDelta <= -8.0 &&
                chargeAvg.previousSampleCount >= MIN_DAYS_RECOVERY_DEFICIT -> WeekCallout(
                kind = CalloutKind.RECOVERY_DEFICIT,
                title = "Recovery deficit",
                detail = "Charge averaged ${curCharge.roundToInt()} (${chargeDelta.roundToInt()} vs prior week). Lighter sessions and earlier nights may help rebuild.",
            )
            curCharge != null && curCharge < 55.0 &&
                training.trainingLoadRatio != null && training.trainingLoadRatio > 1.30 -> WeekCallout(
                kind = CalloutKind.RECOVERY_DEFICIT,
                title = "Heavier load with lower Charge",
                detail = "7-day training load ran ${training.trainingLoadPercentDelta?.let { "+$it%" } ?: "above usual"} while Charge averaged ${curCharge.roundToInt()}.",
            )
            sleepDeficit -> WeekCallout(
                kind = CalloutKind.RECOVERY_DEFICIT,
                title = "Short sleep stretch",
                detail = "$shortNights nights came in under 6 h 30. Giving sleep extra margin next week supports recovery.",
            )
            else -> null
        }
    }

    // MARK: - Headline, Subtitle & Next Week Focus

    private fun buildHeadlineAndSubtitle(
        daysWithData: Int,
        chargeAvg: MetricDelta,
        training: TrainingSummary,
        recoverySleep: RecoverySleepSummary,
        goalsSummary: GoalsSummary,
        callouts: List<WeekCallout>,
    ): Pair<String, String> {
        if (daysWithData == 0) {
            return "No data this week" to "Wear your strap or sync Health Connect to populate this week's report."
        }
        val hasDeficit = callouts.any { it.kind == CalloutKind.RECOVERY_DEFICIT }
        val hasStreak = callouts.any { it.kind == CalloutKind.CONSISTENCY_STREAK }
        val hasPb = callouts.any { it.kind == CalloutKind.PERSONAL_BEST }

        val headline = when {
            daysWithData < 3 -> "Partial week"
            hasDeficit -> "Room to recover"
            hasPb && hasStreak -> "A strong, steady week"
            hasStreak -> "A steady rhythm"
            hasPb -> "New peak reached"
            chargeAvg.delta != null && chargeAvg.delta >= 4.0 -> "Climbing Charge"
            training.totalWorkouts >= 4 -> "Active week"
            else -> "Week in balance"
        }

        val subtitle = when {
            daysWithData < 7 -> "$daysWithData of 7 days recorded · ${training.totalWorkouts} workout${if (training.totalWorkouts == 1) "" else "s"} logged."
            goalsSummary.hasWeeklyGoals -> "${goalsSummary.weeklyHitCount} of ${goalsSummary.weeklyTotalCount} weekly goals reached."
            callouts.isNotEmpty() -> callouts.first().title + "."
            recoverySleep.sleepAvgMin != null -> "Averaged ${formatHoursMinutes(recoverySleep.sleepAvgMin)} sleep across the week."
            else -> "7 of 7 days recorded."
        }

        return headline to subtitle
    }

    private fun buildNextWeekFocus(
        daysWithData: Int,
        goalsSummary: GoalsSummary,
        recoverySleep: RecoverySleepSummary,
        training: TrainingSummary,
    ): String {
        if (daysWithData == 0) {
            return "Once a few days of strap or Health Connect data land, Ridge will highlight where to focus next week."
        }
        val missedGoal = goalsSummary.weeklyGoals
            .filter { !it.met && it.hasData }
            .minByOrNull { (it.value ?: 0.0) / it.target.coerceAtLeast(1.0) }
        if (missedGoal != null) {
            val cur = GoalEngine.formatCompactNumber(missedGoal.value ?: 0.0)
            val tgt = GoalEngine.formatCompactNumber(missedGoal.target)
            return "${missedGoal.title} finished at $cur/$tgt. Keeping the target steady next week gives a clear focus."
        }
        val sleepAvg = recoverySleep.sleepAvgMin
        if (sleepAvg != null && sleepAvg < SLEEP_TARGET_MIN_MINUTES) {
            val gapMin = (SLEEP_TARGET_MIN_MINUTES - sleepAvg).roundToInt()
            return "Sleep averaged ${formatHoursMinutes(sleepAvg)}, about $gapMin min shy of 7 h. Aiming for an earlier wind-down can close that gap."
        }
        if (training.totalWorkouts == 0) {
            return "No workouts were logged this week. Scheduling two or three light sessions next week keeps momentum steady."
        }
        return "Your weekly rhythm stayed consistent. Hold the same targets next week and watch how Charge responds."
    }

    // MARK: - Formatting Helpers

    fun formatWeekRange(bounds: GoalEngine.PeriodBounds): String {
        val sMonth = bounds.start.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        val eMonth = bounds.end.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        return if (bounds.start.month == bounds.end.month) {
            "${bounds.start.dayOfMonth} – ${bounds.end.dayOfMonth} $eMonth"
        } else {
            "${bounds.start.dayOfMonth} $sMonth – ${bounds.end.dayOfMonth} $eMonth"
        }
    }

    fun formatShortMonthDay(date: LocalDate): String {
        val m = date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        return "$m ${date.dayOfMonth}"
    }

    fun formatHoursMinutes(totalMinutes: Double?): String {
        if (totalMinutes == null || !totalMinutes.isFinite() || totalMinutes <= 0.0) return "—"
        val mins = totalMinutes.roundToInt()
        val h = mins / 60
        val m = mins % 60
        return if (m == 0) "${h} h" else "$h h ${m.toString().padStart(2, '0')}"
    }

    fun formatCompactClock(totalMinutes: Double?): String {
        if (totalMinutes == null || !totalMinutes.isFinite() || totalMinutes <= 0.0) return "—"
        val mins = totalMinutes.roundToInt()
        val h = mins / 60
        val m = mins % 60
        return "$h:${m.toString().padStart(2, '0')}"
    }

    private fun shortDayLabel(dow: DayOfWeek): String = when (dow) {
        DayOfWeek.MONDAY -> "Mo"
        DayOfWeek.TUESDAY -> "Tu"
        DayOfWeek.WEDNESDAY -> "We"
        DayOfWeek.THURSDAY -> "Th"
        DayOfWeek.FRIDAY -> "Fr"
        DayOfWeek.SATURDAY -> "Sa"
        DayOfWeek.SUNDAY -> "Su"
    }
}
