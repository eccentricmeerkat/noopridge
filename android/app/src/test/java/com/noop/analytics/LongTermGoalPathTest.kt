package com.noop.analytics

import com.noop.data.GoalRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LongTermGoalPathTest {
    private val zone = ZoneId.of("UTC")
    private val start = LocalDate.of(2026, 9, 15)

    private fun younger() = GoalRow(
        id = "lt", kind = GoalRow.KIND_LONG, title = "Get younger", metricKey = GoalEngine.METRIC_BODY_AGE,
        comparator = GoalRow.COMP_LTE, target = 31.0, unit = "years", cadence = GoalRow.CADENCE_LONG,
        startDate = start.toString(), endDate = start.plusWeeks(16).minusDays(1).toString(), createdAt = 0L, updatedAt = 0L,
    )

    /** Body age 34 a week before the start, falling 0.1 a week from the start. */
    private fun sources(until: LocalDate): GoalEngine.GoalDataSources {
        val byDay = LinkedHashMap<String, Double>()
        byDay[start.minusDays(7).toString()] = 34.0
        var d = start
        var week = 0
        while (!d.isAfter(until)) {
            byDay[d.toString()] = 34.0 - 0.1 * week - (if (d.isAfter(LocalDate.of(2026, 10, 10))) 0.5 else 0.0)
            d = d.plusDays(1)
            if (d.dayOfWeek == start.dayOfWeek) week++
        }
        return GoalEngine.GoalDataSources(bodyAgeByDay = byDay)
    }

    @Test fun weekFiveOfSixteenWithThreeWaypoints() {
        val today = LocalDate.of(2026, 10, 15)
        val r = LongTermGoalPath.route(younger(), sources(today), today, zone)
        assertEquals(34.0, r.startValue!!, 1e-9)
        assertEquals(5, r.weekNumber)
        assertEquals(16, r.totalWeeks)
        assertEquals(12, r.weeksLeft)
        assertEquals(listOf(33.0, 32.0, 31.0), r.waypoints.map { it.value })
        assertEquals(listOf(false, false, true), r.waypoints.map { it.isSummit })
        assertEquals(LocalDate.of(2027, 1, 4), r.waypoints.last().due)
        // 34 - 0.4 - 0.5 = 33.1 on 15 Oct: the first waypoint is not reached yet.
        assertNull(r.waypoints.first().reachedOn)
        assertEquals(-0.9, r.moved!!, 1e-9)
        assertEquals(0.3f, r.progressFraction, 1e-4f)
    }

    @Test fun aWaypointIsReachedOnTheLastDayOfTheWeekThatGotThere() {
        val today = LocalDate.of(2026, 11, 20)
        val r = LongTermGoalPath.route(younger(), sources(today), today, zone)
        // Week 6 (20..26 Oct) reads 34 - 0.5 - 0.5 = 33.0.
        assertEquals(LocalDate.of(2026, 10, 26), r.waypoints.first().reachedOn)
    }

    @Test fun noDataMeansNoWaypoints() {
        val today = LocalDate.of(2026, 10, 15)
        val r = LongTermGoalPath.route(younger(), GoalEngine.GoalDataSources(), today, zone)
        assertNull(r.startValue)
        assertEquals(emptyList<LongTermGoalPath.Waypoint>(), r.waypoints)
        assertEquals(GoalEngine.PaceStatus.NO_DATA, r.status)
    }
}
