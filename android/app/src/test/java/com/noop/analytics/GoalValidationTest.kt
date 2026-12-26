package com.noop.analytics

import com.noop.data.GoalRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [GoalValidation] (`R2-S11-02`, `D2-02`). */
class GoalValidationTest {

    private fun sampleGoal(
        id: String = "g1",
        metricKey: String = GoalEngine.METRIC_WORKOUTS_COUNT,
        kind: String = GoalRow.KIND_WEEKLY,
        title: String = "Workouts",
        target: Double = 3.0,
        unit: String = "workouts",
        status: String = GoalRow.STATUS_ACTIVE,
    ) = GoalRow(
        id = id,
        kind = kind,
        title = title,
        metricKey = metricKey,
        target = target,
        unit = unit,
        cadence = if (kind == GoalRow.KIND_MONTHLY) GoalRow.CADENCE_MONTHLY else GoalRow.CADENCE_WEEKLY,
        startDate = "2026-12-07",
        status = status,
        createdAt = 1_700_000_000L,
        updatedAt = 1_700_000_000L,
    )

    @Test
    fun `all weekly and monthly catalog defaults pass validation`() {
        for (spec in GoalValidation.WEEKLY_MONTHLY_CATALOG) {
            val wk = GoalValidation.validateNewGoal(
                metricKey = spec.metricKey,
                kind = GoalRow.KIND_WEEKLY,
                target = spec.weeklyDefault,
                unit = spec.unit,
                title = spec.title,
                existingGoals = emptyList(),
            )
            assertTrue("Weekly default for ${spec.metricKey} should be valid: ${wk.firstMessage}", wk.isValid)

            val mo = GoalValidation.validateNewGoal(
                metricKey = spec.metricKey,
                kind = GoalRow.KIND_MONTHLY,
                target = spec.monthlyDefault,
                unit = spec.unit,
                title = spec.title,
                existingGoals = emptyList(),
            )
            assertTrue("Monthly default for ${spec.metricKey} should be valid: ${mo.firstMessage}", mo.isValid)
        }
    }

    @Test
    fun `negative zero NaN and infinite targets are blocked`() {
        val badTargets = listOf(-5.0, 0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        for (bad in badTargets) {
            val res = GoalValidation.validateNewGoal(
                metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
                kind = GoalRow.KIND_WEEKLY,
                target = bad,
                unit = "workouts",
                title = "Workouts",
                existingGoals = emptyList(),
            )
            assertFalse("Target $bad must be rejected", res.isValid)
            assertTrue(res.errors.any { it is GoalValidation.ValidationError.InvalidTarget })
        }
    }

    @Test
    fun `out of range targets are blocked for weekly and monthly`() {
        // Weekly sleep nights max is 7
        val tooManyNights = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            kind = GoalRow.KIND_WEEKLY,
            target = 8.0,
            unit = "nights",
            title = "Nights of enough sleep",
            existingGoals = emptyList(),
        )
        assertFalse(tooManyNights.isValid)
        assertTrue(tooManyNights.errors.any { it is GoalValidation.ValidationError.OutOfRange })

        // Monthly active minutes min is 30
        val tooFewActive = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_ACTIVE_MINUTES,
            kind = GoalRow.KIND_MONTHLY,
            target = 15.0,
            unit = "minutes",
            title = "Active minutes",
            existingGoals = emptyList(),
        )
        assertFalse(tooFewActive.isValid)
        assertTrue(tooFewActive.errors.any { it is GoalValidation.ValidationError.OutOfRange })
    }

    @Test
    fun `duplicate active goal for same metric and kind is blocked`() {
        val existing = listOf(sampleGoal(metricKey = GoalEngine.METRIC_WORKOUTS_COUNT, kind = GoalRow.KIND_WEEKLY))

        val dup = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
            kind = GoalRow.KIND_WEEKLY,
            target = 4.0,
            unit = "workouts",
            title = "Workouts",
            existingGoals = existing,
        )
        assertFalse(dup.isValid)
        assertTrue(dup.errors.any { it is GoalValidation.ValidationError.DuplicateActiveGoal })

        // Same metric with different kind (MONTHLY) IS allowed
        val differentKind = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
            kind = GoalRow.KIND_MONTHLY,
            target = 12.0,
            unit = "workouts",
            title = "Workouts",
            existingGoals = existing,
        )
        assertTrue(differentKind.isValid)
    }

    @Test
    fun `archived goal does not block creating a new goal with same metric and kind`() {
        val archived = listOf(
            sampleGoal(
                metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
                kind = GoalRow.KIND_WEEKLY,
                status = GoalRow.STATUS_ARCHIVED,
            ),
        )
        val res = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_WORKOUTS_COUNT,
            kind = GoalRow.KIND_WEEKLY,
            target = 3.0,
            unit = "workouts",
            title = "Workouts",
            existingGoals = archived,
        )
        assertTrue(res.isValid)
        assertNull(res.firstMessage)
    }

    @Test
    fun `active goal cap blocks exceeding MAX_ACTIVE_GOALS while ignoring archived`() {
        val full = (1..GoalValidation.MAX_ACTIVE_GOALS).map { idx ->
            sampleGoal(
                id = "g$idx",
                metricKey = "metric_$idx",
                kind = GoalRow.KIND_WEEKLY,
                title = "Goal $idx",
            )
        }
        val blocked = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_DISTANCE_KM,
            kind = GoalRow.KIND_WEEKLY,
            target = 20.0,
            unit = "km",
            title = "Distance",
            existingGoals = full,
        )
        assertFalse(blocked.isValid)
        assertTrue(blocked.errors.any { it is GoalValidation.ValidationError.ActiveGoalCapReached })

        // Archiving one frees a slot
        val withOneArchived = full.mapIndexed { i, g ->
            if (i == 0) g.copy(status = GoalRow.STATUS_ARCHIVED) else g
        }
        val allowed = GoalValidation.validateNewGoal(
            metricKey = GoalEngine.METRIC_DISTANCE_KM,
            kind = GoalRow.KIND_WEEKLY,
            target = 20.0,
            unit = "km",
            title = "Distance",
            existingGoals = withOneArchived,
        )
        assertTrue(allowed.isValid)
    }

    @Test
    fun `editing an existing goal ignores itself for duplicate check`() {
        val g1 = sampleGoal(id = "g1", metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H, kind = GoalRow.KIND_WEEKLY)
        val g2 = sampleGoal(id = "g2", metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H, kind = GoalRow.KIND_MONTHLY)

        val selfEdit = GoalValidation.validateEditedGoal(
            goalId = "g1",
            metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            kind = GoalRow.KIND_WEEKLY,
            target = 6.0,
            unit = "nights",
            title = "Nights of enough sleep",
            existingGoals = listOf(g1, g2),
        )
        assertTrue(selfEdit.isValid)

        // Switching g1 to MONTHLY collides with g2
        val collision = GoalValidation.validateEditedGoal(
            goalId = "g1",
            metricKey = GoalEngine.METRIC_SLEEP_NIGHTS_7H,
            kind = GoalRow.KIND_MONTHLY,
            target = 20.0,
            unit = "nights",
            title = "Nights of enough sleep",
            existingGoals = listOf(g1, g2),
        )
        assertFalse(collision.isValid)
        assertTrue(collision.errors.any { it is GoalValidation.ValidationError.DuplicateActiveGoal })
    }

    @Test
    fun `blank title and unsupported metric are rejected`() {
        val res = GoalValidation.validateNewGoal(
            metricKey = "nonexistent_metric",
            kind = GoalRow.KIND_WEEKLY,
            target = 5.0,
            unit = "days",
            title = "   ",
            existingGoals = emptyList(),
        )
        assertFalse(res.isValid)
        assertTrue(res.errors.any { it is GoalValidation.ValidationError.BlankTitle })
        assertTrue(res.errors.any { it is GoalValidation.ValidationError.UnsupportedMetric })
        assertNotNull(res.firstMessage)
    }

    @Test
    fun `unit conversions round-trip accurately for distance weight and hydration`() {
        val km = 20.0
        val miles = GoalValidation.kmToMiles(km)
        assertEquals(12.427, miles, 0.01)
        assertEquals(km, GoalValidation.milesToKm(miles), 0.001)

        val kg = 75.0
        val lbs = GoalValidation.kgToLbs(kg)
        assertEquals(165.35, lbs, 0.05)
        assertEquals(kg, GoalValidation.lbsToKg(lbs), 0.001)

        val displayMi = GoalValidation.displayTarget(
            valueSi = 16.09344,
            metricKey = GoalEngine.METRIC_DISTANCE_KM,
            unit = "km",
            imperialDistance = true,
            imperialBody = false,
        )
        assertEquals(10.0, displayMi, 0.05)
        assertEquals(
            "mi",
            GoalValidation.displayUnitLabel(GoalEngine.METRIC_DISTANCE_KM, "km", imperialDistance = true, imperialBody = false),
        )
        assertEquals(
            "km",
            GoalValidation.displayUnitLabel(GoalEngine.METRIC_DISTANCE_KM, "km", imperialDistance = false, imperialBody = false),
        )
        val backToKm = GoalValidation.toSiTarget(
            displayValue = 10.0,
            metricKey = GoalEngine.METRIC_DISTANCE_KM,
            unit = "km",
            imperialDistance = true,
            imperialBody = false,
        )
        assertEquals(16.09, backToKm, 0.02)
    }
}
