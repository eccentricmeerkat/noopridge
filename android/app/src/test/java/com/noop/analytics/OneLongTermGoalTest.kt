package com.noop.analytics

import com.noop.data.GoalRow
import org.junit.Assert.assertEquals
import org.junit.Test

class OneLongTermGoalTest {
    private fun row(id: String, kind: String, parent: String? = null, created: Long = 0L, status: String = GoalRow.STATUS_ACTIVE) = GoalRow(
        id = id, kind = kind, parentGoalId = parent, title = id, metricKey = "steps_daily", target = 1.0,
        unit = "", cadence = GoalRow.CADENCE_WEEKLY, startDate = "2026-12-01", status = status, createdAt = created, updatedAt = created,
    )

    @Test fun aNewLongTermGoalRetiresTheOldOneAndItsHabitsOnly() {
        val existing = listOf(
            row("old", GoalRow.KIND_LONG),
            row("old-sub-walk", GoalRow.KIND_WEEKLY, parent = "old"),
            row("mine", GoalRow.KIND_WEEKLY),
        )
        val retired = GoalDecompositionEngine.supersededBy(existing, listOf(row("new", GoalRow.KIND_LONG)))
        assertEquals(listOf("old", "old-sub-walk"), retired.map { it.id })
        assertEquals(setOf(GoalRow.STATUS_ARCHIVED), retired.mapTo(HashSet()) { it.status })
    }

    @Test fun aWeeklyGoalRetiresNothing() {
        val existing = listOf(row("old", GoalRow.KIND_LONG))
        assertEquals(emptyList<GoalRow>(), GoalDecompositionEngine.supersededBy(existing, listOf(row("w", GoalRow.KIND_WEEKLY))))
    }

    @Test fun twoSavedLongTermGoalsKeepOnlyTheNewest() {
        val existing = listOf(
            row("younger", GoalRow.KIND_LONG, created = 100L),
            row("younger-sub-z2", GoalRow.KIND_WEEKLY, parent = "younger", created = 100L),
            row("weight", GoalRow.KIND_LONG, created = 200L),
            row("weight-sub-walk", GoalRow.KIND_WEEKLY, parent = "weight", created = 200L),
            row("ended", GoalRow.KIND_LONG, created = 300L, status = GoalRow.STATUS_ARCHIVED),
            row("mine", GoalRow.KIND_WEEKLY, created = 50L),
        )
        val retired = GoalDecompositionEngine.extraLongTermGoals(existing)
        assertEquals(listOf("younger", "younger-sub-z2"), retired.map { it.id })
    }

    @Test fun oneLongTermGoalIsLeftAlone() {
        val existing = listOf(row("younger", GoalRow.KIND_LONG), row("mine", GoalRow.KIND_WEEKLY))
        assertEquals(emptyList<GoalRow>(), GoalDecompositionEngine.extraLongTermGoals(existing))
    }
}
