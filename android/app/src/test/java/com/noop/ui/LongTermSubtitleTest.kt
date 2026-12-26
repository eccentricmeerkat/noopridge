package com.noop.ui

import com.noop.analytics.GoalEngine
import com.noop.analytics.LongTermGoalPath
import com.noop.data.DailyMetric
import com.noop.data.GoalRow
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The long-term card's "now → target" line agrees with the goal's own page. */
class LongTermSubtitleTest {

    @Test
    fun aGoalStartedTodayShowsTheRecentValueInWholeBeats() {
        val today = LocalDate.of(2026, 12, 20)
        val goal = GoalRow(
            id = "g", kind = GoalRow.KIND_LONG, title = "Resting HR", metricKey = GoalEngine.METRIC_RESTING_HR,
            comparator = GoalRow.COMP_LTE, target = 54.6, unit = "bpm", cadence = GoalRow.CADENCE_LONG,
            startDate = today.toString(), createdAt = 1L, updatedAt = 1L,
        )
        val sources = GoalEngine.GoalDataSources(dailyMetrics = listOf(DailyMetric("my-whoop", today.minusDays(2).toString(), restingHr = 59)))
        val progress = GoalEngine.evaluateGoal(goal, sources, today)
        val state = GoalsUiState(
            longTerm = listOf(progress),
            longTermRoute = LongTermGoalPath.route(goal, sources, today, ZoneId.of("UTC")),
            today = today,
        )

        assertEquals("59 → 55 bpm", formatLongTermSubtitle(progress, state))
    }
}
