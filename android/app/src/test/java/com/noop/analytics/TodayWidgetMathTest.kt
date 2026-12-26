package com.noop.analytics

import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import com.noop.data.StepSample
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-12a: the maths behind the Today widgets. */
class TodayWidgetMathTest {
    private val day = LocalDate.of(2026, 12, 23)

    @Test
    fun burnUpComparesWithAnEvenLine() {
        val wake = 1_000_000L
        val bed = wake + 16 * 3600
        val noon = wake + 8 * 3600
        val points = BurnUp.fitTo(BurnUp.cumulative(listOf(wake + 3600 to 3000.0, wake + 7200 to 2000.0)), 5000.0)
        val m = BurnUp.model(points, 5000.0, 8000.0, wake, bed, noon)
        assertEquals(0.5f, m.nowFraction, 1e-6f)
        assertEquals(1000.0, m.gap!!, 1e-6)
        assertEquals(BurnUp.Pace.ON_PACE, m.pace)
        assertEquals(0f to 0.0, m.points.first())
        assertEquals(0.5f to 5000.0, m.points.last())
        assertEquals(BurnUp.Pace.CLOSE, BurnUp.model(points, 3500.0, 8000.0, wake, bed, noon).pace)
        assertEquals(BurnUp.Pace.BEHIND, BurnUp.model(points, 1000.0, 8000.0, wake, bed, noon).pace)
        assertNull(BurnUp.model(points, 5000.0, null, wake, bed, noon).pace)
        assertNull(BurnUp.model(points, null, 8000.0, wake, bed, noon).gap)
    }

    @Test
    fun aTotalWithoutTimesHasNoCurveAndARemovedDrinkComesOff() {
        assertTrue(BurnUp.fitTo(emptyList(), 1200.0).isEmpty())
        assertTrue(BurnUp.fitTo(listOf(BurnPoint(1, 0.0)), 1200.0).isEmpty())
        val water = BurnUp.cumulative(listOf(30L to -250.0, 10L to 250.0, 20L to 250.0))
        assertEquals(listOf(0.0, 250.0, 250.0, 500.0, 500.0, 250.0), water.map { it.value })
        assertEquals(listOf(5.0, 9.0), BurnUp.cumulative(listOf(1L to 5.0, 2L to 4.0), stepped = false).map { it.value })
    }

    @Test
    fun stepLineAgreesWithTheDaysOwnCount() {
        // Wraps past 65535, and a jump too big to be walking is ignored by both.
        val counters = listOf(65500, 65530, 20, 50, 5000, 5030)
        val samples = counters.mapIndexed { i, c -> StepSample("w", 1000L + i * 60L, c) }
        assertEquals(StepsCounter.stepsInWindow(samples)!!.toDouble(), cumulativeSteps(samples).last().value, 0.0)
    }

    @Test
    fun limitsWarnFromEightyFivePercentAndTurnOverAboveTheMaximum() {
        assertEquals(WidgetLimit.State.UNDER, WidgetLimit.state(339.0, 400.0))
        assertEquals(WidgetLimit.State.NEAR, WidgetLimit.state(340.0, 400.0))
        assertEquals(WidgetLimit.State.NEAR, WidgetLimit.state(400.0, 400.0))
        assertEquals(WidgetLimit.State.OVER, WidgetLimit.state(401.0, 400.0))
        val mine = mapOf(WidgetLimit.CAFFEINE to 300.0, WidgetLimit.SUGAR to 25.0)
        assertEquals(mine, WidgetLimit.decode(WidgetLimit.encode(mine)))
        assertEquals(mapOf(WidgetLimit.SODIUM to 2000.0), WidgetLimit.decode("caf=-5,nope=3,sod=2000,=,sug"))
        assertTrue(WidgetLimit.decode(null).isEmpty())
    }

    @Test
    fun detoxCountsItselfAndABreakStartsItAgain() {
        assertEquals(30, DetoxProgress.of(day, 30, day).left)
        assertEquals(12, DetoxProgress.of(day.minusDays(12), 30, day).done)
        // Logged five days ago: the run starts the day after.
        assertEquals(4, DetoxProgress.of(day.minusDays(12), 30, day, day.minusDays(5)).done)
        assertEquals(0, DetoxProgress.of(day.minusDays(12), 30, day, day).done)
        assertEquals(12, DetoxProgress.of(day.minusDays(12), 30, day, day.minusDays(13)).done)
        // Finished before the coffee: it stays finished.
        assertTrue(DetoxProgress.of(day.minusDays(20), 14, day, day.minusDays(2)).complete)
        assertEquals(0, DetoxProgress.of(day.plusDays(1), 14, day).done)
    }

    @Test
    fun detoxCountsCalendarDaysAcrossAClockChange() {
        // 25 October 2026 is 25 hours long in Madrid; days are dates, so it still counts once.
        assertEquals(2, DetoxProgress.of(LocalDate.of(2026, 10, 24), 7, LocalDate.of(2026, 10, 26)).done)
    }

    @Test
    fun kgLiftedLeavesOutWarmUpsAndSplitsWeeks() {
        val zone = ZoneId.of("Europe/London")
        fun session(id: String, d: LocalDate) = LiftSessionRow(id = id, deviceId = "d", startTs = d.atTime(18, 0).atZone(zone).toEpochSecond(), sport = "Strength")
        fun set(s: String, i: Int, kg: Double, reps: Int, warm: Boolean = false) =
            LiftSetEntity(id = "$s$i", deviceId = "d", sessionId = s, ord = i, exercise = "Squat", setIndex = i, weightKg = kg, reps = reps, isWarmup = warm)
        val sessions = listOf(session("now", day), session("last", day.minusDays(7)), session("old", day.minusDays(60)))
        val sets = listOf(set("now", 1, 40.0, 10, warm = true), set("now", 2, 100.0, 5), set("last", 1, 80.0, 5), set("old", 1, 200.0, 5))
        assertEquals(listOf(0.0, 0.0, 400.0, 500.0), weeklyKgLifted(sessions, sets, day, DayOfWeek.MONDAY, zone))
    }
}
