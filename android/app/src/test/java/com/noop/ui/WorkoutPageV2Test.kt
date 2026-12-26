package com.noop.ui

import com.noop.data.WorkoutRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutPageV2Test {
    private fun row(start: Long, sport: String = "Running", source: String = "manual", metres: Double? = null) =
        WorkoutRow(deviceId = "my-whoop", startTs = start, endTs = start + 1800, sport = sport, source = source, distanceM = metres)

    @Test
    fun shapeFollowsWhereTheTimeWent() {
        assertEquals(WorkoutShape.HARD, workoutShape(listOf(1.0, 1.0, 2.0, 4.0, 2.0)))
        assertEquals(WorkoutShape.EASY, workoutShape(listOf(4.0, 2.0, 2.0, 1.0, 0.0)))
        assertEquals(WorkoutShape.MODERATE, workoutShape(listOf(1.0, 2.0, 5.0, 2.0, 0.0)))
        assertNull(workoutShape(listOf(0.0, 0.0, 0.0, 0.0, 0.0)))
    }

    @Test
    fun previousSessionIsTheLatestEarlierOneOfTheSameSport() {
        val rows = listOf(row(1_000), row(50_000, sport = "Walking"), row(20_000), row(90_000), row(200_000))
        assertEquals(20_000L, previousSameSport(rows, row(90_000))?.startTs)
        assertNull(previousSameSport(rows, row(1_000)))
    }

    @Test
    fun mergeOffersOnlyACloseMergeableNeighbour() {
        val target = row(10_000)
        assertEquals(13_000L, mergeNeighbour(listOf(target, row(13_000), row(40_000)), target)?.startTs)
        assertNull(mergeNeighbour(listOf(target, row(40_000)), target))
        assertNull(mergeNeighbour(listOf(target, row(13_000, source = "health-connect")), target))
    }

    @Test
    fun paceNeedsARealDistance() {
        assertEquals(360, paceSeconds(row(0, metres = 5_000.0), 1.0))
        assertNull(paceSeconds(row(0), 1.0))
        assertNull(paceSeconds(row(0, metres = 10.0), 1.0))
    }
}
