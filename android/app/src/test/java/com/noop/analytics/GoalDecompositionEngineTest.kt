package com.noop.analytics

import com.noop.analytics.GoalDecompositionEngine.BodyAgeBaseline
import com.noop.analytics.GoalDecompositionEngine.BodyAgeDriverId
import com.noop.analytics.GoalDecompositionEngine.LongTermOutcomeId
import com.noop.analytics.GoalDecompositionEngine.OutcomePace
import com.noop.analytics.GoalDecompositionEngine.PushMode
import com.noop.analytics.GoalDecompositionEngine.RealismLevel
import com.noop.analytics.GoalDecompositionEngine.SideGoalId
import com.noop.data.GoalRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class GoalDecompositionEngineTest {

    private val fullBaseline = BodyAgeBaseline(
        currentBodyAge = 34.0,
        calendarAge = 40,
        sixMonthAgoBodyAge = 36.6,
        currentVo2Max = 47.4,
        currentWeeklyActivityHours = 4.1,
        currentRestingHr = 55.0,
        currentSleepRegularityPct = 56.0,
        currentHrvMs = 44.0,
    )

    @Test
    fun gainAt_appliesDiminishingReturnsOverlap() {
        val single = GoalDecompositionEngine.gainAt(setOf(BodyAgeDriverId.CARDIO_FITNESS), 10)
        assertEquals(0.80, single, 1e-6)

        val two = GoalDecompositionEngine.gainAt(
            setOf(BodyAgeDriverId.CARDIO_FITNESS, BodyAgeDriverId.SLEEP_REGULARITY),
            10,
        )
        // Raw = (0.08 + 0.045) * 10 = 1.25; overlap factor = 1 - 0.06 * 1 = 0.94 -> 1.175
        assertEquals(1.175, two, 1e-6)

        val allFive = GoalDecompositionEngine.gainAt(BodyAgeDriverId.entries.toSet(), 16)
        // Raw = (0.08 + 0.035 + 0.032 + 0.045 + 0.025) * 16 = 3.472; overlap = 1 - 0.24 = 0.76 -> 2.63872
        assertEquals(2.63872, allFive, 1e-5)
    }

    @Test
    fun easyMode_usesEightWeeksTopTwoDriversAndReturnsRange() {
        val drivers = GoalDecompositionEngine.defaultDriversFor(PushMode.EASY)
        assertEquals(2, drivers.size)
        assertTrue(BodyAgeDriverId.CARDIO_FITNESS in drivers)
        assertTrue(BodyAgeDriverId.SLEEP_REGULARITY in drivers)

        val res = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.EASY,
            selectedDrivers = drivers,
        )
        assertFalse(res.missingBaseline)
        assertEquals(8, res.weeks)
        assertEquals(RealismLevel.REALISTIC_STEADY, res.realism.level)
        assertFalse(res.realism.isFlagged)
        assertTrue(res.gainRange.lowYears < res.gainRange.pointYears)
        assertTrue(res.gainRange.pointYears < res.gainRange.highYears)
        assertTrue(res.gainRange.formattedDrop.contains("to"))
        assertNotNull(res.projectedAgeRange)
        assertTrue(res.projectedAgeRange!!.lowAge < res.projectedAgeRange!!.highAge)
        assertTrue(res.paceCaveat.contains("Typical pace; people differ"))
        assertEquals(GoalDecompositionEngine.CAVEAT_NOT_MEDICAL_ADVICE, res.medicalDisclaimer)
    }

    @Test
    fun steadyMode_usesTwelveWeeksTopThreeDrivers() {
        val drivers = GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY)
        assertEquals(3, drivers.size)

        val res = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.STEADY,
            selectedDrivers = drivers,
        )
        assertEquals(12, res.weeks)
        assertEquals(RealismLevel.REALISTIC_STEADY, res.realism.level)
        assertFalse(res.realism.isFlagged)
        assertTrue(res.weeksRange.lowWeeks < res.weeks)
        assertTrue(res.weeksRange.highWeeks > res.weeks)
    }

    @Test
    fun hardMode_usesSixteenWeeksAllFiveDrivers() {
        val drivers = GoalDecompositionEngine.defaultDriversFor(PushMode.HARD)
        assertEquals(5, drivers.size)

        val res = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.HARD,
            selectedDrivers = drivers,
        )
        assertEquals(16, res.weeks)
        assertEquals(RealismLevel.REALISTIC_COMMITTED, res.realism.level)
        assertFalse(res.realism.isFlagged)
        // Sleep regularity projection capped at 90%
        val sleepProj = res.driverProjections.first { it.driver == BodyAgeDriverId.SLEEP_REGULARITY }
        assertEquals(80.0, sleepProj.projectedValue!!, 1e-6)
    }

    @Test
    fun customMode_solvesWeeksAndFlagsStretchTargets() {
        val drivers = GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY)

        // Modest 1.5-year drop -> realistic (<= 24 weeks)
        val modest = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.CUSTOM,
            selectedDrivers = drivers,
            customTargetAge = 32.5,
        )
        assertTrue(modest.weeks in 4..24)
        assertFalse(modest.realism.isFlagged)

        // Aggressive 6-year drop -> flagged as STRETCH
        val aggressive = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.CUSTOM,
            selectedDrivers = drivers,
            customTargetAge = 28.0,
        )
        assertEquals(RealismLevel.STRETCH, aggressive.realism.level)
        assertTrue(aggressive.realism.isFlagged)
        assertTrue(aggressive.weeks > 24)

        // Below 20-year floor -> flagged as STRETCH
        val belowFloor = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.CUSTOM,
            selectedDrivers = drivers,
            customTargetAge = 18.0,
        )
        assertEquals(RealismLevel.STRETCH, belowFloor.realism.level)
        assertTrue(belowFloor.realism.isFlagged)
    }

    @Test
    fun zeroDriversSelected_isFlagged() {
        val res = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.STEADY,
            selectedDrivers = emptySet(),
        )
        assertEquals(RealismLevel.NONE_SELECTED, res.realism.level)
        assertTrue(res.realism.isFlagged)
        assertEquals(0.0, res.gainRange.pointYears, 1e-6)
    }

    @Test
    fun missingBaseline_neverFabricatesNumbers() {
        val empty = BodyAgeBaseline(currentBodyAge = null, calendarAge = 38)
        val res = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = empty,
            mode = PushMode.STEADY,
            selectedDrivers = GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY),
        )
        assertTrue(res.missingBaseline)
        assertNull(res.projectedAgeRange)
        assertTrue(res.realism.isFlagged)
        assertTrue(res.driverProjections.all { it.currentValue == null && it.projectedValue == null })
    }

    @Test
    fun deterministicTemplates_allMapToSupportedGoalEngineMetricKeys() {
        val allTemplates = GoalDecompositionEngine.DRIVER_TEMPLATES.values.flatten() +
            GoalDecompositionEngine.SIDE_GOAL_TEMPLATES.values +
            GoalDecompositionEngine.OUTCOME_TEMPLATES.values.flatten()

        assertTrue(allTemplates.isNotEmpty())
        for (tmpl in allTemplates) {
            assertTrue(
                "Template ${tmpl.id} uses unsupported metricKey ${tmpl.metricKey}",
                tmpl.metricKey in GoalEngine.SUPPORTED_METRIC_KEYS,
            )
            assertEquals(GoalRow.CADENCE_WEEKLY, tmpl.cadence)
        }
    }

    @Test
    fun buildGetYoungerGoalRows_persistsParentAndDeduplicatedChildren() {
        val drivers = GoalDecompositionEngine.defaultDriversFor(PushMode.STEADY)
        val plan = GoalDecompositionEngine.evaluateGetYoungerPlan(
            baseline = fullBaseline,
            mode = PushMode.STEADY,
            selectedDrivers = drivers,
        )
        val allIds = GoalDecompositionEngine.DRIVER_TEMPLATES.values.flatten().map { it.id }.toSet()
        val disabledOne = allIds - "cardio_intervals"
        val today = LocalDate.of(2026, 12, 17)

        val bundle = GoalDecompositionEngine.buildGetYoungerGoalRows(
            plan = plan,
            enabledTemplateIds = disabledOne,
            selectedSideGoals = setOf(SideGoalId.HYDRATION),
            reviewDay = DayOfWeek.SUNDAY,
            today = today,
            nowEpochSec = 1_797_500_000L,
            parentId = "parent-test-1",
        )

        assertEquals(GoalRow.KIND_LONG, bundle.parent.kind)
        assertEquals(GoalRow.CADENCE_LONG, bundle.parent.cadence)
        assertEquals(GoalRow.MODE_STEADY, bundle.parent.mode)
        assertEquals(GoalEngine.METRIC_BODY_AGE, bundle.parent.metricKey)
        assertEquals(today.toString(), bundle.parent.startDate)
        assertEquals(today.plusWeeks(12).toString(), bundle.parent.endDate)

        // 3 drivers * 2 templates = 6, minus 1 disabled = 5, plus 1 hydration side goal = 6 unique metrics
        assertEquals(6, bundle.children.size)
        assertTrue(bundle.children.all { it.kind == GoalRow.KIND_WEEKLY })
        assertTrue(bundle.children.all { it.parentGoalId == "parent-test-1" })
        assertTrue(bundle.children.none { it.id.contains("cardio_intervals") })
        assertEquals(bundle.children.size, bundle.children.map { it.metricKey }.distinct().size)
    }

    @Test
    fun evaluateLongTermOutcome_flagsUnrealisticAndBuildsGoalRows() {
        // Realistic resting HR drop: 55 -> 52 bpm
        val realistic = GoalDecompositionEngine.evaluateLongTermOutcome(
            outcome = LongTermOutcomeId.RESTING_HR,
            currentValue = 55.0,
            targetValue = 52.0,
            pace = OutcomePace.STEADY,
        )
        assertFalse(realistic.realism.isFlagged)
        assertTrue(realistic.weeksRange.lowWeeks < realistic.weeksRange.highWeeks)

        // Unrealistic resting HR drop: 55 -> 40 bpm (15 bpm drop > maxRealisticChange 8)
        val unrealistic = GoalDecompositionEngine.evaluateLongTermOutcome(
            outcome = LongTermOutcomeId.RESTING_HR,
            currentValue = 55.0,
            targetValue = 40.0,
            pace = OutcomePace.HARD,
        )
        assertEquals(RealismLevel.STRETCH, unrealistic.realism.level)
        assertTrue(unrealistic.realism.isFlagged)

        // Wrong direction for VO2 max (higher is better, 47 -> 44)
        val reversed = GoalDecompositionEngine.evaluateLongTermOutcome(
            outcome = LongTermOutcomeId.VO2_MAX,
            currentValue = 47.0,
            targetValue = 44.0,
            pace = OutcomePace.STEADY,
        )
        assertTrue(reversed.realism.isFlagged)

        // Build rows for Weight outcome
        val weightEval = GoalDecompositionEngine.evaluateLongTermOutcome(
            outcome = LongTermOutcomeId.WEIGHT,
            currentValue = 82.0,
            targetValue = 78.0,
            pace = OutcomePace.EASY,
        )
        val enabled = GoalDecompositionEngine.templatesForPlan(LongTermOutcomeId.WEIGHT, 82.0, 78.0).map { it.id }.toSet()
        val bundle = GoalDecompositionEngine.buildLongTermGoalRows(
            evaluation = weightEval,
            enabledTemplateIds = enabled,
            today = LocalDate.of(2026, 12, 17),
            parentId = "parent-weight-1",
        )
        assertEquals(GoalRow.KIND_LONG, bundle.parent.kind)
        assertEquals(GoalEngine.METRIC_WEIGHT, bundle.parent.metricKey)
        assertEquals(GoalRow.MODE_EASY, bundle.parent.mode)
        assertEquals(5, bundle.children.size)
        assertTrue(bundle.children.all { it.parentGoalId == "parent-weight-1" && it.kind == GoalRow.KIND_WEEKLY })
    }

    @Test
    fun `weight plans grow with the size of the target`() {
        fun plan(target: Double) = GoalDecompositionEngine.evaluateLongTermOutcome(
            outcome = LongTermOutcomeId.WEIGHT, currentValue = 90.0, targetValue = target, pace = OutcomePace.STEADY,
        )
        fun habits(target: Double) =
            GoalDecompositionEngine.templatesForPlan(LongTermOutcomeId.WEIGHT, 90.0, target).size

        assertEquals("6–12 weeks", plan(87.0).weeksRange.formatted)
        assertEquals("12–20 weeks", plan(85.0).weeksRange.formatted)
        assertEquals("24–40 weeks", plan(80.0).weeksRange.formatted)
        assertEquals(listOf(3, 5, 6), listOf(habits(87.0), habits(85.0), habits(80.0)))
    }

    @Test
    fun `every long-term plan is longer and has more habits for a bigger target`() {
        // current, then a small, a medium and a large target for each outcome
        val cases = mapOf(
            LongTermOutcomeId.BODY_AGE to listOf(40.0, 38.0, 36.0, 34.0),
            LongTermOutcomeId.RESTING_HR to listOf(62.0, 59.0, 56.0, 52.0),
            LongTermOutcomeId.VO2_MAX to listOf(40.0, 42.0, 45.0, 47.0),
            LongTermOutcomeId.WEIGHT to listOf(90.0, 87.0, 83.0, 80.0),
            LongTermOutcomeId.SLEEP_RHYTHM to listOf(55.0, 65.0, 75.0, 80.0),
            LongTermOutcomeId.STRESS to listOf(1.5, 1.2, 0.9, 0.7),
        )
        assertEquals(LongTermOutcomeId.entries.toSet(), cases.keys)
        for ((outcome, values) in cases) {
            val current = values.first()
            val plans = values.drop(1).map { target ->
                val weeks = GoalDecompositionEngine.evaluateLongTermOutcome(
                    outcome = outcome, currentValue = current, targetValue = target, pace = OutcomePace.STEADY,
                ).weeksRange.nominalWeeks
                weeks to GoalDecompositionEngine.templatesForPlan(outcome, current, target).size
            }
            assertTrue("$outcome weeks $plans", plans[0].first < plans[1].first && plans[1].first < plans[2].first)
            assertTrue("$outcome habits $plans", plans[0].second < plans[1].second && plans[1].second < plans[2].second)
        }
    }
}
