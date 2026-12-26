package com.noop.analytics

import com.noop.data.AppleDaily
import com.noop.data.DailyMetric
import com.noop.data.FoodDay
import com.noop.data.GoalPeriodRow
import com.noop.data.GoalRow
import com.noop.data.LiftSessionRow
import com.noop.data.MindSessionRow
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure, JVM-testable Goals progress, period-rollover, streak, and history engine (Ridge-S8).
 *
 * Design invariants:
 *  - **Never fabricate progress from missing data.** Every metric resolver returns
 *    [MetricMeasurement.hasData] = `false` and `value = null` when its underlying data source has
 *    no readings in the period.
 *  - **Timezone-safe calendar boundaries.** Period rollover uses [LocalDate] + explicit [ZoneId]
 *    and [DayOfWeek] week-start (default [DayOfWeek.MONDAY]).
 *  - **Derived streaks.** A streak counts consecutive *completed* periods (`periodEnd < today`)
 *    that were met. Any missed completed period or unrecorded gap resets the streak to 0. The
 *    current in-progress period does not count toward the streak until it ends.
 */
object GoalEngine {

    // MARK: - Canonical metric keys (Ridge-S8)

    const val METRIC_SLEEP_NIGHTS_7H = "sleep_nights_7h"
    const val METRIC_WORKOUTS_COUNT = "workouts_count"
    const val METRIC_ACTIVE_MINUTES = "active_minutes"
    const val METRIC_ZONE2_MINUTES = "zone2_minutes"
    const val METRIC_STRENGTH_SESSIONS = "strength_sessions"
    const val METRIC_REST_DAYS = "rest_days"
    const val METRIC_STEPS_DAILY = "steps_daily"
    const val METRIC_STEPS_AVERAGE = "steps_average"
    const val METRIC_FOOD_LOG_DAYS = "food_log_days"
    const val METRIC_PROTEIN_DAYS = "protein_days"
    /** RS-11c: days with food logged whose energy lands in the sex/age-based calorie range ([CalorieGoal]). */
    const val METRIC_CALORIE_GOAL_DAYS = "calorie_goal_days"
    const val METRIC_MINDFUL_MINUTES = "mindful_minutes"
    const val METRIC_HYDRATION_ML = "hydration_ml"
    const val METRIC_DISTANCE_KM = "distance_km"
    const val METRIC_EFFORT_TARGET_DAYS = "effort_target_days"
    const val METRIC_BODY_AGE = "body_age"
    const val METRIC_RESTING_HR = "resting_hr"
    const val METRIC_VO2_MAX = "vo2_max"
    const val METRIC_WEIGHT = "weight"
    const val METRIC_SLEEP_REGULARITY = "sleep_regularity"
    const val METRIC_STRESS_AVG = "stress_avg"

    /** All 17 core goal-able metric keys supported in Ridge 2.0. */
    val SUPPORTED_METRIC_KEYS: Set<String> = linkedSetOf(
        METRIC_SLEEP_NIGHTS_7H,
        METRIC_WORKOUTS_COUNT,
        METRIC_ACTIVE_MINUTES,
        METRIC_ZONE2_MINUTES,
        METRIC_STRENGTH_SESSIONS,
        METRIC_REST_DAYS,
        METRIC_STEPS_DAILY,
        METRIC_STEPS_AVERAGE,
        METRIC_FOOD_LOG_DAYS,
        METRIC_PROTEIN_DAYS,
        METRIC_CALORIE_GOAL_DAYS,
        METRIC_MINDFUL_MINUTES,
        METRIC_HYDRATION_ML,
        METRIC_DISTANCE_KM,
        METRIC_EFFORT_TARGET_DAYS,
        METRIC_BODY_AGE,
        METRIC_RESTING_HR,
        METRIC_VO2_MAX,
        METRIC_WEIGHT,
        METRIC_SLEEP_REGULARITY,
        METRIC_STRESS_AVG,
    )

    /** Default per-day thresholds for day-counting goals. */
    const val DEFAULT_SLEEP_NIGHT_MINUTES = 420.0      // 7 hours
    const val DEFAULT_STEPS_DAY_THRESHOLD = 8_000      // 8,000-step day
    const val DEFAULT_HYDRATION_DAY_ML = 2_500.0       // 2.5 L day
    const val DEFAULT_EFFORT_TARGET_STRAIN = 50.0      // 50/100 Effort day

    // MARK: - Models

    /** Inclusive [start]..[end] calendar period bounds. */
    data class PeriodBounds(
        val start: LocalDate,
        val end: LocalDate,
    ) {
        val totalDays: Int get() = (ChronoUnit.DAYS.between(start, end).toInt() + 1).coerceAtLeast(1)
        val startIso: String get() = start.toString()
        val endIso: String get() = end.toString()
        fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
    }

    /** Result of measuring one metric over one period. */
    data class MetricMeasurement(
        val value: Double?,
        val hasData: Boolean,
        /** Number of contributing days/samples (informational). */
        val sampleCount: Int = 0,
    ) {
        companion object {
            val MISSING = MetricMeasurement(value = null, hasData = false, sampleCount = 0)
        }
    }

    /** Derived status for UI badges and pace tracking (`Goals.dc.html`). */
    enum class PaceStatus(val label: String) {
        NO_DATA("No data yet"),
        PAUSED("Paused"),
        REACHED("Reached"),
        ON_TRACK("On track"),
        CLOSE("Close"),
        BEHIND("Behind"),
    }

    /** Complete evaluated state of a single goal as of `today`. */
    data class GoalProgress(
        val goal: GoalRow,
        val period: PeriodBounds,
        val value: Double?,
        val hasData: Boolean,
        val met: Boolean,
        /** 0f..1f progress bar fill fraction (0f when `!hasData`). */
        val progressFraction: Float,
        /** 0f..1f elapsed-period pace marker fraction. */
        val paceFraction: Float,
        val status: PaceStatus,
        val currentStreak: Int,
        val bestStreak: Int,
        val daysLeft: Int,
        /** Historical completed periods (oldest first), excluding the current in-progress period. */
        val history: List<GoalPeriodRow>,
    )

    /**
     * All read-only data sources fed into [GoalEngine]. Callers load these from Room/Repository
     * once and pass them into pure evaluation functions.
     */
    data class GoalDataSources(
        val dailyMetrics: List<DailyMetric> = emptyList(),
        val sleepSessions: List<SleepSession> = emptyList(),
        val workouts: List<WorkoutRow> = emptyList(),
        val liftSessions: List<LiftSessionRow> = emptyList(),
        val mindSessions: List<MindSessionRow> = emptyList(),
        val foodDays: List<FoodDay> = emptyList(),
        /** RS-11c: the daily kcal range that counts as hitting the calorie goal; null until age and sex are known. */
        val calorieRange: ClosedFloatingPointRange<Double>? = null,
        val appleDaily: List<AppleDaily> = emptyList(),
        /** Day (`YYYY-MM-DD`) → total fluid in mL (pre-summed via `HydrationStore.sumByDay`). */
        val hydrationMlByDay: Map<String, Double> = emptyMap(),
        /** Day (`YYYY-MM-DD`) → body/fitness age in years (`metricSeries["fitness_age"]`). */
        val bodyAgeByDay: Map<String, Double> = emptyMap(),
        /** Day (`YYYY-MM-DD`) → VO₂ max mL/kg/min (`metricSeries["vo2max_est"]` or `AppleDaily.vo2max`). */
        val vo2MaxByDay: Map<String, Double> = emptyMap(),
        /** Day (`YYYY-MM-DD`) → body weight in kg (`metricSeries["weight"]` or `AppleDaily.weightKg`). */
        val weightByDay: Map<String, Double> = emptyMap(),
        /** Day (`YYYY-MM-DD`) → daily average stress 0..3 (`metricSeries["stress"]`). */
        val stressByDay: Map<String, Double> = emptyMap(),
        /** Day (`YYYY-MM-DD`) → precomputed sleep regularity 0..100 if stored in `metricSeries`. */
        val sleepRegularityByDay: Map<String, Double> = emptyMap(),
    )

    // MARK: - Period bounds & timezone helpers

    /** Convert a unix epoch second to a [LocalDate] in the given [zoneId]. */
    fun epochToLocalDate(epochSec: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochSecond(epochSec).atZone(zoneId).toLocalDate()

    /** Parse an ISO `YYYY-MM-DD` string safely, returning null if malformed. */
    fun parseLocalDate(iso: String?): LocalDate? =
        iso?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.substring(0, 10)) }.getOrNull() }

    /** Calendar week containing [date], starting on [weekStart] (default [DayOfWeek.MONDAY]). */
    fun weekBounds(date: LocalDate, weekStart: DayOfWeek = DayOfWeek.MONDAY): PeriodBounds {
        val start = date.with(TemporalAdjusters.previousOrSame(weekStart))
        return PeriodBounds(start = start, end = start.plusDays(6))
    }

    /**
     * RS-11c (C7): which day of its week [date] is, 1..7. The Weekly Review runs Sunday to Saturday, so the long-term
     * goal's "day 2/7" uses the same week rather than the Goals week-start preference.
     */
    fun dayInWeek(date: LocalDate, weekStart: DayOfWeek = DayOfWeek.SUNDAY): Int =
        ((date.dayOfWeek.value - weekStart.value + 7) % 7) + 1

    /** Calendar month containing [date]. */
    fun monthBounds(date: LocalDate): PeriodBounds {
        val start = date.withDayOfMonth(1)
        return PeriodBounds(start = start, end = date.withDayOfMonth(date.lengthOfMonth()))
    }

    /** Span for a long-term goal (defaults to 16 weeks when [GoalRow.endDate] is null). */
    fun longBounds(goal: GoalRow, fallbackDate: LocalDate): PeriodBounds {
        val start = parseLocalDate(goal.startDate) ?: fallbackDate
        val end = parseLocalDate(goal.endDate)?.takeIf { !it.isBefore(start) } ?: start.plusWeeks(16).minusDays(1)
        return PeriodBounds(start = start, end = end)
    }

    /** Current active period bounds for [goal] on [today]. */
    fun currentPeriodBounds(
        goal: GoalRow,
        today: LocalDate,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): PeriodBounds = when (goal.kind) {
        GoalRow.KIND_MONTHLY -> monthBounds(today)
        GoalRow.KIND_LONG -> longBounds(goal, today)
        else -> when (goal.cadence) {
            GoalRow.CADENCE_MONTHLY -> monthBounds(today)
            GoalRow.CADENCE_LONG -> longBounds(goal, today)
            GoalRow.CADENCE_DAILY -> PeriodBounds(today, today)
            else -> weekBounds(today, weekStart)
        }
    }

    /** The immediately preceding period before [current] for a given cadence. */
    fun previousPeriod(
        current: PeriodBounds,
        cadence: String,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): PeriodBounds = when (cadence) {
        GoalRow.CADENCE_MONTHLY -> monthBounds(current.start.minusDays(1))
        GoalRow.CADENCE_DAILY -> PeriodBounds(current.start.minusDays(1), current.start.minusDays(1))
        else -> weekBounds(current.start.minusDays(1), weekStart)
    }

    /**
     * Elapsed fraction of [bounds] as of [today] (inclusive of today: day 1 of 7 = 1/7).
     * Clamped to `[0f, 1f]`.
     */
    fun paceFraction(bounds: PeriodBounds, today: LocalDate): Float {
        if (today.isBefore(bounds.start)) return 0f
        if (today.isAfter(bounds.end)) return 1f
        val elapsedDays = ChronoUnit.DAYS.between(bounds.start, today).toInt() + 1
        return (elapsedDays.toFloat() / bounds.totalDays.toFloat()).coerceIn(0f, 1f)
    }

    /** Remaining days after [today] until [bounds.end] (0 on or after the final day). */
    fun daysLeft(bounds: PeriodBounds, today: LocalDate): Int =
        ChronoUnit.DAYS.between(today, bounds.end).toInt().coerceAtLeast(0)

    /** Whole weeks remaining (rounded up) until [bounds.end], for long-term goal cards. */
    fun weeksLeft(bounds: PeriodBounds, today: LocalDate): Int {
        val d = daysLeft(bounds, today)
        return if (d <= 0) 0 else ((d + 6) / 7)
    }

    // MARK: - Comparator & progress math

    /** True iff [value] is non-null and satisfies [comparator] against [target]. */
    fun isMet(value: Double?, target: Double, comparator: String): Boolean {
        if (value == null || !value.isFinite() || !target.isFinite()) return false
        return when (comparator.uppercase()) {
            GoalRow.COMP_LTE -> value <= target + 1e-9
            else -> value >= target - 1e-9
        }
    }

    /**
     * Progress fraction in `[0f, 1f]`. Always `0f` when [value] is null (missing data).
     * For `LTE` goals (e.g. resting HR <= 55 or body age <= 31), optional [baseline] anchors 0%.
     */
    fun progressFraction(
        value: Double?,
        target: Double,
        comparator: String,
        baseline: Double? = null,
    ): Float {
        if (value == null || !value.isFinite() || !target.isFinite()) return 0f
        return when (comparator.uppercase()) {
            GoalRow.COMP_LTE -> {
                if (value <= target) 1f
                else if (baseline != null && baseline > target) {
                    ((baseline - value) / (baseline - target)).toFloat().coerceIn(0f, 1f)
                } else if (value > 0.0 && target > 0.0) {
                    (target / value).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
            else -> {
                if (target <= 0.0) if (value > 0.0) 1f else 0f
                else (value / target).toFloat().coerceIn(0f, 1f)
            }
        }
    }

    /** Derive the UI status badge matching `Goals.dc.html`. */
    fun derivePaceStatus(
        hasData: Boolean,
        paused: Boolean,
        met: Boolean,
        progress: Float,
        pace: Float,
    ): PaceStatus = when {
        paused -> PaceStatus.PAUSED
        !hasData -> PaceStatus.NO_DATA
        met -> PaceStatus.REACHED
        progress + 0.001f >= pace -> PaceStatus.ON_TRACK
        progress >= pace - 0.20f -> PaceStatus.CLOSE
        else -> PaceStatus.BEHIND
    }

    // MARK: - Metric measurement (R2-S8-02)

    /**
     * Compute the real measured value for [goal] over [period] from [sources].
     * Never fabricates a value when the underlying data source is absent.
     */
    fun measure(
        goal: GoalRow,
        period: PeriodBounds,
        sources: GoalDataSources,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): MetricMeasurement {
        val dailyInPeriod = sources.dailyMetrics.filter { d ->
            parseLocalDate(d.day)?.let(period::contains) == true
        }
        val workoutsInPeriod = sources.workouts.filter { w ->
            period.contains(epochToLocalDate(w.startTs, zoneId))
        }
        val liftSessionsInPeriod = sources.liftSessions.filter { s ->
            period.contains(epochToLocalDate(s.startTs, zoneId))
        }
        val mindInPeriod = sources.mindSessions.filter { m ->
            parseLocalDate(m.day)?.let(period::contains) == true
        }
        val appleInPeriod = sources.appleDaily.filter { a ->
            parseLocalDate(a.day)?.let(period::contains) == true
        }

        return when (goal.metricKey) {
            METRIC_SLEEP_NIGHTS_7H -> measureSleepNights7h(dailyInPeriod, sources.sleepSessions, period, zoneId)
            METRIC_WORKOUTS_COUNT -> measureWorkoutsCount(workoutsInPeriod, dailyInPeriod)
            METRIC_ACTIVE_MINUTES -> measureActiveMinutes(workoutsInPeriod, dailyInPeriod)
            METRIC_ZONE2_MINUTES -> measureZone2Minutes(workoutsInPeriod)
            METRIC_STRENGTH_SESSIONS -> measureStrengthSessions(workoutsInPeriod, liftSessionsInPeriod, dailyInPeriod)
            METRIC_REST_DAYS -> measureRestDays(dailyInPeriod, workoutsInPeriod, zoneId)
            METRIC_STEPS_DAILY -> measureSteps(goal, dailyInPeriod, appleInPeriod)
            METRIC_STEPS_AVERAGE -> measureStepsAverage(dailyInPeriod, appleInPeriod)
            METRIC_FOOD_LOG_DAYS -> measureFoodDays(sources.foodDays, period) { true }
            METRIC_PROTEIN_DAYS -> measureFoodDays(sources.foodDays, period) { it.proteinG / it.mealCount >= PROTEIN_G_PER_MEAL }
            METRIC_CALORIE_GOAL_DAYS -> sources.calorieRange?.let { r ->
                measureFoodDays(sources.foodDays, period) { it.energyKcal in r }
            } ?: MetricMeasurement.MISSING
            METRIC_MINDFUL_MINUTES -> measureMindful(goal, mindInPeriod)
            METRIC_HYDRATION_ML -> measureHydration(goal, sources.hydrationMlByDay, period)
            METRIC_DISTANCE_KM -> measureDistanceKm(workoutsInPeriod)
            METRIC_EFFORT_TARGET_DAYS -> measureEffortTargetDays(dailyInPeriod)
            METRIC_BODY_AGE -> measureLatestSeries(sources.bodyAgeByDay, period)
            METRIC_RESTING_HR -> measureRestingHr(dailyInPeriod)
            METRIC_VO2_MAX -> measureVo2Max(sources.vo2MaxByDay, appleInPeriod, period)
            METRIC_WEIGHT -> measureWeight(sources.weightByDay, appleInPeriod, period)
            METRIC_SLEEP_REGULARITY -> measureSleepRegularity(sources.sleepRegularityByDay, sources.sleepSessions, period, zoneId)
            METRIC_STRESS_AVG -> measureAverageSeries(sources.stressByDay, period)
            else -> MetricMeasurement.MISSING
        }
    }

    private fun measureSleepNights7h(
        dailyInPeriod: List<DailyMetric>,
        sleepSessions: List<SleepSession>,
        period: PeriodBounds,
        zoneId: ZoneId,
    ): MetricMeasurement {
        val byDayMinutes = LinkedHashMap<String, Double>()
        for (d in dailyInPeriod) {
            val mins = d.totalSleepMin
            if (mins != null && mins > 0.0) {
                byDayMinutes[d.day] = mins
            }
        }
        // Fallback to SleepSession wake-day when DailyMetric.totalSleepMin is absent for that day.
        for (s in sleepSessions) {
            if (s.isNapShaped) continue
            val sZone = s.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zoneId
            val wakeDay = epochToLocalDate(s.endTs, sZone)
            if (!period.contains(wakeDay)) continue
            val key = wakeDay.toString()
            val mins = ((s.endTs - s.effectiveStartTs) / 60.0).coerceAtLeast(0.0)
            if (mins > 0.0 && key !in byDayMinutes) {
                byDayMinutes[key] = mins
            }
        }
        if (byDayMinutes.isEmpty()) return MetricMeasurement.MISSING
        val count = byDayMinutes.values.count { it >= DEFAULT_SLEEP_NIGHT_MINUTES }
        return MetricMeasurement(value = count.toDouble(), hasData = true, sampleCount = byDayMinutes.size)
    }

    private fun measureWorkoutsCount(
        workoutsInPeriod: List<WorkoutRow>,
        dailyInPeriod: List<DailyMetric>,
    ): MetricMeasurement {
        if (workoutsInPeriod.isEmpty() && dailyInPeriod.isEmpty()) return MetricMeasurement.MISSING
        return MetricMeasurement(
            value = workoutsInPeriod.size.toDouble(),
            hasData = true,
            sampleCount = workoutsInPeriod.size,
        )
    }

    private fun measureActiveMinutes(
        workoutsInPeriod: List<WorkoutRow>,
        dailyInPeriod: List<DailyMetric>,
    ): MetricMeasurement {
        if (workoutsInPeriod.isEmpty() && dailyInPeriod.isEmpty()) return MetricMeasurement.MISSING
        val totalMin = workoutsInPeriod.sumOf { w ->
            ((w.durationS ?: (w.endTs - w.startTs).toDouble()) / 60.0).coerceAtLeast(0.0)
        }
        return MetricMeasurement(
            value = totalMin,
            hasData = true,
            sampleCount = workoutsInPeriod.size,
        )
    }

    private fun measureZone2Minutes(workoutsInPeriod: List<WorkoutRow>): MetricMeasurement {
        val withHrOrZones = workoutsInPeriod.filter { !it.zonesJSON.isNullOrBlank() || it.avgHr != null }
        if (withHrOrZones.isEmpty()) return MetricMeasurement.MISSING
        val z2Min = withHrOrZones.sumOf { w ->
            WorkoutsBreakdownLogic.workoutZoneMinutes(w)[1]
        }
        return MetricMeasurement(
            value = z2Min,
            hasData = true,
            sampleCount = withHrOrZones.size,
        )
    }

    internal fun isStrengthSport(sport: String): Boolean {
        val s = sport.trim().lowercase()
        return s.contains("strength") ||
            s.contains("weightlift") ||
            s.contains("weight train") ||
            s.contains("powerlift") ||
            s.contains("bodyweight") ||
            s.contains("calisthenics") ||
            s.contains("functional fitness") ||
            s.contains("crossfit") ||
            s.contains("resistance") ||
            s.contains("hevy") ||
            s == "gym" ||
            s == "lifting"
    }

    private fun measureStrengthSessions(
        workoutsInPeriod: List<WorkoutRow>,
        liftSessionsInPeriod: List<LiftSessionRow>,
        dailyInPeriod: List<DailyMetric>,
    ): MetricMeasurement {
        val strengthWorkouts = workoutsInPeriod.filter { isStrengthSport(it.sport) }
        // De-duplicate LiftSessionRow against WorkoutRow if within 15 minutes of each other.
        val dedupedLifts = liftSessionsInPeriod.count { lift ->
            strengthWorkouts.none { w -> abs(w.startTs - lift.startTs) <= 900L }
        }
        val total = strengthWorkouts.size + dedupedLifts
        if (total == 0 && workoutsInPeriod.isEmpty() && dailyInPeriod.isEmpty()) {
            return MetricMeasurement.MISSING
        }
        return MetricMeasurement(value = total.toDouble(), hasData = true, sampleCount = total)
    }

    private fun measureRestDays(
        dailyInPeriod: List<DailyMetric>,
        workoutsInPeriod: List<WorkoutRow>,
        zoneId: ZoneId,
    ): MetricMeasurement {
        if (dailyInPeriod.isEmpty()) return MetricMeasurement.MISSING
        val workoutDays = workoutsInPeriod.map { epochToLocalDate(it.startTs, zoneId).toString() }.toSet()
        val trackedDays = dailyInPeriod.map { it.day }.toSet()
        val restCount = trackedDays.count { day ->
            val dm = dailyInPeriod.firstOrNull { it.day == day }
            day !in workoutDays && (dm?.exerciseCount ?: 0) == 0
        }
        return MetricMeasurement(
            value = restCount.toDouble(),
            hasData = true,
            sampleCount = trackedDays.size,
        )
    }

    /** Protein a meal that counts as "protein at that meal". */
    private const val PROTEIN_G_PER_MEAL = 20.0

    /** Days of the period with a meal logged that pass [counts]. No logged meal at all is missing data. */
    private fun measureFoodDays(foodDays: List<FoodDay>, period: PeriodBounds, counts: (FoodDay) -> Boolean): MetricMeasurement {
        val logged = foodDays.filter { it.mealCount > 0 && parseLocalDate(it.day)?.let(period::contains) == true }
        if (logged.isEmpty()) return MetricMeasurement.MISSING
        return MetricMeasurement(value = logged.count(counts).toDouble(), hasData = true, sampleCount = logged.size)
    }

    /** Mean steps a day over the days of the period that have a count. */
    private fun measureStepsAverage(dailyInPeriod: List<DailyMetric>, appleInPeriod: List<AppleDaily>): MetricMeasurement {
        val stepsByDay = LinkedHashMap<String, Int>()
        for (d in dailyInPeriod) d.steps?.takeIf { it >= 0 }?.let { stepsByDay[d.day] = it }
        for (a in appleInPeriod) a.steps?.takeIf { it >= 0 && a.day !in stepsByDay }?.let { stepsByDay[a.day] = it }
        if (stepsByDay.isEmpty()) return MetricMeasurement.MISSING
        return MetricMeasurement(value = stepsByDay.values.average(), hasData = true, sampleCount = stepsByDay.size)
    }

    private fun measureSteps(
        goal: GoalRow,
        dailyInPeriod: List<DailyMetric>,
        appleInPeriod: List<AppleDaily>,
    ): MetricMeasurement {
        val stepsByDay = LinkedHashMap<String, Int>()
        for (d in dailyInPeriod) {
            val s = d.steps
            if (s != null && s >= 0) stepsByDay[d.day] = s
        }
        for (a in appleInPeriod) {
            val s = a.steps
            if (s != null && s >= 0 && a.day !in stepsByDay) stepsByDay[a.day] = s
        }
        if (stepsByDay.isEmpty()) return MetricMeasurement.MISSING
        val isDayCount = goal.unit.equals("days", ignoreCase = true)
        val value = if (isDayCount) {
            stepsByDay.values.count { it >= DEFAULT_STEPS_DAY_THRESHOLD }.toDouble()
        } else {
            stepsByDay.values.sum().toDouble()
        }
        return MetricMeasurement(value = value, hasData = true, sampleCount = stepsByDay.size)
    }

    private fun measureMindful(
        goal: GoalRow,
        mindInPeriod: List<MindSessionRow>,
    ): MetricMeasurement {
        val valid = mindInPeriod.filter { it.durationSec > 0 }
        if (valid.isEmpty()) return MetricMeasurement.MISSING
        val isDayCount = goal.unit.equals("days", ignoreCase = true)
        val value = if (isDayCount) {
            valid.map { it.day }.distinct().size.toDouble()
        } else {
            valid.sumOf { it.durationSec } / 60.0
        }
        return MetricMeasurement(value = value, hasData = true, sampleCount = valid.size)
    }

    private fun measureHydration(
        goal: GoalRow,
        hydrationMlByDay: Map<String, Double>,
        period: PeriodBounds,
    ): MetricMeasurement {
        val inPeriod = hydrationMlByDay.filter { (day, ml) ->
            ml > 0.0 && parseLocalDate(day)?.let(period::contains) == true
        }
        if (inPeriod.isEmpty()) return MetricMeasurement.MISSING
        val isDayCount = goal.unit.equals("days", ignoreCase = true)
        val value = if (isDayCount) {
            inPeriod.values.count { it >= DEFAULT_HYDRATION_DAY_ML }.toDouble()
        } else {
            inPeriod.values.average()
        }
        return MetricMeasurement(value = value, hasData = true, sampleCount = inPeriod.size)
    }

    private fun measureDistanceKm(workoutsInPeriod: List<WorkoutRow>): MetricMeasurement {
        val withDist = workoutsInPeriod.filter { (it.distanceM ?: 0.0) > 0.0 }
        if (withDist.isEmpty()) return MetricMeasurement.MISSING
        val km = withDist.sumOf { (it.distanceM ?: 0.0) / 1000.0 }
        return MetricMeasurement(value = km, hasData = true, sampleCount = withDist.size)
    }

    private fun measureEffortTargetDays(dailyInPeriod: List<DailyMetric>): MetricMeasurement {
        val withStrain = dailyInPeriod.filter { it.strain != null }
        if (withStrain.isEmpty()) return MetricMeasurement.MISSING
        val metDays = withStrain.count { (it.strain ?: 0.0) >= DEFAULT_EFFORT_TARGET_STRAIN }
        return MetricMeasurement(value = metDays.toDouble(), hasData = true, sampleCount = withStrain.size)
    }

    private fun measureRestingHr(dailyInPeriod: List<DailyMetric>): MetricMeasurement {
        val values = dailyInPeriod.mapNotNull { it.restingHr?.takeIf { hr -> hr > 0 }?.toDouble() }
        if (values.isEmpty()) return MetricMeasurement.MISSING
        return MetricMeasurement(value = values.average(), hasData = true, sampleCount = values.size)
    }

    private fun measureVo2Max(
        vo2MaxByDay: Map<String, Double>,
        appleInPeriod: List<AppleDaily>,
        period: PeriodBounds,
    ): MetricMeasurement {
        val merged = LinkedHashMap<String, Double>()
        for ((day, v) in vo2MaxByDay) {
            if (v > 0.0 && parseLocalDate(day)?.let(period::contains) == true) merged[day] = v
        }
        for (a in appleInPeriod) {
            val v = a.vo2max
            if (v != null && v > 0.0 && a.day !in merged) merged[a.day] = v
        }
        return latestFromMap(merged)
    }

    private fun measureWeight(
        weightByDay: Map<String, Double>,
        appleInPeriod: List<AppleDaily>,
        period: PeriodBounds,
    ): MetricMeasurement {
        val merged = LinkedHashMap<String, Double>()
        for ((day, v) in weightByDay) {
            if (v > 0.0 && parseLocalDate(day)?.let(period::contains) == true) merged[day] = v
        }
        for (a in appleInPeriod) {
            val v = a.weightKg
            if (v != null && v > 0.0 && a.day !in merged) merged[a.day] = v
        }
        return latestFromMap(merged)
    }

    private fun measureSleepRegularity(
        storedByDay: Map<String, Double>,
        sleepSessions: List<SleepSession>,
        period: PeriodBounds,
        zoneId: ZoneId,
    ): MetricMeasurement {
        val stored = measureAverageSeries(storedByDay, period)
        if (stored.hasData) return stored

        // Derive from main overnight sleep onset consistency (requires >= 2 nights).
        val onsetMinutes = sleepSessions
            .filterNot { it.isNapShaped }
            .mapNotNull { s ->
                val sZone = s.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zoneId
                val wakeDay = epochToLocalDate(s.endTs, sZone)
                if (!period.contains(wakeDay)) return@mapNotNull null
                val startZdt = Instant.ofEpochSecond(s.effectiveStartTs).atZone(sZone)
                val rawMin = startZdt.hour * 60 + startZdt.minute
                // Wrap around midnight so 23:30 (-30) and 00:15 (+15) are 45 min apart, not 1395 min.
                if (rawMin >= 720) rawMin - 1440 else rawMin
            }
        if (onsetMinutes.size < 2) return MetricMeasurement.MISSING
        val mean = onsetMinutes.average()
        val variance = onsetMinutes.sumOf { (it - mean) * (it - mean) } / onsetMinutes.size
        val sdMin = sqrt(variance)
        // 0 min SD -> 100%, 120 min SD -> 0%.
        val pct = (100.0 - (sdMin / 120.0) * 100.0).coerceIn(0.0, 100.0)
        return MetricMeasurement(value = pct, hasData = true, sampleCount = onsetMinutes.size)
    }

    private fun measureLatestSeries(seriesByDay: Map<String, Double>, period: PeriodBounds): MetricMeasurement {
        val inPeriod = seriesByDay.filter { (day, v) ->
            v.isFinite() && parseLocalDate(day)?.let(period::contains) == true
        }
        return latestFromMap(inPeriod)
    }

    private fun measureAverageSeries(seriesByDay: Map<String, Double>, period: PeriodBounds): MetricMeasurement {
        val inPeriod = seriesByDay.filter { (day, v) ->
            v.isFinite() && parseLocalDate(day)?.let(period::contains) == true
        }
        if (inPeriod.isEmpty()) return MetricMeasurement.MISSING
        return MetricMeasurement(
            value = inPeriod.values.average(),
            hasData = true,
            sampleCount = inPeriod.size,
        )
    }

    private fun latestFromMap(byDay: Map<String, Double>): MetricMeasurement {
        if (byDay.isEmpty()) return MetricMeasurement.MISSING
        val latest = byDay.entries.maxByOrNull { it.key } ?: return MetricMeasurement.MISSING
        return MetricMeasurement(value = latest.value, hasData = true, sampleCount = byDay.size)
    }

    // MARK: - Streaks & history (R2-S8-03 & R2-S8-06)

    /**
     * Compute the current consecutive streak of **completed** periods met as of [today].
     *
     * Rules:
     *  - Only periods whose `periodEnd < today` (strictly completed) are eligible.
     *  - The current in-progress period (`periodStart <= today <= periodEnd`) NEVER counts until it ends.
     *  - Starting from the period immediately preceding the current period, walk backwards one
     *    contiguous period at a time: each met period increments the streak; the first missed or
     *    missing period stops the count.
     */
    fun computeCurrentStreak(
        periods: List<GoalPeriodRow>,
        today: LocalDate,
        cadence: String = GoalRow.CADENCE_WEEKLY,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): Int {
        if (periods.isEmpty()) return 0
        if (cadence == GoalRow.CADENCE_LONG) {
            return periods.count { p ->
                val end = parseLocalDate(p.periodEnd)
                end != null && end.isBefore(today) && p.met && p.value != null
            }
        }
        val byStart = periods.associateBy { it.periodStart }
        val currentBounds = when (cadence) {
            GoalRow.CADENCE_MONTHLY -> monthBounds(today)
            GoalRow.CADENCE_DAILY -> PeriodBounds(today, today)
            else -> weekBounds(today, weekStart)
        }
        var cursor = previousPeriod(currentBounds, cadence, weekStart)
        var streak = 0
        // Guard against pathological loops (up to 10 years of periods).
        repeat(4_000) {
            val row = byStart[cursor.startIso] ?: return streak
            val rowEnd = parseLocalDate(row.periodEnd) ?: return streak
            if (!rowEnd.isBefore(today)) return streak
            if (!row.met || row.value == null) return streak
            streak += 1
            cursor = previousPeriod(cursor, cadence, weekStart)
        }
        return streak
    }

    /** Compute the longest historical streak of contiguous completed periods met. */
    fun computeBestStreak(
        periods: List<GoalPeriodRow>,
        today: LocalDate,
        cadence: String = GoalRow.CADENCE_WEEKLY,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ): Int {
        val completed = periods
            .mapNotNull { p ->
                val s = parseLocalDate(p.periodStart) ?: return@mapNotNull null
                val e = parseLocalDate(p.periodEnd) ?: return@mapNotNull null
                if (!e.isBefore(today)) return@mapNotNull null
                Triple(s, e, p)
            }
            .sortedBy { it.first }
        if (completed.isEmpty()) return 0
        if (cadence == GoalRow.CADENCE_LONG) {
            return completed.count { it.third.met && it.third.value != null }
        }
        var best = 0
        var run = 0
        var prevBounds: PeriodBounds? = null
        for ((start, end, row) in completed) {
            val bounds = PeriodBounds(start, end)
            val isContiguous = prevBounds == null || previousPeriod(bounds, cadence, weekStart).start == prevBounds.start
            if (row.met && row.value != null) {
                run = if (isContiguous) run + 1 else 1
                if (run > best) best = run
            } else {
                run = 0
            }
            prevBounds = bounds
        }
        return best
    }

    /**
     * Evaluate [goal] for the current period and up to [historyPeriods] completed historical periods,
     * merging with any persisted [persistedPeriods] (live computation fills missing historical snapshots).
     */
    fun evaluateGoal(
        goal: GoalRow,
        sources: GoalDataSources,
        today: LocalDate,
        weekStart: DayOfWeek = DayOfWeek.MONDAY,
        zoneId: ZoneId = ZoneId.systemDefault(),
        persistedPeriods: List<GoalPeriodRow> = emptyList(),
        historyPeriods: Int = 8,
        globalPaused: Boolean = false,
        nowEpochSec: Long = 0L,
    ): GoalProgress {
        val isPaused = globalPaused || goal.status == GoalRow.STATUS_PAUSED
        val currentBounds = currentPeriodBounds(goal, today, weekStart)
        val measurement = measure(goal, currentBounds, sources, zoneId)
        // An average is only settled on the period's last day: one good Monday has not reached a week's average.
        val isAverage = goal.metricKey == METRIC_STEPS_AVERAGE
        val met = measurement.hasData && isMet(measurement.value, goal.target, goal.comparator) &&
            (!isAverage || !today.isBefore(currentBounds.end))
        val progFrac = if (measurement.hasData) {
            progressFraction(measurement.value, goal.target, goal.comparator)
        } else {
            0f
        }
        // An average does not build up over the period, so it is compared with the whole target from the first day.
        val paceFrac = if (isAverage) 1f else paceFraction(currentBounds, today)
        val status = derivePaceStatus(
            hasData = measurement.hasData,
            paused = isPaused,
            met = met,
            progress = progFrac,
            pace = paceFrac,
        )

        val history = buildHistory(
            goal = goal,
            currentBounds = currentBounds,
            sources = sources,
            today = today,
            weekStart = weekStart,
            zoneId = zoneId,
            persistedPeriods = persistedPeriods,
            maxPeriods = historyPeriods,
            nowEpochSec = nowEpochSec,
        )

        val currentStreak = computeCurrentStreak(history, today, goal.cadence, weekStart)
        val bestStreak = computeBestStreak(history, today, goal.cadence, weekStart)

        return GoalProgress(
            goal = goal,
            period = currentBounds,
            value = measurement.value,
            hasData = measurement.hasData,
            met = met,
            progressFraction = progFrac,
            paceFraction = paceFrac,
            status = status,
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            daysLeft = daysLeft(currentBounds, today),
            history = history,
        )
    }

    private fun buildHistory(
        goal: GoalRow,
        currentBounds: PeriodBounds,
        sources: GoalDataSources,
        today: LocalDate,
        weekStart: DayOfWeek,
        zoneId: ZoneId,
        persistedPeriods: List<GoalPeriodRow>,
        maxPeriods: Int,
        nowEpochSec: Long,
    ): List<GoalPeriodRow> {
        if (goal.kind == GoalRow.KIND_LONG || goal.cadence == GoalRow.CADENCE_LONG) {
            return persistedPeriods
                .filter { p -> parseLocalDate(p.periodEnd)?.isBefore(today) == true }
                .sortedBy { it.periodStart }
        }
        val goalStart = parseLocalDate(goal.startDate)
        val persistedByStart = persistedPeriods.associateBy { it.periodStart }
        val result = ArrayList<GoalPeriodRow>(maxPeriods)
        var cursor = previousPeriod(currentBounds, goal.cadence, weekStart)
        repeat(maxPeriods.coerceAtLeast(0)) {
            if (goalStart != null && cursor.end.isBefore(goalStart)) return@repeat
            val existing = persistedByStart[cursor.startIso]
            if (existing != null) {
                result.add(existing)
            } else {
                val m = measure(goal, cursor, sources, zoneId)
                result.add(
                    GoalPeriodRow(
                        goalId = goal.id,
                        periodStart = cursor.startIso,
                        periodEnd = cursor.endIso,
                        value = m.value,
                        met = m.hasData && isMet(m.value, goal.target, goal.comparator),
                        updatedAt = nowEpochSec,
                    ),
                )
            }
            cursor = previousPeriod(cursor, goal.cadence, weekStart)
        }
        // Include any older persisted periods beyond maxPeriods so long streaks aren't truncated.
        val seen = result.map { it.periodStart }.toSet()
        for (p in persistedPeriods) {
            val end = parseLocalDate(p.periodEnd) ?: continue
            if (end.isBefore(today) && p.periodStart !in seen) {
                result.add(p)
            }
        }
        return result.sortedBy { it.periodStart }
    }

    /** RS-11c (C14): a plain-language explanation of a metric whose number is not self-evident, or null. */
    fun metricExplainer(metricKey: String): String? = when (metricKey) {
        METRIC_SLEEP_REGULARITY ->
            "Regular bedtime scores how steady your bedtime is across the period, from 0 to 100. " +
                "100 means the same bedtime every night. A spread of about 30 minutes scores 75, and 2 hours or more scores 0."
        else -> null
    }

    /** Convenience summary for the Weekly Review hero pill (`onTrack / total`). */
    fun weeklyOnTrackCount(weeklyProgress: List<GoalProgress>): Int =
        weeklyProgress.count { it.status == PaceStatus.ON_TRACK || it.status == PaceStatus.REACHED }

    /** Format a goal's integer-or-decimal number concisely without trailing `.0`. */
    fun formatCompactNumber(value: Double): String {
        val rounded = value.roundToInt().toDouble()
        return if (abs(value - rounded) < 0.05) {
            rounded.toInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", value)
        }
    }
}
