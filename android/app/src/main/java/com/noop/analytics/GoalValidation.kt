package com.noop.analytics

import com.noop.data.GoalRow
import kotlin.math.abs
import kotlin.math.round

/**
 * Pure, JVM-testable validation, target bounds, catalog metadata, and unit conversion helpers
 * for Weekly & Monthly goals (`R2-S11-02`, `D2-02`).
 */
object GoalValidation {

    /** Maximum simultaneous non-archived goals allowed (prevents clutter and widget overflow). */
    const val MAX_ACTIVE_GOALS: Int = 12

    private const val KM_PER_MILE: Double = 1.609344
    private const val LBS_PER_KG: Double = 2.20462262185
    private const val ML_PER_FL_OZ: Double = 29.5735295625

    /** Catalog entry for a weekly or monthly goal metric (`GoalAdd.dc.html`). */
    data class MetricSpec(
        val metricKey: String,
        val title: String,
        val subtitle: String,
        val unit: String,
        val comparator: String = GoalRow.COMP_GTE,
        val weeklyDefault: Double,
        val monthlyDefault: Double,
        val step: Double,
        val weeklyMin: Double,
        val weeklyMax: Double,
        val monthlyMin: Double,
        val monthlyMax: Double,
        val hint: String = "",
    ) {
        fun defaultTarget(kind: String): Double =
            if (kind == GoalRow.KIND_MONTHLY) monthlyDefault else weeklyDefault

        fun range(kind: String): ClosedFloatingPointRange<Double> =
            if (kind == GoalRow.KIND_MONTHLY) monthlyMin..monthlyMax else weeklyMin..weeklyMax
    }

    /** Validation error reasons with user-facing messages. */
    sealed class ValidationError(val message: String) {
        data object BlankTitle : ValidationError("Enter a title for this goal.")
        data class UnsupportedMetric(val metricKey: String) :
            ValidationError("Unsupported goal metric: $metricKey.")
        data object InvalidTarget : ValidationError("Target must be a positive number.")
        data class OutOfRange(
            val min: Double,
            val max: Double,
            val unit: String,
        ) : ValidationError(
            "Target must be between ${GoalEngine.formatCompactNumber(min)} and ${GoalEngine.formatCompactNumber(max)} $unit.",
        )
        data class DuplicateActiveGoal(
            val existingTitle: String,
            val kind: String,
        ) : ValidationError(
            "You already have an active ${kind.lowercase()} goal for $existingTitle.",
        )
        data class ActiveGoalCapReached(val maxActive: Int) :
            ValidationError("You can have up to $maxActive active goals at once. Archive or delete one first.")
    }

    /** Aggregated result of validating a goal before save. */
    data class ValidationResult(
        val errors: List<ValidationError> = emptyList(),
    ) {
        val isValid: Boolean get() = errors.isEmpty()
        val firstMessage: String? get() = errors.firstOrNull()?.message
    }

    /**
     * Ordered catalog of weekly/monthly goal metrics matching `GoalAdd.dc.html` and
     * backed by real `GoalEngine` metric resolvers.
     */
    val WEEKLY_MONTHLY_CATALOG: List<MetricSpec> = listOf(
        MetricSpec(
            metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
            title = "Workouts",
            subtitle = "Count the sessions you do",
            unit = "workouts",
            weeklyDefault = 3.0,
            monthlyDefault = 12.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 21.0,
            monthlyMin = 1.0,
            monthlyMax = 90.0,
            hint = "Counted from your strap and logged sessions",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_ACTIVE_MINUTES,
            title = "Active minutes",
            subtitle = "Moderate and vigorous minutes, from your strap",
            unit = "minutes",
            weeklyDefault = 150.0,
            monthlyDefault = 600.0,
            step = 10.0,
            weeklyMin = 10.0,
            weeklyMax = 2_000.0,
            monthlyMin = 30.0,
            monthlyMax = 9_000.0,
            hint = "WHO guideline is 150 min a week",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_DISTANCE_KM,
            title = "Distance",
            subtitle = "Logged running, cycling, or walking distance",
            unit = "km",
            weeklyDefault = 20.0,
            monthlyDefault = 80.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 500.0,
            monthlyMin = 1.0,
            monthlyMax = 2_000.0,
            hint = "Summed across workouts with distance",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_STEPS_DAILY,
            title = "Step days",
            subtitle = "Days at or over 8,000 steps",
            unit = "days",
            weeklyDefault = 5.0,
            monthlyDefault = 20.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "Days reaching your daily step threshold",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_STEPS_AVERAGE,
            title = "Average steps",
            subtitle = "Your daily step average",
            unit = "steps",
            weeklyDefault = 8_000.0,
            monthlyDefault = 8_000.0,
            step = 500.0,
            weeklyMin = 2_000.0,
            weeklyMax = 30_000.0,
            monthlyMin = 2_000.0,
            monthlyMax = 30_000.0,
            hint = "Steps a day, averaged over the days with a count",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_FOOD_LOG_DAYS,
            title = "Food logged",
            subtitle = "Days with a meal logged",
            unit = "days",
            weeklyDefault = 5.0,
            monthlyDefault = 20.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "From meals shared through Health Connect",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_CALORIE_GOAL_DAYS,
            title = "Calorie goal days",
            subtitle = "Days your food energy lands in your calorie range",
            unit = "days",
            weeklyDefault = 5.0,
            monthlyDefault = 20.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "Needs your age and sex in Settings; the range is maintenance minus 500 kcal, never under a safe floor",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_PROTEIN_DAYS,
            title = "Protein days",
            subtitle = "Days averaging 20 g or more a meal",
            unit = "days",
            weeklyDefault = 5.0,
            monthlyDefault = 20.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "From meals shared through Health Connect",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            title = "Nights of enough sleep",
            subtitle = "Nights at or over 7 hours asleep",
            unit = "nights",
            weeklyDefault = 5.0,
            monthlyDefault = 20.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "Counted from main overnight sleep",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_SLEEP_REGULARITY,
            title = "Regular bedtimes",
            subtitle = "Overnight sleep onset consistency",
            unit = "%",
            weeklyDefault = 80.0,
            monthlyDefault = 80.0,
            step = 5.0,
            weeklyMin = 50.0,
            weeklyMax = 100.0,
            monthlyMin = 50.0,
            monthlyMax = 100.0,
            hint = "Higher means steadier bedtimes",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_ZONE2_MINUTES,
            title = "Zone 2+ minutes",
            subtitle = "Aerobic heart-rate zone 2 minutes from your strap",
            unit = "minutes",
            weeklyDefault = 150.0,
            monthlyDefault = 600.0,
            step = 10.0,
            weeklyMin = 10.0,
            weeklyMax = 1_500.0,
            monthlyMin = 30.0,
            monthlyMax = 6_000.0,
            hint = "Steady aerobic base training",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_STRENGTH_SESSIONS,
            title = "Strength sessions",
            subtitle = "Strength, lifting, and resistance workouts",
            unit = "sessions",
            weeklyDefault = 3.0,
            monthlyDefault = 12.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 14.0,
            monthlyMin = 1.0,
            monthlyMax = 60.0,
            hint = "Includes logged workouts and lift sessions",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_REST_DAYS,
            title = "Rest days",
            subtitle = "Recovery days with no workouts logged",
            unit = "days",
            weeklyDefault = 1.0,
            monthlyDefault = 4.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 20.0,
            hint = "Planned recovery between training blocks",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_HYDRATION_ML,
            title = "Hydration days",
            subtitle = "Days you hit your 2.5 L water target",
            unit = "days",
            weeklyDefault = 5.0,
            monthlyDefault = 20.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "Tracked from your daily hydration log",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_MINDFUL_MINUTES,
            title = "Mindful minutes",
            subtitle = "Minutes spent in mindfulness sessions",
            unit = "minutes",
            weeklyDefault = 60.0,
            monthlyDefault = 240.0,
            step = 10.0,
            weeklyMin = 5.0,
            weeklyMax = 1_500.0,
            monthlyMin = 15.0,
            monthlyMax = 6_000.0,
            hint = "Logged in Mindfulness or Health Connect",
        ),
        MetricSpec(
            metricKey = GoalEngine.METRIC_EFFORT_TARGET_DAYS,
            title = "Effort target days",
            subtitle = "Days reaching 50+ Effort score",
            unit = "days",
            weeklyDefault = 4.0,
            monthlyDefault = 16.0,
            step = 1.0,
            weeklyMin = 1.0,
            weeklyMax = 7.0,
            monthlyMin = 1.0,
            monthlyMax = 31.0,
            hint = "Consistent daily training stimulus",
        ),
    )

    private val catalogByKey: Map<String, MetricSpec> =
        WEEKLY_MONTHLY_CATALOG.associateBy { it.metricKey }

    /** Look up catalog spec for [metricKey], or null for long-term-only or unknown keys. */
    fun specFor(metricKey: String): MetricSpec? = catalogByKey[metricKey]

    /**
     * Allowed target bounds (in canonical SI/storage units) for [metricKey], [kind], and [unit].
     * Covers every `GoalEngine.SUPPORTED_METRIC_KEYS`.
     */
    fun targetBounds(
        metricKey: String,
        kind: String,
        unit: String = "",
    ): ClosedFloatingPointRange<Double> {
        val isMonthly = kind == GoalRow.KIND_MONTHLY
        // Special-case alternate units supported by GoalEngine (e.g. steps total vs step days, mL vs days).
        if (metricKey == GoalEngine.METRIC_STEPS_DAILY && unit.equals("steps", ignoreCase = true)) {
            return if (isMonthly) 10_000.0..1_500_000.0 else 5_000.0..350_000.0
        }
        if (metricKey == GoalEngine.METRIC_HYDRATION_ML && unit.equals("mL", ignoreCase = true)) {
            return 500.0..8_000.0
        }
        if (metricKey == GoalEngine.METRIC_MINDFUL_MINUTES && unit.equals("days", ignoreCase = true)) {
            return if (isMonthly) 1.0..31.0 else 1.0..7.0
        }

        catalogByKey[metricKey]?.let { return it.range(kind) }

        return when (metricKey) {
            GoalEngine.METRIC_BODY_AGE -> 18.0..95.0
            GoalEngine.METRIC_RESTING_HR -> 35.0..110.0
            GoalEngine.METRIC_VO2_MAX -> 20.0..85.0
            GoalEngine.METRIC_WEIGHT -> 30.0..250.0
            GoalEngine.METRIC_STRESS_AVG -> 0.2..3.0
            else -> 1.0..10_000.0
        }
    }

    /** Step size for increment/decrement controls on a goal. */
    fun stepFor(metricKey: String, unit: String = ""): Double {
        if (metricKey == GoalEngine.METRIC_STEPS_DAILY && unit.equals("steps", ignoreCase = true)) {
            return 5_000.0
        }
        if (metricKey == GoalEngine.METRIC_HYDRATION_ML && unit.equals("mL", ignoreCase = true)) {
            return 250.0
        }
        if (metricKey == GoalEngine.METRIC_MINDFUL_MINUTES && unit.equals("days", ignoreCase = true)) {
            return 1.0
        }
        catalogByKey[metricKey]?.let { return it.step }
        return when (metricKey) {
            GoalEngine.METRIC_BODY_AGE, GoalEngine.METRIC_VO2_MAX, GoalEngine.METRIC_WEIGHT -> 0.5
            GoalEngine.METRIC_RESTING_HR -> 1.0
            GoalEngine.METRIC_STRESS_AVG -> 0.1
            else -> 1.0
        }
    }

    /** Clamp [target] into [targetBounds] and round cleanly to avoid floating-point drift. */
    fun clampTarget(target: Double, metricKey: String, kind: String, unit: String = ""): Double {
        val bounds = targetBounds(metricKey, kind, unit)
        val clamped = target.coerceIn(bounds.start, bounds.endInclusive)
        return round(clamped * 100.0) / 100.0
    }

    /** Validate a brand-new goal prior to inserting into Room. */
    fun validateNewGoal(
        metricKey: String,
        kind: String,
        target: Double,
        unit: String,
        title: String,
        existingGoals: List<GoalRow>,
        maxActive: Int = MAX_ACTIVE_GOALS,
    ): ValidationResult {
        val errors = ArrayList<ValidationError>()

        if (title.isBlank()) {
            errors.add(ValidationError.BlankTitle)
        }
        if (metricKey !in GoalEngine.SUPPORTED_METRIC_KEYS) {
            errors.add(ValidationError.UnsupportedMetric(metricKey))
        }
        validateTargetValue(metricKey, kind, target, unit, errors)

        val liveGoals = existingGoals.filter { it.status != GoalRow.STATUS_ARCHIVED }
        if (liveGoals.size >= maxActive) {
            errors.add(ValidationError.ActiveGoalCapReached(maxActive))
        }
        val duplicate = liveGoals.firstOrNull {
            it.metricKey == metricKey && it.kind.equals(kind, ignoreCase = true)
        }
        if (duplicate != null) {
            errors.add(ValidationError.DuplicateActiveGoal(duplicate.title, kind))
        }

        return ValidationResult(errors)
    }

    /** Validate an edited goal (excludes [goalId] from duplicate check and active-cap check). */
    fun validateEditedGoal(
        goalId: String,
        metricKey: String,
        kind: String,
        target: Double,
        unit: String,
        title: String,
        existingGoals: List<GoalRow>,
    ): ValidationResult {
        val errors = ArrayList<ValidationError>()

        if (title.isBlank()) {
            errors.add(ValidationError.BlankTitle)
        }
        if (metricKey !in GoalEngine.SUPPORTED_METRIC_KEYS) {
            errors.add(ValidationError.UnsupportedMetric(metricKey))
        }
        validateTargetValue(metricKey, kind, target, unit, errors)

        val duplicate = existingGoals.firstOrNull {
            it.id != goalId &&
                it.status != GoalRow.STATUS_ARCHIVED &&
                it.metricKey == metricKey &&
                it.kind.equals(kind, ignoreCase = true)
        }
        if (duplicate != null) {
            errors.add(ValidationError.DuplicateActiveGoal(duplicate.title, kind))
        }

        return ValidationResult(errors)
    }

    private fun validateTargetValue(
        metricKey: String,
        kind: String,
        target: Double,
        unit: String,
        errors: MutableList<ValidationError>,
    ) {
        if (!target.isFinite() || target <= 0.0) {
            errors.add(ValidationError.InvalidTarget)
            return
        }
        val bounds = targetBounds(metricKey, kind, unit)
        if (target < bounds.start - 1e-9 || target > bounds.endInclusive + 1e-9) {
            errors.add(
                ValidationError.OutOfRange(
                    min = bounds.start,
                    max = bounds.endInclusive,
                    unit = unit.ifBlank { specFor(metricKey)?.unit.orEmpty() },
                ),
            )
        }
    }

    // MARK: - Unit conversion helpers (D2-02)

    fun kmToMiles(km: Double): Double = km / KM_PER_MILE
    fun milesToKm(miles: Double): Double = miles * KM_PER_MILE

    fun kgToLbs(kg: Double): Double = kg * LBS_PER_KG
    fun lbsToKg(lbs: Double): Double = lbs / LBS_PER_KG

    fun mlToFlOz(ml: Double): Double = ml / ML_PER_FL_OZ
    fun flOzToMl(flOz: Double): Double = flOz * ML_PER_FL_OZ

    /** Convert a stored SI target into the user's display unit (metric or imperial). */
    fun displayTarget(
        valueSi: Double,
        metricKey: String,
        unit: String,
        imperialDistance: Boolean,
        imperialBody: Boolean,
    ): Double = when {
        metricKey == GoalEngine.METRIC_DISTANCE_KM && imperialDistance ->
            round(kmToMiles(valueSi) * 10.0) / 10.0
        metricKey == GoalEngine.METRIC_WEIGHT && imperialBody ->
            round(kgToLbs(valueSi) * 10.0) / 10.0
        metricKey == GoalEngine.METRIC_HYDRATION_ML && unit.equals("mL", ignoreCase = true) && imperialBody ->
            round(mlToFlOz(valueSi) * 10.0) / 10.0
        else -> valueSi
    }

    /** Convert a user-entered display target back into canonical SI storage units. */
    fun toSiTarget(
        displayValue: Double,
        metricKey: String,
        unit: String,
        imperialDistance: Boolean,
        imperialBody: Boolean,
    ): Double = when {
        metricKey == GoalEngine.METRIC_DISTANCE_KM && imperialDistance ->
            round(milesToKm(displayValue) * 100.0) / 100.0
        metricKey == GoalEngine.METRIC_WEIGHT && imperialBody ->
            round(lbsToKg(displayValue) * 100.0) / 100.0
        metricKey == GoalEngine.METRIC_HYDRATION_ML && unit.equals("mL", ignoreCase = true) && imperialBody ->
            round(flOzToMl(displayValue) * 10.0) / 10.0
        else -> displayValue
    }

    /** Display unit label respecting the user's metric/imperial preference. */
    fun displayUnitLabel(
        metricKey: String,
        unit: String,
        imperialDistance: Boolean,
        imperialBody: Boolean,
    ): String = when {
        metricKey == GoalEngine.METRIC_DISTANCE_KM && imperialDistance -> "mi"
        metricKey == GoalEngine.METRIC_WEIGHT && imperialBody -> "lb"
        metricKey == GoalEngine.METRIC_HYDRATION_ML && unit.equals("mL", ignoreCase = true) && imperialBody -> "fl oz"
        else -> unit.ifBlank { specFor(metricKey)?.unit.orEmpty() }
    }

    /** Format a target value cleanly for steppers (e.g. `150`, `2,500`, `7.5`). */
    fun formatTargetDisplay(value: Double): String {
        if (!value.isFinite()) return "—"
        val roundedInt = round(value)
        return if (abs(value - roundedInt) < 1e-6) {
            String.format(java.util.Locale.getDefault(), "%,d", roundedInt.toLong())
        } else {
            String.format(java.util.Locale.getDefault(), "%.1f", value)
        }
    }
}
