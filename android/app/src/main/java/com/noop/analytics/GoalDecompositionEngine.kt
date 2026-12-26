package com.noop.analytics

import com.noop.data.GoalRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Deterministic goal decomposition, achievable-gain range model, and reviewed sub-activity template
 * engine for Ridge-S10 (`GoalSetup.dc.html` & `GoalNew.dc.html`).
 *
 * Design invariants (D2-16, D2-17):
 *  - **Ranges, never guaranteed point outcomes (D2-16):** Every projected body-age change and
 *    timeline is expressed as a range (`low..high`) alongside [CAVEAT_TYPICAL_PACE].
 *  - **Fixed, reviewed deterministic templates (D2-17):** Weekly sub-activities come exclusively
 *    from the static template tables in this object (never LLM/model-written), and every plan
 *    carries [CAVEAT_NOT_MEDICAL_ADVICE].
 *  - **Never fabricate baseline data:** When body age or an outcome's baseline reading is missing,
 *    the engine exposes an explicit missing-data state rather than inventing numbers.
 *  - **Unrealistic targets are flagged, not silently accepted:** Excessive drops, extreme weekly
 *    horizons (`> 24 weeks`), or zero selected drivers are surfaced as [RealismLevel.STRETCH] or
 *    [RealismLevel.NONE_SELECTED].
 */
object GoalDecompositionEngine {

    // MARK: - Required caveats (D2-16, D2-17)

    const val CAVEAT_TYPICAL_PACE =
        "Typical pace; people differ. Ridge re-checks every week, and no end number is promised."

    const val CAVEAT_OVERLAP_AND_PACE =
        "Changes overlap, so the plan's total is less than the rows added up. Typical pace; people differ. Ridge re-checks every week."

    const val CAVEAT_NOT_MEDICAL_ADVICE =
        "Guidance, not medical advice."

    const val WEIGHT_SAFETY_NOTE =
        "Weight goals never suggest eating less than a safe floor, and the number can be hidden in Settings."

    // MARK: - Model constants (ported from GoalSetup.dc.html)

    /** Diminishing-returns overlap penalty per additional concurrent driver (`1 - 0.06 * (n - 1)`). */
    const val OVERLAP_PENALTY_PER_EXTRA_DRIVER = 0.06

    /** Minimum overlap multiplier floor so adding drivers never turns negative. */
    const val MIN_OVERLAP_MULTIPLIER = 0.50

    /** Half-width of the achievable-gain range around the typical point estimate (±20%). */
    const val RANGE_HALF_SPREAD_FRACTION = 0.20

    /** Minimum and maximum weeks solved for "My age goal" (`GoalSetup.dc.html`). */
    const val MIN_CUSTOM_WEEKS = 4
    const val MAX_CUSTOM_WEEKS = 40

    /** Weeks threshold above which a target is flagged as a stretch (`GoalSetup.dc.html`: `> 24`). */
    const val STRETCH_WEEKS_THRESHOLD = 24

    /** Maximum single-plan body-age drop (years) considered realistic without a stretch warning. */
    const val MAX_REALISTIC_DROP_YEARS = 5.0

    /** Hard floor for body-age targets (matches [FitnessAgeEngine.minAge]). */
    const val MIN_BODY_AGE_TARGET = FitnessAgeEngine.minAge

    // MARK: - Body-age drivers (`GoalSetup.dc.html`)

    enum class BodyAgeDriverId(
        val title: String,
        val shortTitle: String,
        val unit: String,
        /** Typical weekly metric change rate in canonical units. */
        val weeklyRate: Double,
        val decimalPlaces: Int,
        val rateDescription: String,
        /** Typical body-age years improved per week when this driver is worked on. */
        val gainYearsPerWeek: Double,
        val colorHex: Long,
        val metricKey: String,
        /** Optional ceiling (e.g. sleep regularity capped at 90%). */
        val maxProjectionValue: Double? = null,
        /** Optional floor (e.g. resting HR floored at 42 bpm). */
        val minProjectionValue: Double? = null,
    ) {
        CARDIO_FITNESS(
            title = "Cardio fitness (VO₂ max)",
            shortTitle = "Cardio fitness",
            unit = "ml/kg/min",
            weeklyRate = 0.25,
            decimalPlaces = 1,
            rateDescription = "about 0.25 ml/kg/min a week",
            gainYearsPerWeek = 0.08,
            colorHex = 0xFF6BA1FD,
            metricKey = GoalEngine.METRIC_VO2_MAX,
            maxProjectionValue = 75.0,
        ),
        WEEKLY_ACTIVITY(
            title = "Weekly activity",
            shortTitle = "Weekly activity",
            unit = "h a week",
            weeklyRate = 0.08,
            decimalPlaces = 1,
            rateDescription = "about 5 more minutes a week",
            gainYearsPerWeek = 0.035,
            colorHex = 0xFF6BA1FD,
            metricKey = GoalEngine.METRIC_ACTIVE_MINUTES,
            maxProjectionValue = 14.0,
        ),
        RESTING_HR(
            title = "Resting heart rate",
            shortTitle = "Resting heart rate",
            unit = "bpm",
            weeklyRate = -0.25,
            decimalPlaces = 0,
            rateDescription = "about 1 bpm every 4 weeks",
            gainYearsPerWeek = 0.032,
            colorHex = 0xFFFF8198,
            metricKey = GoalEngine.METRIC_RESTING_HR,
            minProjectionValue = 42.0,
        ),
        SLEEP_REGULARITY(
            title = "Sleep regularity",
            shortTitle = "Sleep regularity",
            unit = "%",
            weeklyRate = 1.5,
            decimalPlaces = 0,
            rateDescription = "about 1.5 points more regular each week",
            gainYearsPerWeek = 0.045,
            colorHex = 0xFF59ECAA,
            metricKey = GoalEngine.METRIC_SLEEP_REGULARITY,
            maxProjectionValue = 90.0,
        ),
        HRV_FOR_AGE(
            title = "HRV for your age",
            shortTitle = "HRV for your age",
            unit = "ms",
            weeklyRate = 0.35,
            decimalPlaces = 0,
            rateDescription = "about 1 ms every 3 weeks",
            gainYearsPerWeek = 0.025,
            colorHex = 0xFFB8A3FF,
            metricKey = GoalEngine.METRIC_MINDFUL_MINUTES,
            maxProjectionValue = 120.0,
        ),
    }

    /** Priority ranking for mode auto-selection (`GoalSetup.dc.html`: `RANK = [0, 3, 2, 1, 4]`). */
    val DEFAULT_DRIVER_RANK: List<BodyAgeDriverId> = listOf(
        BodyAgeDriverId.CARDIO_FITNESS,
        BodyAgeDriverId.SLEEP_REGULARITY,
        BodyAgeDriverId.RESTING_HR,
        BodyAgeDriverId.WEEKLY_ACTIVITY,
        BodyAgeDriverId.HRV_FOR_AGE,
    )

    // MARK: - Push modes (`GoalSetup.dc.html` Step 3)

    enum class PushMode(
        val title: String,
        val goalRowMode: String,
        val defaultWeeks: Int,
        val defaultDriverCount: Int,
        val subtitle: String,
        val paceLabel: String,
    ) {
        EASY(
            title = "Easy",
            goalRowMode = GoalRow.MODE_EASY,
            defaultWeeks = 8,
            defaultDriverCount = 2,
            subtitle = "8 weeks · 2 changes",
            paceLabel = "Easy",
        ),
        STEADY(
            title = "Steady",
            goalRowMode = GoalRow.MODE_STEADY,
            defaultWeeks = 12,
            defaultDriverCount = 3,
            subtitle = "12 weeks · 3 changes",
            paceLabel = "Steady",
        ),
        HARD(
            title = "Hard",
            goalRowMode = GoalRow.MODE_HARD,
            defaultWeeks = 16,
            defaultDriverCount = 5,
            subtitle = "16 weeks · every change",
            paceLabel = "Hard",
        ),
        CUSTOM(
            title = "My age goal",
            goalRowMode = GoalRow.MODE_CUSTOM,
            defaultWeeks = 0,
            defaultDriverCount = 0,
            subtitle = "Pick a body age",
            paceLabel = "Goal-led",
        ),
    }

    /** Return the top-ranked drivers for [mode] (`Easy` -> 2, `Steady` -> 3, `Hard` -> 5). */
    fun defaultDriversFor(mode: PushMode): Set<BodyAgeDriverId> = when (mode) {
        PushMode.EASY -> DEFAULT_DRIVER_RANK.take(2).toCollection(LinkedHashSet())
        PushMode.STEADY -> DEFAULT_DRIVER_RANK.take(3).toCollection(LinkedHashSet())
        PushMode.HARD -> DEFAULT_DRIVER_RANK.toCollection(LinkedHashSet())
        PushMode.CUSTOM -> DEFAULT_DRIVER_RANK.take(3).toCollection(LinkedHashSet())
    }

    // MARK: - Side goals (`GoalSetup.dc.html` Step 5)

    enum class SideGoalId(val label: String) {
        WEIGHT("Weight"),
        DAILY_STEPS("Daily steps"),
        HYDRATION("Hydration"),
        MINDFULNESS("Mindfulness"),
        DISTANCE("Weekly distance"),
    }

    // MARK: - Other long-term goal categories (`GoalNew.dc.html`)

    enum class LongTermOutcomeId(
        val title: String,
        val lowerName: String,
        val metricKey: String,
        val comparator: String,
        val canonicalUnit: String,
        val step: Double,
        /** `-1` means lower is better (`LTE`), `+1` means higher is better (`GTE`). */
        val direction: Int,
        val defaultStepDelta: Double,
        val colorHex: Long,
        /** Typical weeks for Easy / Steady / Hard paces (`GoalNew.dc.html`). */
        val easyWeeks: Int,
        val steadyWeeks: Int,
        val hardWeeks: Int,
        /** Maximum realistic single-plan magnitude change before flagging as a stretch. */
        val maxRealisticChange: Double,
        val minAllowedTarget: Double,
        val maxAllowedTarget: Double,
    ) {
        BODY_AGE(
            title = "Body age",
            lowerName = "body age",
            metricKey = GoalEngine.METRIC_BODY_AGE,
            comparator = GoalRow.COMP_LTE,
            canonicalUnit = "years",
            step = 1.0,
            direction = -1,
            defaultStepDelta = -3.0,
            colorHex = 0xFF59ECAA,
            easyWeeks = 26,
            steadyWeeks = 16,
            hardWeeks = 10,
            maxRealisticChange = 5.0,
            minAllowedTarget = 20.0,
            maxAllowedTarget = 80.0,
        ),
        RESTING_HR(
            title = "Resting HR",
            lowerName = "resting heart rate",
            metricKey = GoalEngine.METRIC_RESTING_HR,
            comparator = GoalRow.COMP_LTE,
            canonicalUnit = "bpm",
            step = 1.0,
            direction = -1,
            defaultStepDelta = -3.0,
            colorHex = 0xFFFF8198,
            easyWeeks = 20,
            steadyWeeks = 12,
            hardWeeks = 8,
            maxRealisticChange = 8.0,
            minAllowedTarget = 40.0,
            maxAllowedTarget = 100.0,
        ),
        VO2_MAX(
            title = "VO₂ max",
            lowerName = "VO₂ max",
            metricKey = GoalEngine.METRIC_VO2_MAX,
            comparator = GoalRow.COMP_GTE,
            canonicalUnit = "ml/kg/min",
            step = 1.0,
            direction = 1,
            defaultStepDelta = 3.0,
            colorHex = 0xFF6BA1FD,
            easyWeeks = 24,
            steadyWeeks = 14,
            hardWeeks = 9,
            maxRealisticChange = 6.0,
            minAllowedTarget = 20.0,
            maxAllowedTarget = 80.0,
        ),
        WEIGHT(
            title = "Weight",
            lowerName = "weight",
            metricKey = GoalEngine.METRIC_WEIGHT,
            comparator = GoalRow.COMP_LTE,
            canonicalUnit = "kg",
            step = 1.0,
            direction = -1,
            defaultStepDelta = -3.0,
            colorHex = 0xFFFFB45E,
            easyWeeks = 20,
            steadyWeeks = 12,
            hardWeeks = 8,
            maxRealisticChange = 10.0,
            minAllowedTarget = 40.0,
            maxAllowedTarget = 200.0,
        ),
        SLEEP_RHYTHM(
            title = "Sleep rhythm",
            lowerName = "sleep regularity",
            metricKey = GoalEngine.METRIC_SLEEP_REGULARITY,
            comparator = GoalRow.COMP_GTE,
            canonicalUnit = "%",
            step = 2.0,
            direction = 1,
            defaultStepDelta = 14.0,
            colorHex = 0xFF59ECAA,
            easyWeeks = 8,
            steadyWeeks = 5,
            hardWeeks = 3,
            maxRealisticChange = 25.0,
            minAllowedTarget = 40.0,
            maxAllowedTarget = 95.0,
        ),
        STRESS(
            title = "Stress",
            lowerName = "daytime stress",
            metricKey = GoalEngine.METRIC_STRESS_AVG,
            comparator = GoalRow.COMP_LTE,
            canonicalUnit = "avg",
            step = 0.1,
            direction = -1,
            defaultStepDelta = -0.3,
            colorHex = 0xFFE8C46A,
            easyWeeks = 10,
            steadyWeeks = 6,
            hardWeeks = 4,
            maxRealisticChange = 1.0,
            minAllowedTarget = 0.2,
            maxAllowedTarget = 3.0,
        );

        fun weeksForPace(pace: OutcomePace): Int = when (pace) {
            OutcomePace.EASY -> easyWeeks
            OutcomePace.STEADY -> steadyWeeks
            OutcomePace.HARD -> hardWeeks
        }
    }

    enum class OutcomePace(
        val title: String,
        val goalRowMode: String,
        val description: String,
    ) {
        EASY("Easy", GoalRow.MODE_EASY, "Small changes, more weeks."),
        STEADY("Steady", GoalRow.MODE_STEADY, "The usual pace for these habits."),
        HARD("Hard", GoalRow.MODE_HARD, "Fewer weeks. Harder to keep."),
    }

    // MARK: - Fixed, reviewed deterministic template table (D2-17)

    /**
     * One reviewed, deterministic weekly sub-activity template.
     * Every template maps to one of S8's canonical [GoalEngine.SUPPORTED_METRIC_KEYS] so progress
     * evaluates automatically from on-device Room data without model-generated plans.
     */
    data class SubActivityTemplate(
        val id: String,
        val title: String,
        val why: String,
        val sourceLabel: String,
        val metricKey: String,
        val comparator: String,
        val target: Double,
        val unit: String,
        val cadence: String = GoalRow.CADENCE_WEEKLY,
        val colorHex: Long,
        val autoTracked: Boolean = true,
    )

    private val TMPL_INTERVALS = SubActivityTemplate(
        id = "cardio_intervals",
        title = "One interval session a week",
        why = "VO₂ max responds to short, hard efforts.",
        sourceLabel = "From workouts · auto",
        metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
        comparator = GoalRow.COMP_GTE,
        target = 1.0,
        unit = "sessions",
        colorHex = 0xFF6BA1FD,
    )

    private val TMPL_STEADY_CARDIO = SubActivityTemplate(
        id = "cardio_steady_45",
        title = "A 45-minute steady run or ride",
        why = "Steady aerobic duration builds stroke volume and endurance.",
        sourceLabel = "From workouts · auto",
        metricKey = GoalEngine.METRIC_ACTIVE_MINUTES,
        comparator = GoalRow.COMP_GTE,
        target = 45.0,
        unit = "min",
        colorHex = 0xFF6BA1FD,
    )

    private val TMPL_ZONE2_150 = SubActivityTemplate(
        id = "activity_zone2_150",
        title = "150 easy aerobic minutes a week",
        why = "Zone 2 work lowers resting heart rate over weeks.",
        sourceLabel = "From workouts · auto",
        metricKey = GoalEngine.METRIC_ZONE2_MINUTES,
        comparator = GoalRow.COMP_GTE,
        target = 150.0,
        unit = "min",
        colorHex = 0xFF6BA1FD,
    )

    private val TMPL_STRENGTH_2X = SubActivityTemplate(
        id = "activity_strength_2x",
        title = "Two strength sessions a week",
        why = "Resistance training preserves muscle and metabolic health.",
        sourceLabel = "From workouts and lifts · auto",
        metricKey = GoalEngine.METRIC_STRENGTH_SESSIONS,
        comparator = GoalRow.COMP_GTE,
        target = 2.0,
        unit = "sessions",
        colorHex = 0xFF6BA1FD,
    )

    private val TMPL_EFFORT_4D = SubActivityTemplate(
        id = "rhr_effort_4d",
        title = "Effort in target, 4 of 7 days",
        why = "Keeps weekly load steady instead of spiky.",
        sourceLabel = "From Effort · auto",
        metricKey = GoalEngine.METRIC_EFFORT_TARGET_DAYS,
        comparator = GoalRow.COMP_GTE,
        target = 4.0,
        unit = "days",
        colorHex = 0xFF6BA1FD,
    )

    private val TMPL_REST_DAYS_2 = SubActivityTemplate(
        id = "rhr_rest_2d",
        title = "Two recovery days a week",
        why = "Scheduled recovery lets resting heart rate settle downward.",
        sourceLabel = "From daily load · auto",
        metricKey = GoalEngine.METRIC_REST_DAYS,
        comparator = GoalRow.COMP_GTE,
        target = 2.0,
        unit = "days",
        colorHex = 0xFFFF8198,
    )

    private val TMPL_BEDTIME_REGULAR = SubActivityTemplate(
        id = "sleep_regularity_75",
        title = "Bedtime within 30 min, 5 nights",
        why = "A regular bedtime is the strongest sleep lever in your own data.",
        sourceLabel = "From sleep · auto",
        metricKey = GoalEngine.METRIC_SLEEP_REGULARITY,
        comparator = GoalRow.COMP_GTE,
        target = 75.0,
        unit = "%",
        colorHex = 0xFF59ECAA,
    )

    private val TMPL_SLEEP_7H_5N = SubActivityTemplate(
        id = "sleep_7h_5n",
        title = "7+ hours asleep, 5 nights a week",
        why = "Consistent sleep duration anchors circadian rhythm and recovery.",
        sourceLabel = "From sleep · auto",
        metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
        comparator = GoalRow.COMP_GTE,
        target = 5.0,
        unit = "nights",
        colorHex = 0xFF59ECAA,
    )

    private val TMPL_MINDFUL_70M = SubActivityTemplate(
        id = "hrv_mindful_10m",
        title = "10 mindful minutes a day",
        why = "Linked with lower blood pressure and calmer autonomic tone in trials.",
        sourceLabel = "From Mindfulness · auto",
        metricKey = GoalEngine.METRIC_MINDFUL_MINUTES,
        comparator = GoalRow.COMP_GTE,
        target = 70.0,
        unit = "min",
        colorHex = 0xFF58D7C9,
    )

    private val TMPL_STEPS_5D = SubActivityTemplate(
        id = "steps_8k_5d",
        title = "8,000 steps, 5 days a week",
        why = "Steady daily movement supports cardiovascular tone and weight stability.",
        sourceLabel = "From steps · auto",
        metricKey = GoalEngine.METRIC_STEPS_DAILY,
        comparator = GoalRow.COMP_GTE,
        target = 5.0,
        unit = "days",
        colorHex = 0xFFA6DC7E,
    )

    private val TMPL_HYDRATION_5D = SubActivityTemplate(
        id = "hydration_2500_5d",
        title = "2.5 L hydration, 5 days a week",
        why = "Consistent fluid intake supports recovery and resting heart rate.",
        sourceLabel = "From Hydration · auto",
        metricKey = GoalEngine.METRIC_HYDRATION_ML,
        comparator = GoalRow.COMP_GTE,
        target = 5.0,
        unit = "days",
        colorHex = 0xFF79C7F5,
    )

    private val TMPL_DISTANCE_20KM = SubActivityTemplate(
        id = "distance_20km_wk",
        title = "20 km weekly distance",
        why = "Tracks total weekly running, walking, or cycling volume.",
        sourceLabel = "From workouts · auto",
        metricKey = GoalEngine.METRIC_DISTANCE_KM,
        comparator = GoalRow.COMP_GTE,
        target = 20.0,
        unit = "km",
        colorHex = 0xFF6BA1FD,
    )

    /** Reviewed deterministic mapping: Body-age driver -> weekly sub-activities (D2-17). */
    private val TMPL_PROTEIN_5D = SubActivityTemplate(
        id = "food_protein_5d",
        title = "Protein at most meals, 5 days",
        why = "20 g or more a meal helps keep muscle while weight comes down.",
        sourceLabel = "From Nutrition · auto",
        metricKey = GoalEngine.METRIC_PROTEIN_DAYS,
        comparator = GoalRow.COMP_GTE,
        target = 5.0,
        unit = "days",
        colorHex = 0xFFFFB45E,
    )

    private val TMPL_CALORIE_GOAL_5D = SubActivityTemplate(
        id = "calorie_goal_5d",
        title = "Hit your calorie goal 5 days a week",
        why = "A steady, modest deficit works better than skipping meals. The range is set from your age and sex, with a safe floor.",
        sourceLabel = "From Nutrition · auto",
        metricKey = GoalEngine.METRIC_CALORIE_GOAL_DAYS,
        comparator = GoalRow.COMP_GTE,
        target = 5.0,
        unit = "days",
        colorHex = 0xFFFFB45E,
    )

    val DRIVER_TEMPLATES: Map<BodyAgeDriverId, List<SubActivityTemplate>> = mapOf(
        BodyAgeDriverId.CARDIO_FITNESS to listOf(TMPL_INTERVALS, TMPL_STEADY_CARDIO),
        BodyAgeDriverId.WEEKLY_ACTIVITY to listOf(TMPL_ZONE2_150, TMPL_STRENGTH_2X),
        BodyAgeDriverId.RESTING_HR to listOf(TMPL_EFFORT_4D, TMPL_REST_DAYS_2),
        BodyAgeDriverId.SLEEP_REGULARITY to listOf(TMPL_BEDTIME_REGULAR, TMPL_SLEEP_7H_5N),
        BodyAgeDriverId.HRV_FOR_AGE to listOf(TMPL_MINDFUL_70M, TMPL_STEPS_5D),
    )

    /** Reviewed deterministic mapping: optional side goal -> weekly sub-activity (D2-17). */
    val SIDE_GOAL_TEMPLATES: Map<SideGoalId, SubActivityTemplate> = mapOf(
        SideGoalId.WEIGHT to TMPL_STEPS_5D,
        SideGoalId.DAILY_STEPS to TMPL_STEPS_5D,
        SideGoalId.HYDRATION to TMPL_HYDRATION_5D,
        SideGoalId.MINDFULNESS to TMPL_MINDFUL_70M,
        SideGoalId.DISTANCE to TMPL_DISTANCE_20KM,
    )

    /**
     * One long-term outcome's owner-approved table. A target is small up to [smallUpTo], medium up to
     * [mediumUpTo] and large beyond; [weeks] has a range for each, and [habits] what each size adds.
     */
    private class PlanTable(
        val smallUpTo: Double,
        val mediumUpTo: Double,
        val weeks: List<IntRange>,
        val habits: List<List<SubActivityTemplate>>,
    ) {
        /** 0 small, 1 medium, 2 large; the slack absorbs sums such as 1.5 - 1.2. */
        fun size(change: Double): Int = when {
            change <= smallUpTo + 1e-6 -> 0
            change <= mediumUpTo + 1e-6 -> 1
            else -> 2
        }
    }

    private val PLAN_TABLES: Map<LongTermOutcomeId, PlanTable> = mapOf(
        LongTermOutcomeId.BODY_AGE to PlanTable(
            2.0, 4.0, listOf(8..16, 16..28, 28..52),
            listOf(
                listOf(TMPL_BEDTIME_REGULAR, TMPL_ZONE2_150),
                listOf(TMPL_EFFORT_4D, TMPL_MINDFUL_70M),
                listOf(TMPL_STRENGTH_2X, TMPL_STEPS_5D),
            ),
        ),
        LongTermOutcomeId.RESTING_HR to PlanTable(
            3.0, 6.0, listOf(8..16, 16..24, 24..40),
            listOf(
                listOf(TMPL_BEDTIME_REGULAR, TMPL_ZONE2_150),
                listOf(TMPL_MINDFUL_70M, TMPL_REST_DAYS_2),
                listOf(TMPL_EFFORT_4D, TMPL_HYDRATION_5D),
            ),
        ),
        LongTermOutcomeId.VO2_MAX to PlanTable(
            2.0, 5.0, listOf(8..16, 16..28, 28..52),
            listOf(
                listOf(TMPL_ZONE2_150, TMPL_INTERVALS),
                listOf(TMPL_EFFORT_4D, TMPL_STEADY_CARDIO),
                listOf(TMPL_STRENGTH_2X, TMPL_BEDTIME_REGULAR),
            ),
        ),
        // Weight's weeks come from the kilograms (see weightWeeks); only its sizes and habits are read here.
        LongTermOutcomeId.WEIGHT to PlanTable(
            3.0, 7.0, listOf(6..12, 12..24, 24..52),
            listOf(
                listOf(TMPL_PROTEIN_5D, TMPL_CALORIE_GOAL_5D, TMPL_ZONE2_150),
                listOf(TMPL_STEPS_5D, TMPL_STRENGTH_2X),
                listOf(TMPL_BEDTIME_REGULAR),
            ),
        ),
        LongTermOutcomeId.SLEEP_RHYTHM to PlanTable(
            10.0, 20.0, listOf(4..8, 8..12, 12..20),
            listOf(
                listOf(TMPL_BEDTIME_REGULAR),
                listOf(TMPL_SLEEP_7H_5N),
                listOf(TMPL_MINDFUL_70M),
            ),
        ),
        LongTermOutcomeId.STRESS to PlanTable(
            0.3, 0.6, listOf(4..8, 8..12, 12..20),
            listOf(
                listOf(TMPL_MINDFUL_70M, TMPL_BEDTIME_REGULAR),
                listOf(TMPL_ZONE2_150),
                listOf(TMPL_SLEEP_7H_5N, TMPL_REST_DAYS_2),
            ),
        ),
    )

    /** Every habit an outcome can offer, at whatever size of target. */
    val OUTCOME_TEMPLATES: Map<LongTermOutcomeId, List<SubActivityTemplate>> =
        PLAN_TABLES.mapValues { (_, table) -> table.habits.flatten() }

    fun templatesForDriver(driver: BodyAgeDriverId): List<SubActivityTemplate> =
        DRIVER_TEMPLATES[driver].orEmpty()

    fun templatesForOutcome(outcome: LongTermOutcomeId): List<SubActivityTemplate> =
        OUTCOME_TEMPLATES[outcome].orEmpty()

    // MARK: - Plans by size of target (owner-approved tables)

    private const val FASTEST_KG_A_WEEK = 0.5
    private const val SLOWEST_KG_A_WEEK = 0.25

    /** How far [target] is from [current] the right way; a typical step when there is no reading yet. */
    private fun plannedChange(outcome: LongTermOutcomeId, current: Double?, target: Double): Double =
        current?.takeIf { it.isFinite() }?.let { (target - it) * outcome.direction } ?: abs(outcome.defaultStepDelta)

    /** Weeks a loss of [lossKg] takes at 0.25 to 0.5 kg a week, kept inside its row of the table. */
    fun weightWeeks(lossKg: Double): IntRange {
        val table = PLAN_TABLES.getValue(LongTermOutcomeId.WEIGHT)
        val band = table.weeks[table.size(lossKg)]
        val low = (lossKg / FASTEST_KG_A_WEEK).roundToInt().coerceIn(band.first, band.last)
        val high = (lossKg / SLOWEST_KG_A_WEEK).roundToInt().coerceIn(band.first, band.last)
        return low..high
    }

    /** The habits a plan offers: they grow with the size of the target. */
    fun templatesForPlan(outcome: LongTermOutcomeId, current: Double?, target: Double): List<SubActivityTemplate> {
        val table = PLAN_TABLES.getValue(outcome)
        return table.habits.take(table.size(plannedChange(outcome, current, target)) + 1).flatten()
    }

    /** Lookup a reviewed sub-activity template by its [templateId] across all static tables. */
    fun templateById(templateId: String): SubActivityTemplate? =
        DRIVER_TEMPLATES.values.flatten().firstOrNull { it.id == templateId }
            ?: OUTCOME_TEMPLATES.values.flatten().firstOrNull { it.id == templateId }
            ?: SIDE_GOAL_TEMPLATES.values.firstOrNull { it.id == templateId }

    /** Deterministic fallback description lookup by [metricKey] for goals saved without an explicit description. */
    fun defaultDescriptionForMetric(metricKey: String): String? =
        DRIVER_TEMPLATES.values.flatten().firstOrNull { it.metricKey == metricKey }?.why
            ?: OUTCOME_TEMPLATES.values.flatten().firstOrNull { it.metricKey == metricKey }?.why
            ?: SIDE_GOAL_TEMPLATES.values.firstOrNull { it.metricKey == metricKey }?.why

    // MARK: - Baseline & evaluation models

    /**
     * Real on-device baseline readings for the Get Younger wizard.
     * Any null field indicates missing data — the engine never fabricates values.
     */
    data class BodyAgeBaseline(
        val currentBodyAge: Double? = null,
        val calendarAge: Int? = null,
        val sixMonthAgoBodyAge: Double? = null,
        val currentVo2Max: Double? = null,
        val currentWeeklyActivityHours: Double? = null,
        val currentRestingHr: Double? = null,
        val currentSleepRegularityPct: Double? = null,
        val currentHrvMs: Double? = null,
        /** Optional per-driver current year impact (negative = younger, positive = older). */
        val driverYearImpacts: Map<BodyAgeDriverId, Double> = emptyMap(),
        val readiness: FitnessAgeReadiness? = null,
    ) {
        val hasBodyAge: Boolean
            get() = currentBodyAge != null && currentBodyAge.isFinite() && currentBodyAge > 0.0

        fun currentMetricValue(driver: BodyAgeDriverId): Double? = when (driver) {
            BodyAgeDriverId.CARDIO_FITNESS -> currentVo2Max
            BodyAgeDriverId.WEEKLY_ACTIVITY -> currentWeeklyActivityHours
            BodyAgeDriverId.RESTING_HR -> currentRestingHr
            BodyAgeDriverId.SLEEP_REGULARITY -> currentSleepRegularityPct
            BodyAgeDriverId.HRV_FOR_AGE -> currentHrvMs
        }?.takeIf { it.isFinite() && it > 0.0 }
    }

    /** Achievable-gain range in years (D2-16: always display a range, never a single guarantee). */
    data class GainRange(
        val lowYears: Double,
        val highYears: Double,
        val pointYears: Double,
    ) {
        val formattedDrop: String
            get() = if (highYears <= 0.05) {
                "0.0 yr"
            } else {
                String.format(Locale.US, "−%.1f to −%.1f yr", lowYears, highYears)
            }
    }

    /** Projected ending body-age range (lowAge = best end of range, highAge = conservative end). */
    data class ProjectedAgeRange(
        val lowAge: Double,
        val highAge: Double,
    ) {
        val formatted: String
            get() = String.format(Locale.US, "%.1f–%.1f", lowAge, highAge)

        val formattedWhole: String
            get() = "${lowAge.roundToInt()}–${highAge.roundToInt()}"
    }

    /** Projected timeline range in weeks (e.g. `10–14 weeks`). */
    data class WeeksRange(
        val lowWeeks: Int,
        val highWeeks: Int,
        val nominalWeeks: Int,
    ) {
        val formatted: String
            get() = if (lowWeeks == highWeeks) "$nominalWeeks weeks" else "$lowWeeks–$highWeeks weeks"
    }

    enum class RealismLevel {
        NONE_SELECTED,
        REALISTIC_STEADY,
        REALISTIC_COMMITTED,
        STRETCH,
    }

    data class RealismAssessment(
        val level: RealismLevel,
        val chipLabel: String,
        val detailNote: String,
    ) {
        val isFlagged: Boolean
            get() = level == RealismLevel.STRETCH || level == RealismLevel.NONE_SELECTED
    }

    data class DriverProjection(
        val driver: BodyAgeDriverId,
        val selected: Boolean,
        val currentValue: Double?,
        val projectedValue: Double?,
        val individualGainRange: GainRange,
    )

    data class GetYoungerPlanResult(
        val missingBaseline: Boolean,
        val mode: PushMode,
        val selectedDrivers: Set<BodyAgeDriverId>,
        val weeks: Int,
        val weeksRange: WeeksRange,
        val gainRange: GainRange,
        val projectedAgeRange: ProjectedAgeRange?,
        val requestedTargetAge: Double?,
        val realism: RealismAssessment,
        val driverProjections: List<DriverProjection>,
        val paceCaveat: String = CAVEAT_TYPICAL_PACE,
        val overlapCaveat: String = CAVEAT_OVERLAP_AND_PACE,
        val medicalDisclaimer: String = CAVEAT_NOT_MEDICAL_ADVICE,
    )

    data class LongTermOutcomeEvaluation(
        val outcome: LongTermOutcomeId,
        val currentValue: Double?,
        val targetValue: Double,
        val pace: OutcomePace,
        val weeksRange: WeeksRange,
        val realism: RealismAssessment,
        val paceCaveat: String = CAVEAT_TYPICAL_PACE,
        val medicalDisclaimer: String = CAVEAT_NOT_MEDICAL_ADVICE,
    )

    /** Persisted Room entities produced by a completed wizard (`R2-S10-05`). */
    data class GoalPlanBundle(
        val parent: GoalRow,
        val children: List<GoalRow>,
        val reviewDay: DayOfWeek,
    ) {
        val allRows: List<GoalRow> get() = listOf(parent) + children
    }

    // MARK: - Core achievable-gain math (R2-S10-02)

    /**
     * Port of `GoalSetup.dc.html`'s `gainAt(set, w)`:
     * sums `driver.gainYearsPerWeek * weeks` across [selectedDrivers] and applies the diminishing-
     * returns overlap factor `1 - 0.06 * (n - 1)` when `n > 1`.
     */
    fun gainAt(selectedDrivers: Set<BodyAgeDriverId>, weeks: Int): Double {
        if (selectedDrivers.isEmpty() || weeks <= 0) return 0.0
        val raw = selectedDrivers.sumOf { it.gainYearsPerWeek * weeks }
        val n = selectedDrivers.size
        val overlapFactor = if (n > 1) {
            (1.0 - OVERLAP_PENALTY_PER_EXTRA_DRIVER * (n - 1)).coerceAtLeast(MIN_OVERLAP_MULTIPLIER)
        } else {
            1.0
        }
        return raw * overlapFactor
    }

    /** Convert a typical point gain into a ±20% achievable range (D2-16). */
    fun gainRangeFor(pointGainYears: Double): GainRange {
        val safe = pointGainYears.coerceAtLeast(0.0)
        val low = safe * (1.0 - RANGE_HALF_SPREAD_FRACTION)
        val high = safe * (1.0 + RANGE_HALF_SPREAD_FRACTION)
        return GainRange(lowYears = low, highYears = high, pointYears = safe)
    }

    /** Convert a nominal week count into a ±20% likely week range (minimum 1 week spread when >= 4w). */
    fun weeksRangeFor(nominalWeeks: Int): WeeksRange {
        val w = nominalWeeks.coerceAtLeast(1)
        val delta = maxOf(1, (w * RANGE_HALF_SPREAD_FRACTION).roundToInt())
        val low = (w - delta).coerceAtLeast(1)
        val high = w + delta
        return WeeksRange(lowWeeks = low, highWeeks = high, nominalWeeks = w)
    }

    /**
     * The rows to archive when [incoming] is saved, so that there is only ever one long-term goal: every other live
     * long-term goal and the weekly habits under it.
     */
    fun supersededBy(existing: List<GoalRow>, incoming: List<GoalRow>): List<GoalRow> {
        val keep = incoming.mapTo(HashSet()) { it.id }
        if (incoming.none { it.kind == GoalRow.KIND_LONG }) return emptyList()
        val old = existing.filter {
            it.kind == GoalRow.KIND_LONG && it.status != GoalRow.STATUS_ARCHIVED && it.id !in keep
        }
        return existing
            .filter { row ->
                row.id !in keep && row.status != GoalRow.STATUS_ARCHIVED &&
                    old.any { row.id == it.id || row.parentGoalId == it.id }
            }
            .map { it.copy(status = GoalRow.STATUS_ARCHIVED) }
    }

    /**
     * The rows to archive so that only the newest live long-term goal is left, with its habits: data saved before the
     * one-at-a-time rule (12.3) can hold two or more.
     */
    fun extraLongTermGoals(existing: List<GoalRow>): List<GoalRow> {
        val live = existing.filter { it.kind == GoalRow.KIND_LONG && it.status != GoalRow.STATUS_ARCHIVED }
        if (live.size < 2) return emptyList()
        val newest = live.maxWith(compareBy<GoalRow>({ it.createdAt }, { it.updatedAt }, { it.id }))
        return supersededBy(existing, listOf(newest))
    }

    /**
     * Solve how many weeks in `[MIN_CUSTOM_WEEKS, MAX_CUSTOM_WEEKS]` are needed for
     * [selectedDrivers] to reach `neededDropYears` at a typical pace (`GoalSetup.dc.html`).
     */
    fun solveCustomWeeks(selectedDrivers: Set<BodyAgeDriverId>, neededDropYears: Double): Int {
        if (selectedDrivers.isEmpty()) return MIN_CUSTOM_WEEKS
        if (neededDropYears <= 0.0) return MIN_CUSTOM_WEEKS
        var wk = MIN_CUSTOM_WEEKS
        while (wk < MAX_CUSTOM_WEEKS && gainAt(selectedDrivers, wk) < neededDropYears) {
            wk += 1
        }
        return wk
    }

    /**
     * Evaluate the Get Younger wizard state and produce achievable-gain ranges, per-driver
     * projections, and realism/stretch flags.
     */
    fun evaluateGetYoungerPlan(
        baseline: BodyAgeBaseline,
        mode: PushMode,
        selectedDrivers: Set<BodyAgeDriverId>,
        customTargetAge: Double? = null,
    ): GetYoungerPlanResult {
        if (!baseline.hasBodyAge) {
            return GetYoungerPlanResult(
                missingBaseline = true,
                mode = mode,
                selectedDrivers = selectedDrivers,
                weeks = mode.defaultWeeks.takeIf { it > 0 } ?: 12,
                weeksRange = weeksRangeFor(mode.defaultWeeks.takeIf { it > 0 } ?: 12),
                gainRange = GainRange(0.0, 0.0, 0.0),
                projectedAgeRange = null,
                requestedTargetAge = customTargetAge,
                realism = RealismAssessment(
                    level = RealismLevel.NONE_SELECTED,
                    chipLabel = "Needs body age baseline",
                    detailNote = "Wear your strap for 4+ nights and set age and sex in Settings to compute body age.",
                ),
                driverProjections = BodyAgeDriverId.entries.map { d ->
                    DriverProjection(
                        driver = d,
                        selected = d in selectedDrivers,
                        currentValue = baseline.currentMetricValue(d),
                        projectedValue = null,
                        individualGainRange = GainRange(0.0, 0.0, 0.0),
                    )
                },
            )
        }

        val currentAge = baseline.currentBodyAge!!
        val requestedDrop = if (mode == PushMode.CUSTOM && customTargetAge != null) {
            (currentAge - customTargetAge).coerceAtLeast(0.0)
        } else {
            0.0
        }

        val weeks = when (mode) {
            PushMode.CUSTOM -> solveCustomWeeks(selectedDrivers, requestedDrop)
            else -> mode.defaultWeeks
        }

        val pointGain = gainAt(selectedDrivers, weeks)
        val gainRange = gainRangeFor(pointGain)
        val projectedAgeRange = ProjectedAgeRange(
            lowAge = (currentAge - gainRange.highYears).coerceAtLeast(MIN_BODY_AGE_TARGET),
            highAge = (currentAge - gainRange.lowYears).coerceAtLeast(MIN_BODY_AGE_TARGET),
        )

        val cannotReachCustomTarget = mode == PushMode.CUSTOM &&
            customTargetAge != null &&
            selectedDrivers.isNotEmpty() &&
            gainAt(selectedDrivers, MAX_CUSTOM_WEEKS) + 1e-6 < requestedDrop

        val belowFloorTarget = mode == PushMode.CUSTOM &&
            customTargetAge != null &&
            customTargetAge < MIN_BODY_AGE_TARGET

        val excessiveDrop = (mode == PushMode.CUSTOM && requestedDrop > MAX_REALISTIC_DROP_YEARS) ||
            pointGain > MAX_REALISTIC_DROP_YEARS

        val realism = when {
            selectedDrivers.isEmpty() -> RealismAssessment(
                level = RealismLevel.NONE_SELECTED,
                chipLabel = "Nothing ticked",
                detailNote = "Tick at least one change to see a realistic range.",
            )
            belowFloorTarget -> RealismAssessment(
                level = RealismLevel.STRETCH,
                chipLabel = "Unrealistic · below ${MIN_BODY_AGE_TARGET.roundToInt()} yr floor",
                detailNote = "Body age is bounded at ${MIN_BODY_AGE_TARGET.roundToInt()} years. Pick a closer target.",
            )
            cannotReachCustomTarget || excessiveDrop || (mode == PushMode.CUSTOM && weeks > STRETCH_WEEKS_THRESHOLD) ->
                RealismAssessment(
                    level = RealismLevel.STRETCH,
                    chipLabel = "A stretch · 6+ months",
                    detailNote = "At a typical pace this takes more than 24 weeks or a large shift. Consider a closer waypoint first.",
                )
            weeks <= 12 -> RealismAssessment(
                level = RealismLevel.REALISTIC_STEADY,
                chipLabel = "Realistic for most people",
                detailNote = CAVEAT_TYPICAL_PACE,
            )
            else -> RealismAssessment(
                level = RealismLevel.REALISTIC_COMMITTED,
                chipLabel = "Realistic, steady weeks",
                detailNote = CAVEAT_TYPICAL_PACE,
            )
        }

        val driverProjections = BodyAgeDriverId.entries.map { d ->
            val currentVal = baseline.currentMetricValue(d)
            val projectedVal = currentVal?.let { cur ->
                val raw = cur + d.weeklyRate * weeks
                val cappedHigh = d.maxProjectionValue?.let { minOf(raw, it) } ?: raw
                d.minProjectionValue?.let { maxOf(cappedHigh, it) } ?: cappedHigh
            }
            val indRange = gainRangeFor(d.gainYearsPerWeek * weeks)
            DriverProjection(
                driver = d,
                selected = d in selectedDrivers,
                currentValue = currentVal,
                projectedValue = projectedVal,
                individualGainRange = indRange,
            )
        }

        return GetYoungerPlanResult(
            missingBaseline = false,
            mode = mode,
            selectedDrivers = selectedDrivers,
            weeks = weeks,
            weeksRange = weeksRangeFor(weeks),
            gainRange = gainRange,
            projectedAgeRange = projectedAgeRange,
            requestedTargetAge = if (mode == PushMode.CUSTOM) customTargetAge else projectedAgeRange.lowAge,
            realism = realism,
            driverProjections = driverProjections,
        )
    }

    /**
     * Evaluate a `GoalNew` long-term outcome target + pace, returning a likely week range and
     * flagging unrealistic/stretch targets.
     */
    fun evaluateLongTermOutcome(
        outcome: LongTermOutcomeId,
        currentValue: Double?,
        targetValue: Double,
        pace: OutcomePace,
    ): LongTermOutcomeEvaluation {
        val actualDelta = plannedChange(outcome, currentValue, targetValue)
        val table = PLAN_TABLES.getValue(outcome)
        val size = table.size(actualDelta)
        // The table sets the length and the pace picks within it. A target already met keeps the usual length.
        val weeksRange = if (actualDelta > 0.0) {
            val span = if (outcome == LongTermOutcomeId.WEIGHT) weightWeeks(actualDelta) else table.weeks[size]
            val nominal = when (pace) {
                OutcomePace.EASY -> span.last
                OutcomePace.STEADY -> (span.first + span.last) / 2
                OutcomePace.HARD -> span.first
            }
            WeeksRange(lowWeeks = span.first, highWeeks = span.last, nominalWeeks = nominal)
        } else {
            weeksRangeFor(outcome.weeksForPace(pace))
        }

        val outOfBounds = targetValue < outcome.minAllowedTarget || targetValue > outcome.maxAllowedTarget
        val wrongDirection = currentValue != null && currentValue.isFinite() && actualDelta <= 0.0
        val realism = when {
            outOfBounds -> RealismAssessment(
                level = RealismLevel.STRETCH,
                chipLabel = "A stretch · outside typical range",
                detailNote = "Consider setting a closer first waypoint. $CAVEAT_TYPICAL_PACE",
            )
            wrongDirection -> RealismAssessment(
                level = RealismLevel.STRETCH,
                chipLabel = "Target is already met or reversed",
                detailNote = "Move the target in the direction you want ${outcome.lowerName} to go.",
            )
            size == 2 -> RealismAssessment(
                level = RealismLevel.STRETCH,
                chipLabel = "A big change · take it in stages",
                detailNote = "Aim for a first milestone, then set the next. $CAVEAT_TYPICAL_PACE",
            )
            weeksRange.nominalWeeks <= 12 -> RealismAssessment(
                level = RealismLevel.REALISTIC_STEADY,
                chipLabel = "Realistic for most people at this pace",
                detailNote = CAVEAT_TYPICAL_PACE,
            )
            else -> RealismAssessment(
                level = RealismLevel.REALISTIC_COMMITTED,
                chipLabel = "Realistic, with steady weeks",
                detailNote = CAVEAT_TYPICAL_PACE,
            )
        }

        return LongTermOutcomeEvaluation(
            outcome = outcome,
            currentValue = currentValue,
            targetValue = targetValue,
            pace = pace,
            weeksRange = weeksRange,
            realism = realism,
        )
    }

    // MARK: - Persistence builders (`R2-S10-05` -> S8 Room v45 `goal` table)

    /**
     * Build the parent `KIND_LONG` [GoalRow] and child `KIND_WEEKLY` [GoalRow]s for the Get Younger
     * wizard. Sub-activities are de-duplicated by `metricKey` while preserving deterministic order.
     */
    fun buildGetYoungerGoalRows(
        plan: GetYoungerPlanResult,
        enabledTemplateIds: Set<String>,
        selectedSideGoals: Set<SideGoalId> = emptySet(),
        reviewDay: DayOfWeek = DayOfWeek.SUNDAY,
        today: LocalDate = LocalDate.now(),
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        parentId: String = "goal-long-body-age-${UUID.randomUUID()}",
    ): GoalPlanBundle {
        val targetAge = plan.projectedAgeRange?.let { (it.lowAge + it.highAge) / 2.0 }
            ?: plan.requestedTargetAge
            ?: MIN_BODY_AGE_TARGET
        val roundedTarget = (targetAge * 10.0).roundToInt() / 10.0
        val endDate = today.plusWeeks(plan.weeks.toLong().coerceAtLeast(1L))

        val parent = GoalRow(
            id = parentId,
            kind = GoalRow.KIND_LONG,
            parentGoalId = null,
            title = "Get younger",
            metricKey = GoalEngine.METRIC_BODY_AGE,
            comparator = GoalRow.COMP_LTE,
            target = roundedTarget,
            unit = "years",
            cadence = GoalRow.CADENCE_LONG,
            mode = plan.mode.goalRowMode,
            startDate = today.toString(),
            endDate = endDate.toString(),
            status = GoalRow.STATUS_ACTIVE,
            sortOrder = 0,
            createdAt = nowEpochSec,
            updatedAt = nowEpochSec,
        )

        val templates = LinkedHashMap<String, SubActivityTemplate>()
        for (driver in plan.selectedDrivers) {
            for (tmpl in templatesForDriver(driver)) {
                if (tmpl.id in enabledTemplateIds && tmpl.metricKey !in templates) {
                    templates[tmpl.metricKey] = tmpl
                }
            }
        }
        for (side in selectedSideGoals) {
            val tmpl = SIDE_GOAL_TEMPLATES[side] ?: continue
            if (tmpl.metricKey !in templates) {
                templates[tmpl.metricKey] = tmpl
            }
        }

        val children = templates.values.mapIndexed { idx, tmpl ->
            GoalRow(
                id = "$parentId-sub-${tmpl.id}",
                kind = GoalRow.KIND_WEEKLY,
                parentGoalId = parentId,
                title = tmpl.title,
                metricKey = tmpl.metricKey,
                comparator = tmpl.comparator,
                target = tmpl.target,
                unit = tmpl.unit,
                cadence = tmpl.cadence,
                mode = plan.mode.goalRowMode,
                startDate = today.toString(),
                endDate = null,
                status = GoalRow.STATUS_ACTIVE,
                sortOrder = idx,
                createdAt = nowEpochSec,
                updatedAt = nowEpochSec,
            )
        }

        return GoalPlanBundle(parent = parent, children = children, reviewDay = reviewDay)
    }

    /**
     * Build the parent `KIND_LONG` [GoalRow] and child `KIND_WEEKLY` [GoalRow]s for the
     * `GoalNew` other-long-term-goal wizard.
     */
    fun buildLongTermGoalRows(
        evaluation: LongTermOutcomeEvaluation,
        enabledTemplateIds: Set<String>,
        reviewDay: DayOfWeek = DayOfWeek.SUNDAY,
        today: LocalDate = LocalDate.now(),
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        parentId: String = "goal-long-${evaluation.outcome.metricKey}-${UUID.randomUUID()}",
    ): GoalPlanBundle {
        val endDate = today.plusWeeks(evaluation.weeksRange.nominalWeeks.toLong().coerceAtLeast(1L))
        val parent = GoalRow(
            id = parentId,
            kind = GoalRow.KIND_LONG,
            parentGoalId = null,
            title = evaluation.outcome.title,
            metricKey = evaluation.outcome.metricKey,
            comparator = evaluation.outcome.comparator,
            target = evaluation.targetValue,
            unit = evaluation.outcome.canonicalUnit,
            cadence = GoalRow.CADENCE_LONG,
            mode = evaluation.pace.goalRowMode,
            startDate = today.toString(),
            endDate = endDate.toString(),
            status = GoalRow.STATUS_ACTIVE,
            sortOrder = 0,
            createdAt = nowEpochSec,
            updatedAt = nowEpochSec,
        )

        val templates = LinkedHashMap<String, SubActivityTemplate>()
        for (tmpl in templatesForPlan(evaluation.outcome, evaluation.currentValue, evaluation.targetValue)) {
            if (tmpl.id in enabledTemplateIds && tmpl.metricKey !in templates) {
                templates[tmpl.metricKey] = tmpl
            }
        }

        val children = templates.values.mapIndexed { idx, tmpl ->
            GoalRow(
                id = "$parentId-sub-${tmpl.id}",
                kind = GoalRow.KIND_WEEKLY,
                parentGoalId = parentId,
                title = tmpl.title,
                metricKey = tmpl.metricKey,
                comparator = tmpl.comparator,
                target = tmpl.target,
                unit = tmpl.unit,
                cadence = tmpl.cadence,
                mode = evaluation.pace.goalRowMode,
                startDate = today.toString(),
                endDate = null,
                status = GoalRow.STATUS_ACTIVE,
                sortOrder = idx,
                createdAt = nowEpochSec,
                updatedAt = nowEpochSec,
            )
        }

        return GoalPlanBundle(parent = parent, children = children, reviewDay = reviewDay)
    }
}
