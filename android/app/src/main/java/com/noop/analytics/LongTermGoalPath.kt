package com.noop.analytics

import com.noop.data.GoalRow
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * A long-term goal's route (`GoalDetail.dc.html`): where it started, how far along the weeks are, how far the value
 * has moved toward the target, and the waypoints on the way. Every value is the goal engine's own [GoalEngine.measure]
 * over a week, so the route reads the same numbers as the goal card.
 */
object LongTermGoalPath {

    /** How many days before the start date are read for the starting value. */
    private const val START_WINDOW_DAYS = 14L

    data class Waypoint(
        val value: Double,
        val due: LocalDate,
        /** The last day of the first week whose value reached [value]; null while it has not. */
        val reachedOn: LocalDate?,
        val isSummit: Boolean,
    )

    data class Route(
        val start: LocalDate,
        val end: LocalDate,
        /** The value over the two weeks up to [start], else the first week after it; null with no data yet. */
        val startValue: Double?,
        val currentValue: Double?,
        /** 1-based week of the plan today, at most [totalWeeks]. */
        val weekNumber: Int,
        val totalWeeks: Int,
        val weeksLeft: Int,
        /** Elapsed share of the plan's days, 0..1. */
        val timeFraction: Float,
        /** Share of the way from [startValue] to the target, 0..1; 0 without both values. */
        val progressFraction: Float,
        val status: GoalEngine.PaceStatus,
        val waypoints: List<Waypoint>,
    ) {
        /** The change since the start, in the goal's unit; null without both values. */
        val moved: Double? get() = if (startValue != null && currentValue != null) currentValue - startValue else null
    }

    fun route(
        goal: GoalRow,
        sources: GoalEngine.GoalDataSources,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
        paused: Boolean = false,
        waypointCount: Int = 3,
    ): Route {
        val bounds = GoalEngine.currentPeriodBounds(goal, today)
        val start = bounds.start
        val end = bounds.end
        val totalDays = bounds.totalDays
        val totalWeeks = ((totalDays + 6) / 7).coerceAtLeast(1)
        val elapsed = ChronoUnit.DAYS.between(start, today).toInt()
        val weekNumber = (elapsed / 7 + 1).coerceIn(1, totalWeeks)

        val weekly = weeklyValues(goal, sources, start, minOf(today, end), zoneId)
        val before = GoalEngine.measure(goal, GoalEngine.PeriodBounds(start.minusDays(START_WINDOW_DAYS), start), sources, zoneId)
        val startValue = before.value?.takeIf { before.hasData } ?: weekly.firstOrNull()?.second
        val now = GoalEngine.measure(goal, GoalEngine.PeriodBounds(today.minusDays(START_WINDOW_DAYS), today), sources, zoneId)
        val currentValue = now.value?.takeIf { now.hasData }

        val lower = goal.comparator == GoalRow.COMP_LTE
        fun meets(v: Double, mark: Double) = if (lower) v <= mark else v >= mark
        val met = currentValue != null && meets(currentValue, goal.target)
        val progress = if (currentValue != null && startValue != null) {
            GoalEngine.progressFraction(currentValue, goal.target, goal.comparator, baseline = startValue)
        } else {
            0f
        }
        val timeFraction = GoalEngine.paceFraction(bounds, today)
        val status = GoalEngine.derivePaceStatus(
            hasData = currentValue != null && startValue != null,
            paused = paused || goal.status == GoalRow.STATUS_PAUSED,
            met = met,
            progress = progress,
            pace = timeFraction,
        )

        val waypoints = if (startValue == null || waypointCount < 1) {
            emptyList()
        } else {
            (1..waypointCount).map { k ->
                val mark = startValue + (goal.target - startValue) * k / waypointCount
                val due = start.plusDays(((totalDays - 1).toLong() * k) / waypointCount)
                Waypoint(
                    value = mark,
                    due = due,
                    reachedOn = weekly.firstOrNull { meets(it.second, mark) }?.first,
                    isSummit = k == waypointCount,
                )
            }
        }

        return Route(
            start = start,
            end = end,
            startValue = startValue,
            currentValue = currentValue,
            weekNumber = weekNumber,
            totalWeeks = totalWeeks,
            weeksLeft = GoalEngine.weeksLeft(bounds, today),
            timeFraction = timeFraction,
            progressFraction = progress,
            status = status,
            waypoints = waypoints,
        )
    }

    /** Each whole week from [from], as (its last day, the goal's value over that week), for weeks with data. */
    private fun weeklyValues(
        goal: GoalRow,
        sources: GoalEngine.GoalDataSources,
        from: LocalDate,
        to: LocalDate,
        zoneId: ZoneId,
    ): List<Pair<LocalDate, Double>> {
        val out = ArrayList<Pair<LocalDate, Double>>()
        var weekEnd = from.plusDays(6)
        while (!weekEnd.isAfter(to)) {
            val m = GoalEngine.measure(goal, GoalEngine.PeriodBounds(weekEnd.minusDays(6), weekEnd), sources, zoneId)
            val v = m.value
            if (m.hasData && v != null) out += weekEnd to v
            weekEnd = weekEnd.plusDays(7)
        }
        return out
    }
}
